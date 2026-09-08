package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.AppSettingsEntity
import com.example.data.local.CalendarSubscriptionEntity
import com.example.data.local.DailyContractEntity
import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.MascotProfileEntity
import com.example.data.local.SavedPlaceEntity
import com.example.data.local.SeedLedgerEntity
import com.example.data.local.sanitized
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.PlaceSearchService
import com.example.domain.engine.AutoSchedulerEngine
import com.example.domain.engine.CalendarSyncService
import com.example.domain.engine.DeviceCalendarReader
import com.example.data.local.DailyQuestEntity
import com.example.data.local.DayWagerEntity
import com.example.data.local.EarnedBadgeEntity
import com.example.data.local.HabitatItemEntity
import com.example.domain.gamification.Badge
import com.example.domain.gamification.BadgeCatalog
import com.example.domain.gamification.BadgeContext
import com.example.domain.gamification.DailyQuests
import com.example.domain.gamification.DayWager
import com.example.domain.gamification.GamificationEngine
import com.example.domain.gamification.HabitatCatalog
import com.example.domain.gamification.StreakEngine
import com.example.data.local.CompanionPairingEntity
import com.example.data.local.HandoffEntity
import com.example.data.local.SharedMemoryEntity
import com.example.domain.companion.CompanionAction
import com.example.domain.companion.Handoff
import com.example.domain.companion.BusySpan
import com.example.domain.companion.FreeBusy
import com.example.domain.companion.Memory
import com.example.domain.companion.MemoryShelf
import com.example.domain.companion.PairState
import com.example.domain.companion.QuietHours
import com.example.domain.companion.SeedJar
import com.example.domain.companion.SharedCompanion
import com.example.domain.companion.SharedState
import com.example.domain.companion.SharedStreak
import com.example.domain.companion.SharingLevel
import com.example.domain.companion.CompanionStore
import com.example.domain.companion.SharedGoal
import com.example.domain.companion.SharedGoalProgress
import com.example.domain.companion.CompanionSync
import com.example.domain.companion.DaySummary
import com.example.BuildConfig
import com.example.domain.companion.CompanionTransport
import com.example.data.local.BlockItemEntity
import com.example.data.local.DayTemplateBlockEntity
import com.example.data.local.DayTemplateEntity
import com.example.domain.schedule.DayHours
import com.example.domain.schedule.BlockItinerary
import com.example.domain.schedule.DayTemplates
import com.example.domain.schedule.DurationLearner
import com.example.domain.schedule.GapFiller
import com.example.domain.schedule.Recurrence
import com.example.domain.schedule.RunningLate
import com.example.domain.schedule.WeeklyReview
import com.example.domain.schedule.PastDayReconciler
import com.example.domain.schedule.WeeklyHours
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch

/**
 * @param appContext application context, needed to read the phone's own calendars through the
 *   platform's CalendarProvider. Always pass the application context, never an Activity -- the
 *   repository outlives any screen.
 */
class PlannerRepository(
    private val database: AppDatabase,
    private val appContext: Context
) {

    private val taskDao = database.taskBlockDao()
    private val habitDao = database.habitDao()
    private val ritualDao = database.dailyRitualDao()
    private val mascotDao = database.mascotProfileDao()
    private val contractDao = database.dailyContractDao()
    private val subscriptionDao = database.calendarSubscriptionDao()
    private val settingsDao = database.appSettingsDao()
    private val seedLedgerDao = database.seedLedgerDao()
    private val savedPlaceDao = database.savedPlaceDao()
    private val companionDao = database.companionPairingDao()
    private val wagerDao = database.dayWagerDao()
    private val badgeDao = database.earnedBadgeDao()
    private val habitatDao = database.habitatItemDao()
    private val templateDao = database.dayTemplateDao()
    private val blockItemDao = database.blockItemDao()
    private val questDao = database.dailyQuestDao()
    private val memoryDao = database.sharedMemoryDao()
    private val handoffDao = database.handoffDao()

    /**
     * Shared-Timmy storage, kept behind [CompanionStore] so the sync implementation never touches
     * Room directly -- which is what lets a networked one replace it without changes here.
     */
    private val companionStore = object : CompanionStore {
        override suspend fun saveMySummary(code: String, summary: DaySummary) {
            val existing = companionDao.find(code) ?: CompanionPairingEntity(
                pairingCode = code,
                createdAtMillis = System.currentTimeMillis()
            )
            companionDao.upsert(
                existing.copy(
                    myName = summary.displayName,
                    myDateString = summary.dateString,
                    myCompleted = summary.completedCount,
                    myTotal = summary.totalCount,
                    myOverdue = summary.overdueCount,
                    myProgress = summary.progressPercent,
                    myUpdatedAtMillis = summary.updatedAtMillis,
                    myStreakDays = summary.streakDays
                )
            )
        }

        override suspend fun readPartnerSummary(code: String): DaySummary? {
            val row = companionDao.find(code) ?: return null
            if (row.partnerName.isBlank() || row.partnerUpdatedAtMillis == 0L) return null
            return DaySummary(
                displayName = row.partnerName,
                dateString = row.partnerDateString,
                completedCount = row.partnerCompleted,
                totalCount = row.partnerTotal,
                overdueCount = row.partnerOverdue,
                progressPercent = row.partnerProgress,
                updatedAtMillis = row.partnerUpdatedAtMillis,
                streakDays = row.partnerStreakDays,
                streakFreezes = row.partnerStreakFreezes
            )
        }

        override suspend fun savePairing(code: String, myName: String) {
            val existing = companionDao.find(code)
            companionDao.upsert(
                (existing ?: CompanionPairingEntity(
                    pairingCode = code,
                    createdAtMillis = System.currentTimeMillis()
                )).copy(myName = myName, isActive = true)
            )
        }

        override suspend fun readPartnerName(code: String): String? =
            companionDao.find(code)?.partnerName?.takeIf { it.isNotBlank() }

        override suspend fun clearPairing(code: String) = companionDao.deleteByCode(code)
    }

    /** The only implementation today keeps everything on this device -- see [CompanionSync]. */
    /**
     * The transport, chosen from whatever configuration exists.
     *
     * With no Supabase keys this is the local stub, and the app behaves exactly as it did before
     * any of that existed: the companion card says plainly that nothing reaches another phone.
     * That is what keeps a build with no project configured no riskier than the last one.
     *
     * The seat is a random id this device generates once and keeps. It is not an account and
     * identifies nothing outside a pairing -- which is the whole reason the no-login rule survives
     * a feature that fundamentally needs a server.
     */
    private val companionSync: CompanionSync by lazy {
        CompanionTransport.forConfig(
            projectUrl = BuildConfig.SUPABASE_URL.takeIf { it.isNotBlank() },
            anonKey = BuildConfig.SUPABASE_ANON_KEY.takeIf { it.isNotBlank() },
            seatId = deviceSeatId(),
            store = companionStore
        )
    }

    /** This device's seat, generated once and kept. */
    private fun deviceSeatId(): String {
        val prefs = appContext.getSharedPreferences("timely_companion", Context.MODE_PRIVATE)
        prefs.getString("seat_id", null)?.let { return it }
        val fresh = java.util.UUID.randomUUID().toString()
        prefs.edit().putString("seat_id", fresh).apply()
        return fresh
    }

    val canReachCompanionPartner: Boolean get() = companionSync.canReachPartner

    fun observeCompanionPairing(): Flow<CompanionPairingEntity?> = companionDao.observeActive()

    suspend fun pairCompanion(code: String, myName: String): Result<String?> =
        companionSync.pair(code, myName)

    suspend fun unpairCompanion(code: String): Result<Unit> = companionSync.unpair(code)

    /**
     * Sends a nudge or a rescue, charging the sender only if it actually went.
     *
     * The order matters: the transport is tried first, and the seeds come out afterwards. Spending
     * first and failing to deliver would take payment for nothing.
     */
    suspend fun sendCompanionAction(action: CompanionAction): Result<Unit> {
        val pairing = companionDao.getActive()
            ?: return Result.failure(IllegalStateException("Nobody paired."))
        val profile = mascotDao.getProfile() ?: MascotProfileEntity(id = 0)
        val cost = when (action) {
            is CompanionAction.Nudge -> CompanionAction.Nudge.COST_SEEDS
            CompanionAction.Rescue -> CompanionAction.Rescue.COST_SEEDS
            // Free, both of them, and for different reasons. A thinking-of-you asks nothing of the
            // other person, so charging for it would be charging for affection; a hand-over is an
            // offer to do work, and charging someone to volunteer is simply backwards.
            CompanionAction.Thinking -> CompanionAction.Thinking.COST_SEEDS
            is CompanionAction.HandOver -> CompanionAction.HandOver.COST_SEEDS
        }
        if (profile.seedsAvailable < cost) {
            return Result.failure(IllegalStateException("Not enough seeds — that costs $cost."))
        }

        // A hand-over is not a doorbell: it waits in its own table until the other person answers,
        // so it goes down a different path rather than through the action feed.
        if (action is CompanionAction.HandOver) {
            return companionSync.offerHandoff(
                code = pairing.pairingCode,
                handoff = Handoff(
                    id = "",
                    fromName = profile.name,
                    title = action.title,
                    category = action.category,
                    durationMinutes = action.durationMinutes,
                    dateString = action.dateString,
                    note = action.note
                )
            )
        }

        return companionSync.send(pairing.pairingCode, action, profile.name)
            .onSuccess {
                mascotDao.upsert(profile.copy(seedsAvailable = profile.seedsAvailable - cost))
            }
    }

    /**
     * How far the pair are through the week's shared goal.
     *
     * Counted from each side's kept days rather than from a stored total, so it cannot drift out
     * of step with what actually happened.
     */
    suspend fun sharedGoalProgress(): SharedGoalProgress? {
        val pairing = companionDao.getActive() ?: return null
        val all = taskDao.getAllTasks().firstOrNull() ?: emptyList()
        val weekDates = (0..6).map { SampleDataProvider.getDateOffset(-it) }.toSet()

        val myKeptDays = all.filter { !it.isBacklog && it.dateString in weekDates }
            .groupBy { it.dateString }
            .count { (_, day) -> day.isNotEmpty() && day.all { it.isCompleted } }

        return SharedGoalProgress(
            goal = SharedGoal.WEEKLY,
            myDays = myKeptDays,
            // The partner's own count, as last received. Zero until they publish one.
            partnerDays = pairing.partnerKeptDaysThisWeek
        )
    }

    /**
     * Publishes today's progress for a paired partner, and reads back whatever they published.
     *
     * The partner's clock, quiet window and day shape are stored on the way through. They have to
     * be: this phone cannot say what time it is where they are, and therefore cannot refuse to
     * poke them at 3am, unless their own phone told it.
     */
    suspend fun syncCompanion(summary: DaySummary): Result<DaySummary?> {
        val pairing = companionDao.getActive() ?: return Result.success(null)
        companionSync.publish(pairing.pairingCode, summary).getOrElse { return Result.failure(it) }
        val partner = companionSync.fetchPartner(pairing.pairingCode, summary.displayName)
            .getOrElse { return Result.failure(it) }

        if (partner != null) {
            companionDao.upsert(
                pairing.copy(
                    partnerName = partner.displayName.ifBlank { pairing.partnerName },
                    partnerDateString = partner.dateString,
                    partnerCompleted = partner.completedCount,
                    partnerTotal = partner.totalCount,
                    partnerOverdue = partner.overdueCount,
                    partnerProgress = partner.progressPercent,
                    partnerUpdatedAtMillis = partner.updatedAtMillis,
                    partnerStreakDays = partner.streakDays,
                    partnerStreakFreezes = partner.streakFreezes,
                    partnerUtcOffsetMinutes = partner.utcOffsetMinutes,
                    partnerBusyJson = encodeSpans(partner.busy),
                    partnerQuietEnabled = partner.quietHours.enabled,
                    partnerQuietStartMinutes = partner.quietHours.startMinutes,
                    partnerQuietEndMinutes = partner.quietHours.endMinutes,
                    partnerFocusUntilMinutes = partner.focusUntilMinutes
                )
            )
        }
        return Result.success(partner)
    }

    /**
     * The shape of my day, as spans a partner may see.
     *
     * Built from the same blocks the schedule is drawn from, so it cannot describe a day I am not
     * having. Titles are attached only at [SharingLevel.TITLES] or on a block explicitly shared
     * with this partner -- and the transport withholds them again on the way out, so a mistake in
     * one of the two places is not enough to leak anything.
     */
    fun busySpansFor(blocks: List<TaskBlockEntity>, level: SharingLevel): List<BusySpan> {
        if (!level.showsShape) return emptyList()
        return FreeBusy.merge(
            blocks.filter { !it.isBacklog && it.durationMinutes > 0 }.map { block ->
                BusySpan(
                    startMinutes = block.startTimeMinutes,
                    endMinutes = block.startTimeMinutes + block.durationMinutes,
                    label = block.title.takeIf { level.showsTitles || block.isSharedWithPartner },
                    isShared = block.isSharedWithPartner
                )
            }
        )
    }

    /** The partner's day shape as last received, back in their own clock. */
    fun partnerSpans(pairing: CompanionPairingEntity): List<BusySpan> = decodeSpans(pairing.partnerBusyJson)

    // Stored as a compact CSV rather than as JSON. The alternative meant either a serializer in
    // the Room layer or a type converter that could silently swallow a parse failure; a fixed
    // four-field record cannot go wrong in a way that matters, and an unreadable row is dropped
    // rather than half-read.
    private fun encodeSpans(spans: List<BusySpan>): String =
        spans.joinToString(";") { span ->
            listOf(
                span.startMinutes.toString(),
                span.endMinutes.toString(),
                span.isShared.toString(),
                (span.label ?: "").replace(";", " ").replace("|", " ")
            ).joinToString("|")
        }

    private fun decodeSpans(raw: String): List<BusySpan> =
        raw.split(";").mapNotNull { record ->
            val parts = record.split("|")
            if (parts.size < 4) return@mapNotNull null
            val start = parts[0].toIntOrNull() ?: return@mapNotNull null
            val end = parts[1].toIntOrNull() ?: return@mapNotNull null
            BusySpan(start, end, parts[3].takeIf { it.isNotBlank() }, parts[2].toBoolean())
        }

    // --- What the pair own together ------------------------------------------------------------

    /**
     * Rolls one finished day into everything the pair share.
     *
     * Deliberately one method. The joint streak, the shared-day count that the pet's growth is
     * read from, the carry allowance and the memory shelf all describe the same day, and settling
     * them in separate passes is how they end up disagreeing about what that day was.
     */
    suspend fun closeSharedDay(
        dateString: String,
        mine: DaySummary,
        partner: DaySummary?,
        state: SharedState
    ): SharedStreak.Result? {
        val pairing = companionDao.getActive() ?: return null
        if (pairing.sharedStreakLastDate == dateString) return null

        val before = SharedStreak.State(
            days = pairing.sharedStreakDays,
            freezes = pairing.sharedFreezes,
            lastCountedDate = pairing.sharedStreakLastDate
        )
        val rolled = SharedStreak.closeDay(before, dateString, mine, partner)
        if (rolled.outcome == SharedStreak.Outcome.WAITING) return rolled

        val bothKept = rolled.outcome == SharedStreak.Outcome.EXTENDED
        val updated = pairing.copy(
            sharedStreakDays = rolled.state.days,
            sharedFreezes = rolled.state.freezes,
            sharedStreakLastDate = rolled.state.lastCountedDate,
            sharedDays = pairing.sharedDays + if (bothKept) 1 else 0,
            carriedDays = SharedCompanion.nextCarriedDays(pairing.carriedDays, state)
        )
        companionDao.upsert(updated)

        // The far side too, when there is one: whichever phone is awake at midnight settles the
        // day, and the other reads the answer rather than deciding it again and disagreeing.
        companionSync.writePairState(
            pairing.pairingCode,
            PairState(
                streak = rolled.state,
                sharedDays = updated.sharedDays,
                carriedDays = updated.carriedDays,
                jar = SeedJar(pairing.jarSeeds, pairing.myJarContribution, pairing.partnerJarContribution)
            )
        )

        keepMemories(updated, dateString, mine, partner, state)
        return rolled
    }

    /** Records anything today earned a place on the shelf. Detected only from what actually happened. */
    private suspend fun keepMemories(
        pairing: CompanionPairingEntity,
        dateString: String,
        mine: DaySummary,
        partner: DaySummary?,
        state: SharedState
    ) {
        val existing = memoryDao.getAll().mapNotNull { row ->
            Memory.Kind.entries.firstOrNull { it.name == row.kind }
        }.toSet()

        val fresh = MemoryShelf.detect(
            existing = existing,
            dateString = dateString,
            mine = mine,
            partner = partner,
            sharedStreakDays = pairing.sharedStreakDays,
            state = state
        )
        if (fresh.isEmpty()) return

        memoryDao.keep(
            fresh.map {
                SharedMemoryEntity(
                    kind = it.kind.name,
                    pairingCode = pairing.pairingCode,
                    dateString = it.dateString,
                    caption = it.caption,
                    keptAtMillis = System.currentTimeMillis()
                )
            }
        )
        fresh.forEach { companionSync.keepMemory(pairing.pairingCode, it) }
    }

    fun observeSharedMemories(): Flow<List<SharedMemoryEntity>> = memoryDao.observeAll()

    fun observeOpenHandoffs(): Flow<List<HandoffEntity>> = handoffDao.observeOpen()

    /** Pulls the joint state and the open offers down from the far side. */
    suspend fun refreshPairLedger(): Result<Unit> = runCatching {
        val pairing = companionDao.getActive() ?: return@runCatching
        val code = pairing.pairingCode

        companionSync.readPairState(code).onSuccess { far ->
            companionDao.upsert(
                pairing.copy(
                    sharedStreakDays = far.streak.days,
                    sharedFreezes = far.streak.freezes,
                    sharedStreakLastDate = far.streak.lastCountedDate,
                    sharedDays = far.sharedDays,
                    carriedDays = far.carriedDays,
                    jarSeeds = far.jar.total,
                    myJarContribution = far.jar.myContribution,
                    partnerJarContribution = far.jar.partnerContribution
                )
            )
        }

        companionSync.fetchHandoffs(code).onSuccess { offers ->
            handoffDao.upsert(
                offers.map { offer ->
                    HandoffEntity(
                        id = offer.id,
                        pairingCode = code,
                        // The transport only knows seats. A blank name is this device's own offer,
                        // which is how it can tell an offer it may answer from one it made.
                        isMine = offer.fromName.isBlank(),
                        fromName = offer.fromName.ifBlank { "You" }
                            .let { if (it == "them") pairing.partnerName.ifBlank { "They" } else it },
                        title = offer.title,
                        category = offer.category,
                        durationMinutes = offer.durationMinutes,
                        dateString = offer.dateString,
                        note = offer.note,
                        state = offer.state.name,
                        createdAtMillis = System.currentTimeMillis()
                    )
                }
            )
        }

        companionSync.fetchMemories(code).onSuccess { remote ->
            memoryDao.keep(
                remote.map {
                    SharedMemoryEntity(
                        kind = it.kind.name,
                        pairingCode = code,
                        dateString = it.dateString,
                        caption = it.caption,
                        keptAtMillis = System.currentTimeMillis()
                    )
                }
            )
        }
    }

    /**
     * Accepts an offer, which is the only path by which a partner's wish becomes a real block.
     *
     * The block is created here rather than by the sender, on this device, from an offer this
     * person tapped. That is the difference between a shared app and a remote control.
     */
    suspend fun acceptHandoff(id: String): Result<Unit> = runCatching {
        val pairing = companionDao.getActive() ?: error("Nobody paired.")
        val offer = handoffDao.find(id) ?: error("That offer is gone.")

        companionSync.decideHandoff(pairing.pairingCode, id, accepted = true).getOrThrow()
        handoffDao.setState(id, Handoff.State.ACCEPTED.name)

        taskDao.insertTask(
            TaskBlockEntity(
                title = offer.title,
                description = offer.note,
                category = offer.category,
                dateString = offer.dateString.ifBlank { SampleDataProvider.getTodayDateString() },
                startTimeMinutes = 9 * 60,
                durationMinutes = offer.durationMinutes.coerceAtLeast(15),
                // No time was agreed, so Auto-Schedule finds one rather than the app inventing an
                // hour on someone else's behalf.
                hasFixedTime = false,
                isDurationEstimated = offer.durationMinutes <= 0
            ).sanitized()
        )
    }

    suspend fun declineHandoff(id: String): Result<Unit> = runCatching {
        val pairing = companionDao.getActive() ?: error("Nobody paired.")
        companionSync.decideHandoff(pairing.pairingCode, id, accepted = false).getOrThrow()
        handoffDao.setState(id, Handoff.State.DECLINED.name)
    }

    /**
     * Puts seeds in the jar.
     *
     * The seeds leave the person's own store only once the far side has taken them, and the total
     * that comes back is the server's, not this phone's arithmetic -- two people can contribute in
     * the same second, and the obvious read-add-write loses one of them.
     */
    suspend fun contributeToJar(seeds: Int): Result<Int> = runCatching {
        val pairing = companionDao.getActive() ?: error("Nobody paired.")
        val profile = mascotDao.getProfile() ?: error("No profile yet.")
        if (seeds <= 0) error("Nothing to add.")
        if (profile.seedsAvailable < seeds) error("You only have ${profile.seedsAvailable}.")

        val total = companionSync.addToJar(pairing.pairingCode, seeds).getOrThrow()
        mascotDao.upsert(profile.copy(seedsAvailable = profile.seedsAvailable - seeds))
        companionDao.upsert(
            pairing.copy(jarSeeds = total, myJarContribution = pairing.myJarContribution + seeds)
        )
        total
    }

    /** Spends from the jar on something both of them will see. */
    suspend fun spendFromJar(seeds: Int): Result<Int> = runCatching {
        val pairing = companionDao.getActive() ?: error("Nobody paired.")
        val remaining = companionSync.spendFromJar(pairing.pairingCode, seeds).getOrThrow()
        companionDao.upsert(pairing.copy(jarSeeds = remaining))
        remaining
    }

    /** Changes how much of my day the other person can see. Takes effect on the next publish. */
    suspend fun setSharingLevel(level: SharingLevel) {
        val pairing = companionDao.getActive() ?: return
        companionDao.upsert(pairing.copy(sharingLevel = level.name))
    }

    /**
     * Counts a sent poke against today's allowance.
     *
     * Stored with the date it was counted on, so the allowance resets by the calendar rather than
     * by a rolling window -- "three a day" should mean what a person thinks it means.
     */
    suspend fun recordNudgeSent(
        pairing: CompanionPairingEntity,
        dateString: String,
        nowMillis: Long
    ) {
        val sameDay = pairing.nudgesSentOnDate == dateString
        companionDao.upsert(
            pairing.copy(
                nudgesSentOnDate = dateString,
                nudgesSentToday = if (sameDay) pairing.nudgesSentToday + 1 else 1,
                lastNudgeAtMillis = nowMillis
            )
        )
    }

    suspend fun setQuietHours(hours: QuietHours) {
        val pairing = companionDao.getActive() ?: return
        companionDao.upsert(
            pairing.copy(
                quietHoursEnabled = hours.enabled,
                quietStartMinutes = hours.startMinutes,
                quietEndMinutes = hours.endMinutes
            )
        )
    }

    private val calendarSync = CalendarSyncService(
        taskDao = taskDao,
        subscriptionDao = subscriptionDao,
        fetchDeviceCalendar = { calendarId, from, to ->
            DeviceCalendarReader.readEvents(appContext, calendarId, from, to)
        }
    )

    init {
        // A new install starts genuinely empty -- onboarding and the user's own calendar
        // provide the first content, so nothing on the schedule is ever something they
        // didn't put there. Only the two singleton rows the app needs to run are created.
        CoroutineScope(Dispatchers.IO).launch {
            if (mascotDao.getProfile() == null) {
                mascotDao.upsert(MascotProfileEntity(id = 0))
            }
            if (settingsDao.getSettings() == null) {
                settingsDao.upsert(AppSettingsEntity(id = 0))
            }
        }
    }

    fun getTasksForDate(dateString: String): Flow<List<TaskBlockEntity>> =
        taskDao.getTasksForDate(dateString)

    fun getBacklogTasks(): Flow<List<TaskBlockEntity>> =
        taskDao.getBacklogTasks()

    fun getAllTasks(): Flow<List<TaskBlockEntity>> =
        taskDao.getAllTasks()

    fun getAllHabits(): Flow<List<HabitEntity>> =
        habitDao.getAllHabits()

    fun getRitualForDate(dateString: String): Flow<DailyRitualEntity?> =
        ritualDao.getRitualForDate(dateString)

    fun getAllRituals(): Flow<List<DailyRitualEntity>> =
        ritualDao.getAllRituals()

    // Every write is normalised on the way in, so no out-of-range row can reach the scheduler or
    // the hour grid regardless of which screen produced it. See [sanitized].

    suspend fun insertTask(task: TaskBlockEntity): Long =
        taskDao.insertTask(task.sanitized())

    suspend fun insertTasks(tasks: List<TaskBlockEntity>) =
        taskDao.insertTasks(tasks.map { it.sanitized() })

    suspend fun updateTask(task: TaskBlockEntity) =
        taskDao.updateTask(task.sanitized())

    suspend fun deleteTask(task: TaskBlockEntity) {
        // Items belong to their block and to nothing else, so they go with it. Room has no
        // foreign key here, which means an orphan would simply never be read again.
        blockItemDao.deleteForTask(task.id)
        taskDao.deleteTask(task)
    }

    suspend fun deleteTaskById(id: Long) {
        blockItemDao.deleteForTask(id)
        taskDao.deleteTaskById(id)
    }

    suspend fun insertHabit(habit: HabitEntity): Long =
        habitDao.insertHabit(habit.sanitized())

    suspend fun updateHabit(habit: HabitEntity) =
        habitDao.updateHabit(habit.sanitized())

    suspend fun deleteHabit(habit: HabitEntity) =
        habitDao.deleteHabit(habit)

    suspend fun saveRitual(ritual: DailyRitualEntity) =
        ritualDao.insertOrUpdate(ritual)

    /** What an auto-schedule run did, so the caller can explain a day that came back different. */
    data class AutoScheduleOutcome(
        val wasDayOff: Boolean,
        val dayLabel: String,
        val placedCount: Int,
        val leftInBacklog: Int
    )

    suspend fun runAutoScheduleForDate(dateString: String): AutoScheduleOutcome {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val backlogTasks = taskDao.getBacklogTasks().firstOrNull() ?: emptyList()
        val habits = habitDao.getAllHabits().firstOrNull() ?: emptyList()
        val settings = settingsDao.getSettings() ?: AppSettingsEntity()
        val window = WeeklyHours.forDate(dateString, settings)

        // Today is the only day with time already spent. Passing the current minute stops the
        // scheduler re-placing a missed morning block back into the morning: an hour that has gone
        // is not an open slot.
        val earliestStart = if (dateString == SampleDataProvider.getTodayDateString()) {
            SampleDataProvider.getNowMinutesOfDay()
        } else {
            0
        }

        val autoScheduled = AutoSchedulerEngine.autoScheduleDay(
            dateString = dateString,
            currentScheduled = currentTasks,
            backlogTasks = backlogTasks,
            habits = habits,
            allowSplitting = true,
            dayStartMinutes = window.start,
            dayEndMinutes = window.end,
            earliestStartMinutes = earliestStart,
            dayOff = window.isDayOff
        )

        // Blocks the run could not place come back marked as backlog. They belong in the drawer,
        // not written under this date, or the day would keep a hidden copy of every unplaced task.
        val (placed, unplaced) = autoScheduled.partition { !it.isBacklog }
        taskDao.replaceScheduleForDate(dateString, placed.map { it.sanitized() })
        // ...and the inside of each block, which the run may reorder but never move between
        // blocks: a block is a promise about a span of the day.
        regroupItemsWithin(placed.map { it.id })
        if (unplaced.isNotEmpty()) {
            taskDao.insertTasks(unplaced.map { it.copy(isBacklog = true).sanitized() })
        }

        return AutoScheduleOutcome(
            wasDayOff = window.isDayOff,
            dayLabel = WeeklyHours.dayKeyFor(dateString)?.let { WeeklyHours.DAY_LABELS[it] } ?: dateString,
            placedCount = placed.size,
            leftInBacklog = unplaced.size
        )
    }

    /**
     * Puts one task on a day, at the nearest genuinely free time to [preferredStartMinutes].
     *
     * Returns the minute it landed on, or null when the day has no room -- which the caller says
     * out loud. The backlog drawer used to write every task to 9:00 AM regardless of what was
     * already there, so it landed underneath an existing block and read as having disappeared.
     */
    suspend fun placeTaskOnDay(
        task: TaskBlockEntity,
        dateString: String,
        preferredStartMinutes: Int? = null
    ): Int? {
        val settings = settingsDao.getSettings() ?: AppSettingsEntity()
        val window = WeeklyHours.forDate(dateString, settings)
        val dayTasks = (taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList())
            .filter { it.id != task.id }

        val earliestStart = if (dateString == SampleDataProvider.getTodayDateString()) {
            SampleDataProvider.getNowMinutesOfDay()
        } else {
            0
        }

        val duration = task.durationMinutes.coerceAtLeast(5)
        val needed = duration + task.travelTimeMinutes.coerceAtLeast(0)
        val slots = AutoSchedulerEngine.findAvailableSlots(
            dayTasks, window.start, window.end, earliestStart = earliestStart
        ).filter { it.duration >= needed }

        val target = preferredStartMinutes ?: window.start
        val slot = slots.minByOrNull { slot ->
            // Nearest slot that can actually hold it, measured from where the user asked for it.
            when {
                target in slot.start..(slot.end - needed) -> 0
                target < slot.start -> slot.start - target
                else -> target - (slot.end - needed)
            }
        } ?: return null

        val start = target.coerceIn(slot.start + task.travelTimeMinutes.coerceAtLeast(0), slot.end - duration)
        updateTask(task.copy(isBacklog = false, hasFixedTime = true, dateString = dateString, startTimeMinutes = start))
        recalculateTravelBuffersForDate(dateString)
        return start
    }

    suspend fun recalculateTravelBuffersForDate(dateString: String) {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val adjusted = AutoSchedulerEngine.insertTravelBuffers(currentTasks)
        taskDao.insertTasks(adjusted.map { it.sanitized() })
    }

    suspend fun shiftDelayedEvent(delayedTaskId: Long, extendedMinutes: Int, dateString: String) {
        val currentTasks = taskDao.getTasksForDate(dateString).firstOrNull() ?: emptyList()
        val shifted = AutoSchedulerEngine.shiftScheduleForDelayedEvent(delayedTaskId, extendedMinutes, currentTasks)
        val withBuffers = AutoSchedulerEngine.insertTravelBuffers(shifted)
        taskDao.insertTasks(withBuffers.map { it.sanitized() })
    }

    /**
     * Marks every block on a day that has already passed as done.
     *
     * Deliberately pays nothing: see [PastDayReconciler]. Returns how many rows were settled, so
     * a caller can skip telling the user about a no-op.
     */
    suspend fun settlePastDays(): Int {
        val all = taskDao.getAllTasks().firstOrNull() ?: return 0
        val settled = PastDayReconciler.settle(all, SampleDataProvider.getTodayDateString())
        if (settled.isNotEmpty()) taskDao.insertTasks(settled)
        return settled.size
    }

    // --- Gamification: Timmy ---

    /**
     * Grants seeds for an event that has not paid out before.
     *
     * The ledger insert is what makes this safe to call from a button handler: the primary key is
     * the event, so the second call for the same event inserts nothing and returns false. Returns
     * true only when this call is the one that actually paid.
     */
    suspend fun awardSeedsOnce(eventKey: String, count: Int, reason: String): Boolean {
        val inserted = seedLedgerDao.recordIfNew(
            SeedLedgerEntity(
                eventKey = eventKey,
                seedsAwarded = count,
                reason = reason,
                awardedAtMillis = System.currentTimeMillis()
            )
        )
        if (inserted == -1L) return false

        val profile = mascotDao.getProfile() ?: MascotProfileEntity(id = 0)
        mascotDao.upsert(GamificationEngine.grantSeeds(profile, count))
        return true
    }

    /**
     * Takes back an award when the thing that earned it is undone.
     *
     * Returns how many seeds were reclaimed. Spent seeds cannot be un-spent, so the balance is
     * floored at zero rather than going negative -- undoing a task after buying a hat costs the
     * hat nothing.
     */
    suspend fun revokeSeeds(eventKey: String): Int {
        val entry = seedLedgerDao.find(eventKey) ?: return 0
        seedLedgerDao.forget(eventKey)
        val profile = mascotDao.getProfile() ?: return 0
        mascotDao.upsert(
            profile.copy(
                seedsAvailable = (profile.seedsAvailable - entry.seedsAwarded).coerceAtLeast(0),
                totalSeedsHarvested = (profile.totalSeedsHarvested - entry.seedsAwarded).coerceAtLeast(0)
            )
        )
        return entry.seedsAwarded
    }

    // --- Streak, quests, badges, wagers, habitat ---

    /**
     * Rolls yesterday (and anything older still open) into the streak, and settles any wager on it.
     *
     * Runs on the same trigger as past-day settling, so the streak advances even for someone who
     * never opens the app on the day itself.
     */
    suspend fun closeFinishedDays(): List<String> {
        val today = SampleDataProvider.getTodayDateString()
        val all = taskDao.getAllTasks().firstOrNull() ?: return emptyList()
        val messages = mutableListOf<String>()

        val pastDates = all.filter { !it.isBacklog && it.dateString < today }
            .map { it.dateString }
            .distinct()
            .sorted()

        var profile = mascotDao.getProfile() ?: MascotProfileEntity(id = 0)
        for (date in pastDates) {
            if (date <= profile.lastStreakDate) continue
            val dayTasks = all.filter { it.dateString == date && !it.isBacklog }
            val result = StreakEngine.closeDay(
                profile = profile,
                dateString = date,
                plannedBlocks = dayTasks.size,
                // Only what the user actually ticked. Counting auto-settled leftovers scored every
                // past day at 100%, so the streak grew forever and could never break.
                completedBlocks = dayTasks.count { it.isCompleted && !it.wasAutoSettled }
            )
            profile = result.profile
            when (result.outcome) {
                StreakEngine.Outcome.FROZEN ->
                    messages += "A freeze covered $date — your ${profile.currentStreakDays}-day streak is intact."
                StreakEngine.Outcome.BROKEN ->
                    messages += "The streak ended on $date. Today starts a new one."
                else -> Unit
            }
        }
        mascotDao.upsert(profile)

        // Settle wagers on days that are over.
        for (wager in wagerDao.unsettledBefore(today)) {
            val dayTasks = all.filter { it.dateString == wager.dateString }
            val settlement = DayWager.settle(wager, dayTasks)
            wagerDao.upsert(settlement.wager)
            if (settlement.seedsReturned > 0) {
                val current = mascotDao.getProfile() ?: MascotProfileEntity(id = 0)
                mascotDao.upsert(
                    current.copy(
                        seedsAvailable = current.seedsAvailable + settlement.seedsReturned,
                        totalSeedsHarvested = current.totalSeedsHarvested + settlement.seedsReturned
                    )
                )
            }
            messages += settlement.message
        }

        return messages
    }




    // --- Repeating blocks ---

    /**
     * Writes any occurrence of any series that is due and not yet on the calendar.
     *
     * Materialised rather than computed on read, so every other part of the app -- the scheduler,
     * the streak, travel, the widget -- can go on knowing nothing about recurrence. Runs on the
     * same trigger as past-day settling, which is also what keeps the horizon rolling forward.
     */
    suspend fun materialiseRecurrences(): Int {
        val seeds = taskDao.getRecurrenceSeeds()
        if (seeds.isEmpty()) return 0

        val today = SampleDataProvider.getTodayDateString()
        val horizon = Recurrence.dateOffset(today, Recurrence.HORIZON_DAYS)
        var written = 0

        for (seed in seeds) {
            val series = taskDao.getSeries(seed.id)
            val missing = Recurrence.missingOccurrences(seed, series, today, horizon)
            if (missing.isEmpty()) continue
            taskDao.insertTasks(missing.map { it.sanitized() })
            written += missing.size
        }
        return written
    }

    /**
     * Removes one occurrence and records it as an exception.
     *
     * Without the exception the next generation pass would put it straight back, because a missing
     * occurrence looks exactly like one not yet generated.
     */
    suspend fun deleteOccurrence(task: TaskBlockEntity) {
        val seriesId = Recurrence.seriesIdOf(task)
        val seed = taskDao.getTaskById(seriesId)
        if (seed != null) {
            taskDao.updateTask(Recurrence.withException(seed, task.dateString))
        }
        // Deleting the seed itself would take the rule with it, so it is emptied in place instead
        // and its own date recorded as skipped.
        if (task.id == seriesId) {
            taskDao.updateTask(
                Recurrence.withException(task, task.dateString).copy(isBacklog = true, dateString = "")
            )
        } else {
            deleteTask(task)
        }
    }

    /** Ends a series: this occurrence and every later one go, and nothing regenerates them. */
    suspend fun deleteSeriesFrom(task: TaskBlockEntity) {
        val seriesId = Recurrence.seriesIdOf(task)
        val seed = taskDao.getTaskById(seriesId) ?: return
        taskDao.deleteSeriesFrom(seriesId, task.dateString)
        val endedTheDayBefore = Recurrence.dateOffset(task.dateString, -1)
        taskDao.updateTask(seed.copy(recurrenceEndDate = endedTheDayBefore))
        if (seed.dateString >= task.dateString) deleteTask(seed)
    }

    // --- Running late ---

    /**
     * Pushes the rest of [dateString] back by [lateMinutes].
     *
     * What no longer fits goes to the backlog by name rather than being squeezed: shifting six
     * blocks by forty minutes does not create forty minutes, and pretending otherwise is how a
     * plan stops being true.
     */
    suspend fun pushDayBack(dateString: String, lateMinutes: Int, nowMinutes: Int): RunningLate.Outcome {
        val dayBlocks = (taskDao.getAllTasks().firstOrNull() ?: emptyList())
            .filter { it.dateString == dateString && !it.isBacklog }
        val hours = WeeklyHours.forDate(dateString, getSettingsOnce())

        val outcome = RunningLate.reflow(dayBlocks, nowMinutes, lateMinutes, hours.end)
        if (outcome.moved.isNotEmpty()) taskDao.insertTasks(outcome.moved.map { it.sanitized() })
        if (outcome.dropped.isNotEmpty()) taskDao.insertTasks(outcome.dropped.map { it.sanitized() })
        return outcome
    }

    // --- Undo ---

    /**
     * Puts a deleted block back, with whatever was inside it.
     *
     * Deleting is the only action in the app that cannot be reversed by repeating it, and it now
     * takes a checklist with it. The row is written back under its original id so anything that
     * referred to it still does.
     */
    suspend fun restoreTask(task: TaskBlockEntity, items: List<BlockItemEntity>) {
        taskDao.insertTask(task.sanitized())
        if (items.isNotEmpty()) blockItemDao.replaceFor(task.id, items)
        if (!task.isBacklog && task.dateString.isNotBlank()) {
            recalculateTravelBuffersForDate(task.dateString)
        }
    }

    // --- What lives inside a block ---

    fun observeBlockItems(): Flow<List<BlockItemEntity>> = blockItemDao.observeAll()

    suspend fun blockItemsFor(taskId: Long): List<BlockItemEntity> = blockItemDao.forTask(taskId)

    /**
     * Replaces a block's items with exactly what the editor holds.
     *
     * Wholesale rather than diffed, because the editor is the only thing that changes the set and
     * a partial write would leave deleted items behind. Ids the editor kept are preserved, which
     * is what stops an unrelated edit from clearing the ticks.
     */
    suspend fun saveBlockItems(taskId: Long, items: List<BlockItemEntity>) =
        blockItemDao.replaceFor(taskId, items)

    suspend fun setBlockItemDone(item: BlockItemEntity, done: Boolean) =
        blockItemDao.update(item.copy(isDone = done))

    /**
     * Groups each block's items by place, so three errands in town become one trip.
     *
     * Runs as part of an auto-schedule, never on its own: reordering somebody's list is the kind
     * of thing that should only happen when they asked for the day to be rearranged.
     */
    suspend fun regroupItemsWithin(taskIds: List<Long>) {
        if (taskIds.isEmpty()) return
        val byParent = blockItemDao.forTasks(taskIds).groupBy { it.parentTaskId }
        for ((parentId, items) in byParent) {
            if (items.size < 2) continue
            val regrouped = BlockItinerary.groupByPlace(items)
            if (regrouped.map { it.id } != items.sortedBy { it.orderIndex }.map { it.id }) {
                blockItemDao.upsertAll(regrouped)
            }
        }
    }

    // --- Day templates, gap filling, learned durations and the weekly review ---

    fun observeDayTemplates(): Flow<List<DayTemplateEntity>> = templateDao.observeAll()

    fun observeDayTemplateBlocks(): Flow<List<DayTemplateBlockEntity>> = templateDao.observeAllBlocks()

    /**
     * Saves the shape of [dateString] under [name].
     *
     * Returns null when the day is empty -- a template of nothing is a row that does nothing, and
     * a user who taps "save" on a blank Tuesday should be told, not given a useless entry.
     */
    suspend fun saveDayAsTemplate(
        dateString: String,
        name: String,
        fromMinutes: Int = 0,
        toMinutes: Int = 24 * 60
    ): Long? {
        val dayBlocks = (taskDao.getAllTasks().firstOrNull() ?: emptyList())
            .filter { it.dateString == dateString && !it.isBacklog }
        val captured = DayTemplates.capture(dayBlocks, fromMinutes, toMinutes)
        if (captured.isEmpty()) return null

        return templateDao.save(
            template = DayTemplateEntity(
                name = name.trim().ifBlank { "Untitled day" },
                capturedFromDate = dateString,
                createdAtMillis = System.currentTimeMillis(),
                isPartial = fromMinutes > 0 || toMinutes < 24 * 60
            ),
            blocks = captured
        )
    }

    /**
     * Lays a template down on [dateString], leaving whatever is already there untouched.
     *
     * Buffers are re-flowed afterwards so the day's blocks space themselves around the journeys
     * the template carries -- the journeys themselves come from the template, since nothing here
     * can measure one.
     */
    suspend fun applyDayTemplate(
        templateId: Long,
        dateString: String,
        anchorMinutes: Int? = null
    ): DayTemplates.Applied? {
        val template = templateDao.find(templateId) ?: return null
        val blocks = templateDao.blocksFor(templateId)
        val existing = (taskDao.getAllTasks().firstOrNull() ?: emptyList())
            .filter { it.dateString == dateString && !it.isBacklog }

        val applied = DayTemplates.apply(blocks, existing, dateString, anchorMinutes)
        if (applied.placed.isNotEmpty()) {
            taskDao.insertTasks(applied.placed.map { it.sanitized() })
            templateDao.updateTemplate(
                template.copy(
                    timesUsed = template.timesUsed + 1,
                    lastUsedAtMillis = System.currentTimeMillis()
                )
            )
        }
        return applied
    }

    suspend fun deleteDayTemplate(templateId: Long) = templateDao.delete(templateId)

    /**
     * Slots what is waiting in the backlog into the free space on [dateString].
     *
     * Nothing already on the day moves. The plan is computed against the day's own working window,
     * so a Sunday with no work hours takes only personal blocks.
     */
    suspend fun fillGaps(dateString: String, notBefore: Int = -1): GapFiller.Plan {
        val all = taskDao.getAllTasks().firstOrNull() ?: emptyList()
        val hours = WeeklyHours.forDate(dateString, getSettingsOnce())
        val plan = GapFiller.plan(
            dayBlocks = all.filter { it.dateString == dateString && !it.isBacklog },
            backlog = all.filter { it.isBacklog },
            hours = hours,
            dateString = dateString,
            notBefore = notBefore
        )
        if (plan.placed.isNotEmpty()) {
            taskDao.insertTasks(plan.placed.map { it.sanitized() })
        }
        return plan
    }

    /** What history says about how long things really take. Empty until there is enough of it. */
    suspend fun durationInsights(): List<DurationLearner.Insight> =
        DurationLearner.highlights(taskDao.getAllTasks().firstOrNull() ?: emptyList())

    /** The learned correction for one block, or null when there is not enough evidence. */
    suspend fun durationInsightFor(title: String, category: String): DurationLearner.Insight? =
        DurationLearner.forTask(taskDao.getAllTasks().firstOrNull() ?: emptyList(), title, category)

    suspend fun weeklyReview(endDateString: String): WeeklyReview.Review =
        WeeklyReview.build(taskDao.getAllTasks().firstOrNull() ?: emptyList(), endDateString)

    suspend fun buyStreakFreeze(): Boolean {
        val profile = mascotDao.getProfile() ?: return false
        val updated = StreakEngine.buyFreeze(profile) ?: return false
        mascotDao.upsert(updated)
        return true
    }

    fun observeWager(dateString: String): Flow<DayWagerEntity?> = wagerDao.observe(dateString)

    suspend fun placeWager(dateString: String, stake: Int, blocksOnDay: Int): DayWager.PlaceResult {
        val profile = mascotDao.getProfile() ?: MascotProfileEntity(id = 0)
        val result = DayWager.place(
            dateString = dateString,
            stake = stake,
            seedsAvailable = profile.seedsAvailable,
            blocksOnDay = blocksOnDay,
            existing = wagerDao.find(dateString),
            nowMillis = System.currentTimeMillis(),
            todayDateString = SampleDataProvider.getTodayDateString()
        )
        if (result is DayWager.PlaceResult.Placed) {
            wagerDao.upsert(result.wager)
            mascotDao.upsert(profile.copy(seedsAvailable = result.seedsRemaining))
        }
        return result
    }

    fun observeEarnedBadges(): Flow<List<EarnedBadgeEntity>> = badgeDao.observeAll()

    /**
     * Awards any badge whose condition has newly become true.
     *
     * Golden seeds are paid here and only here for badges, and the insert is IGNORE-on-conflict,
     * so a badge cannot pay twice however often this runs.
     */
    suspend fun awardNewBadges(): List<Badge> {
        val all = taskDao.getAllTasks().firstOrNull() ?: return emptyList()
        val profile = mascotDao.getProfile() ?: return emptyList()
        val already = badgeDao.earnedIds().toSet()

        val earned = BadgeCatalog.newlyEarned(
            BadgeContext(
                allTasks = all,
                currentStreakDays = profile.currentStreakDays,
                bestStreakDays = profile.bestStreakDays,
                totalSeedsHarvested = profile.totalSeedsHarvested
            ),
            already
        )
        if (earned.isEmpty()) return emptyList()

        val today = SampleDataProvider.getTodayDateString()
        var golden = 0
        for (badge in earned) {
            val inserted = badgeDao.award(
                EarnedBadgeEntity(
                    badgeId = badge.id,
                    earnedOnDate = today,
                    earnedAtMillis = System.currentTimeMillis()
                )
            )
            if (inserted != -1L) golden += badge.goldenSeeds
        }
        if (golden > 0) {
            val current = mascotDao.getProfile() ?: MascotProfileEntity(id = 0)
            mascotDao.upsert(
                current.copy(
                    goldenSeeds = current.goldenSeeds + golden,
                    totalGoldenSeedsHarvested = current.totalGoldenSeedsHarvested + golden
                )
            )
        }
        return earned
    }

    fun observeHabitat(): Flow<List<HabitatItemEntity>> = habitatDao.observeAll()

    /** Buys a piece of furniture with ordinary seeds. Returns false when there aren't enough. */
    suspend fun buyHabitatItem(itemId: String): Boolean {
        val item = HabitatCatalog.byId(itemId) ?: return false
        if (itemId in habitatDao.ownedIds()) return true
        val profile = mascotDao.getProfile() ?: return false
        if (profile.seedsAvailable < item.seedPrice) return false
        habitatDao.upsert(HabitatItemEntity(itemId = itemId, purchasedAtMillis = System.currentTimeMillis()))
        mascotDao.upsert(profile.copy(seedsAvailable = profile.seedsAvailable - item.seedPrice))
        return true
    }

    fun observeQuests(dateString: String): Flow<DailyQuestEntity?> = questDao.observe(dateString)

    /**
     * Claims a finished quest, paying its seeds once.
     *
     * The claimed set is stored rather than recomputed, so a quest that later stops being true --
     * unticking a block, say -- cannot be re-claimed for a second payout.
     */
    suspend fun claimQuest(dateString: String, questId: String): Int {
        val quest = DailyQuests.byId(questId) ?: return 0
        val row = questDao.find(dateString) ?: DailyQuestEntity(
            dateString = dateString,
            questIdsCsv = DailyQuests.drawFor(dateString).joinToString(",") { it.id }
        )
        val claimed = row.claimedIdsCsv.split(",").filter { it.isNotBlank() }.toMutableSet()
        if (!claimed.add(questId)) return 0

        val drawnIds = DailyQuests.drawFor(dateString).map { it.id }.toSet()
        val allDone = drawnIds.isNotEmpty() && claimed.containsAll(drawnIds)

        questDao.upsert(
            row.copy(
                claimedIdsCsv = claimed.joinToString(","),
                allClaimedRewarded = row.allClaimedRewarded || allDone
            )
        )

        val profile = mascotDao.getProfile() ?: MascotProfileEntity(id = 0)
        val goldenBonus = if (allDone && !row.allClaimedRewarded) DailyQuests.ALL_CLEARED_GOLDEN_SEEDS else 0
        mascotDao.upsert(
            profile.copy(
                seedsAvailable = profile.seedsAvailable + quest.rewardSeeds,
                totalSeedsHarvested = profile.totalSeedsHarvested + quest.rewardSeeds,
                goldenSeeds = profile.goldenSeeds + goldenBonus,
                totalGoldenSeedsHarvested = profile.totalGoldenSeedsHarvested + goldenBonus
            )
        )
        return quest.rewardSeeds
    }

    /** Names Timmy. Asked once, at the end of setup, then never again unless the user changes it. */
    suspend fun nameCompanion(name: String) {
        val profile = mascotDao.getProfile() ?: MascotProfileEntity(id = 0)
        val clean = name.trim().take(24).ifBlank { "Timmy" }
        mascotDao.upsert(profile.copy(name = clean, hasBeenNamed = true))
    }

    // --- Saved places ---

    fun observeSavedPlaces(): Flow<List<SavedPlaceEntity>> = savedPlaceDao.observeAll()

    suspend fun getSavedPlacesOnce(): List<SavedPlaceEntity> = savedPlaceDao.getAll()

    /** Whether the address resolved, so the UI can be honest about what travel times will work. */
    data class SavePlaceOutcome(val id: Long, val wasGeocoded: Boolean)

    suspend fun saveSavedPlace(label: String, address: String, existingId: Long = 0L): SavePlaceOutcome {
        // Geocoded once, here, so every block that names this place inherits real coordinates
        // instead of re-resolving a free-text string on each edit.
        val resolved = if (address.isNotBlank()) PlaceSearchService.resolveBest(address) else null
        val id = savedPlaceDao.upsert(
            SavedPlaceEntity(
                id = existingId,
                label = label,
                address = resolved?.fullAddress ?: address,
                latitude = resolved?.latitude,
                longitude = resolved?.longitude
            )
        )
        return SavePlaceOutcome(id = if (existingId != 0L) existingId else id, wasGeocoded = resolved != null)
    }

    suspend fun deleteSavedPlace(id: Long) = savedPlaceDao.deleteById(id)

    fun observeMascotProfile(): Flow<MascotProfileEntity?> = mascotDao.observeProfile()

    suspend fun saveMascotProfile(profile: MascotProfileEntity) = mascotDao.upsert(profile)

    fun observeContract(dateString: String): Flow<DailyContractEntity?> = contractDao.observeContract(dateString)

    suspend fun getContractOnce(dateString: String): DailyContractEntity? = contractDao.getContract(dateString)

    suspend fun saveContract(contract: DailyContractEntity) = contractDao.upsert(contract)

    // --- Connected calendars ---

    fun observeCalendarSubscriptions(): Flow<List<CalendarSubscriptionEntity>> = subscriptionDao.observeAll()

    suspend fun connectCalendar(url: String, label: String? = null): CalendarSyncService.SyncOutcome =
        calendarSync.subscribeAndSync(url, label).also { settlePastDays() }

    /** True when the user has granted read access to the phone's calendars. */
    fun hasDeviceCalendarPermission(): Boolean = DeviceCalendarReader.hasPermission(appContext)

    /** The calendars already on this phone, ready to be ticked in a picker. */
    suspend fun listDeviceCalendars(): List<DeviceCalendarReader.DeviceCalendar> =
        DeviceCalendarReader.listCalendars(appContext)

    /**
     * Connects one of the phone's own calendars.
     *
     * Settles afterwards because a sync pulls in the last week of events, and those arrive
     * unticked. Settling only on date rollover left every freshly-imported past event sitting
     * open -- which is why some blocks were being auto-completed and others were not: it depended
     * entirely on whether they were imported before or after the day turned over.
     */
    suspend fun connectDeviceCalendar(
        calendar: DeviceCalendarReader.DeviceCalendar
    ): CalendarSyncService.SyncOutcome = calendarSync.connectDeviceCalendarAndSync(
        deviceCalendarId = calendar.id,
        label = calendar.displayName,
        accountName = calendar.subtitle
    ).also { settlePastDays() }

    suspend fun syncAllCalendars(): List<CalendarSyncService.SyncOutcome> =
        calendarSync.syncAll().also { settlePastDays() }

    suspend fun disconnectCalendar(subscriptionId: Long) = calendarSync.unsubscribe(subscriptionId)

    suspend fun setCalendarEnabled(subscription: CalendarSubscriptionEntity, enabled: Boolean) =
        calendarSync.setEnabled(subscription, enabled)

    // --- Settings ---

    /** Emits null until the settings row exists, so callers can wait rather than assume defaults. */
    fun observeSettings(): Flow<AppSettingsEntity?> = settingsDao.observeSettings()

    suspend fun getSettingsOnce(): AppSettingsEntity = settingsDao.getSettings() ?: AppSettingsEntity()

    suspend fun saveSettings(settings: AppSettingsEntity) = settingsDao.upsert(settings)

    /** Read-modify-write against the persisted row so concurrent toggles can't clobber each other. */
    suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        val current = settingsDao.getSettings() ?: AppSettingsEntity()
        settingsDao.upsert(transform(current))
    }

    /**
     * Edits the week's working hours through the parsed form, so callers never touch the CSV.
     *
     * [dayStartMinutes]/[dayEndMinutes] are kept in step with Monday, since they remain the
     * fallback for anything that has not been told about per-day hours.
     */
    suspend fun updateWeeklyHours(
        transform: (Map<String, DayHours>) -> Map<String, DayHours>
    ) {
        val current = settingsDao.getSettings() ?: AppSettingsEntity()
        val updated = transform(WeeklyHours.parse(current))
        val monday = updated["MON"]
        settingsDao.upsert(
            current.copy(
                weeklyHoursCsv = WeeklyHours.format(updated),
                dayStartMinutes = monday?.start ?: current.dayStartMinutes,
                dayEndMinutes = monday?.end ?: current.dayEndMinutes
            )
        )
    }
}
