import Foundation
import SwiftUI
import TimelyShared

/// The single place iOS holds app state, mirroring Android's `PlannerViewModel`.
///
/// Every decision here is delegated to the shared module. That is the point of the arrangement:
/// this class knows how to talk to SwiftUI and to the store, and nothing about how a streak works,
/// when a wager settles, or how happy a shared companion should be. When one of those rules
/// changes it changes in one file and both apps follow.
@MainActor
final class PlannerModel: ObservableObject {

    enum Tab: Hashable { case today, calendar, companion, explore, analytics, settings }

    private let store: PlannerStore
    private var refreshTask: Task<Void, Never>?

    @Published var tab: Tab = .today
    @Published var selectedDate: String = CalendarDate.shared.today()
    @Published var allTasks: [TaskBlockEntity] = []
    @Published var blockItems: [Int64: [BlockItemEntity]] = [:]
    @Published var profile: MascotProfileEntity?
    @Published var settings: AppSettingsEntity?
    @Published var pairing: CompanionPairingEntity?
    /// Milestones the pair reached. Read from the database, so the shelf still draws on a plane.
    @Published var sharedMemories: [SharedMemoryEntity] = []
    /// Offers waiting to be answered, in both directions.
    @Published var openHandoffs: [HandoffEntity] = []
    @Published var message: String?
    @Published var expandedBlockIds: Set<Int64> = []
    @Published var editing: TaskBlockEntity?
    @Published var isEditorOpen = false
    @Published var searchQuery = ""
    @Published var timeFilter = "ALL"
    @Published var undoable: DeletedBlock?
    @Published var savedPlaces: [SavedPlace] = []
    @Published var deviceCalendars: [DeviceCalendarSummary] = []
    @Published var ritual: DailyRitualEntity?
    @Published var dayTemplates: [DayTemplateEntity] = []
    @Published var earnedBadgeIds: Set<String> = []
    @Published var todaysWager: DayWagerEntity?
    @Published var tomorrowsWager: DayWagerEntity?
    @Published var focusing: TaskBlockEntity?
    @Published var isTemplatesOpen = false
    @Published var isSyncHubOpen = false
    @Published var isMorningKickoffOpen = false
    @Published var isEveningWrapupOpen = false

    /// How many blocks tomorrow holds — the only day a wager may be placed on.
    var tomorrowBlockCount: Int32 {
        Int32(allTasks.filter {
            $0.dateString == CalendarDate.shared.offset(dateString: today, days: 1) && !$0.isBacklog
        }.count)
    }

    /// The concrete store, for the tables the shared interface deliberately does not describe.
    private var sqliteStore: SqlitePlannerStore? { store as? SqlitePlannerStore }

    /// Re-reads badges, templates and wagers. Cheap, and called after anything that changes them.
    func refreshProgression() {
        guard let sqliteStore else { return }
        dayTemplates = sqliteStore.templates()
        earnedBadgeIds = sqliteStore.badgeIds()
        todaysWager = sqliteStore.wager(on: today)
        tomorrowsWager = sqliteStore.wager(on: CalendarDate.shared.offset(dateString: today, days: 1))
    }

    /// A deleted block and everything that went with it, so it can be put back exactly.
    struct DeletedBlock {
        let task: TaskBlockEntity
        let items: [BlockItemEntity]
    }

    /// Minutes since local midnight, ticked once a minute so anything derived from "now" — the
    /// mood, what is overdue, how much of the day is left — follows the clock rather than freezing
    /// at whatever time the screen opened.
    @Published var nowMinutes: Int32 = CalendarDate.shared.nowMinutesOfDay()

    init(store: PlannerStore = SqlitePlannerStore()) {
        self.store = store
    }

    var needsOnboarding: Bool { settings?.onboardingCompleted == false }

    var companionName: String { profile?.name ?? "Timmy" }

    var today: String { CalendarDate.shared.today() }

    var tasksOnSelectedDate: [TaskBlockEntity] {
        allTasks
            .filter { $0.dateString == selectedDate && !$0.isBacklog }
            .sorted { $0.startTimeMinutes < $1.startTimeMinutes }
    }

    var backlog: [TaskBlockEntity] { allTasks.filter(\.isBacklog) }

    /// How much of today is done, and how long the rest needs. Computed by the shared engine, so
    /// it reads identically to the Android hero.
    var dayProgress: GamificationEngine.DayProgress {
        GamificationEngine.shared.computeDayProgress(
            todayTasks: allTasks.filter { $0.dateString == today && !$0.isBacklog },
            nowMinutesOfDay: nowMinutes
        )
    }

    var mood: HamsterMood {
        GamificationEngine.shared.evaluateMood(
            todayTasks: allTasks.filter { $0.dateString == today && !$0.isBacklog },
            profile: profile ?? MascotProfileEntity(id: 0),
            nowMinutesOfDay: nowMinutes,
            nowMillis: CalendarDate.shared.nowMillis()
        )
    }

    // MARK: - Lifecycle

    func start() async {
        await rollOver()
        await refreshRitual()
        refreshProgression()
        startClock()
        // Observing last: it never returns, so anything after it would never run.
        await observe()
    }

    private func startClock() {
        refreshTask?.cancel()
        refreshTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(nanoseconds: 60_000_000_000)
                guard let self else { return }
                await MainActor.run {
                    self.nowMinutes = CalendarDate.shared.nowMinutesOfDay()
                    // A day can roll over under a running app — phones stay awake for days. When
                    // it does, everything keyed on "today" has to be re-closed, exactly as the
                    // Android observer does.
                    if self.selectedDate < CalendarDate.shared.today() {
                        self.selectedDate = CalendarDate.shared.today()
                    }
                }
                await self.rollOver()
            }
        }
    }

    private func observe() async {
        for await tasks in store.observeTasks() {
            allTasks = tasks
        }
    }

    /// Generates repeats, settles days that have finished, and rolls them into the streak.
    ///
    /// One call into the shared module, in the order that matters — see `PlannerRules`.
    func rollOver() async {
        do {
            let outcome = try await PlannerRules.shared.rollOverFinishedDays(
                store: store,
                today: CalendarDate.shared.today()
            )
            if let first = outcome.messages.first { message = first }
        } catch {
            message = "Something went wrong closing out the day."
        }
    }

    // MARK: - Blocks

    func toggleCompletion(_ task: TaskBlockEntity) async {
        let completingNow = !task.isCompleted
        let updated = task.doCopy(
            isCompleted: completingNow,
            wasAutoSettled: false,
            actualMinutesSpent: task.actualMinutesSpent == 0 ? task.durationMinutes : task.actualMinutesSpent
        )
        try? await store.upsertTasks(tasks: [updated])

        // Paid once per block, through the ledger, so ticking and unticking is not a seed press.
        let key = SeedEconomy.shared.taskCompleted(taskId: task.id)
        if completingNow {
            _ = try? await store.recordEarningIfNew(
                eventKey: key,
                seeds: SeedEconomy.Payout.shared.TASK_COMPLETED,
                reason: "Finished \(task.title)"
            )
        } else {
            _ = try? await store.forgetEarning(eventKey: key)
        }
    }

    func toggleItem(_ item: BlockItemEntity, done: Bool) async {
        var siblings = blockItems[item.parentTaskId] ?? []
        siblings = siblings.map { $0.id == item.id ? $0.doCopy(isDone: done) : $0 }
        try? await store.replaceItems(taskId: item.parentTaskId, items: siblings)
    }

    func toggleExpanded(_ taskId: Int64) {
        if expandedBlockIds.contains(taskId) {
            expandedBlockIds.remove(taskId)
        } else {
            expandedBlockIds.insert(taskId)
        }
    }

    // MARK: - Quick add

    /// Reads a typed line without committing it, so the interpretation is on screen first.
    func previewQuickAdd(_ text: String) -> QuickAddParser.Parsed {
        QuickAddParser.shared.parse(
            input: text,
            todayDateString: CalendarDate.shared.today(),
            nowMinutes: nowMinutes
        )
    }

    func submitQuickAdd(_ text: String) async {
        let parsed = previewQuickAdd(text)
        guard parsed.isUsable else {
            message = "Give it a name — \"gym 7pm 1h\", say."
            return
        }
        let task = TaskBlockEntity(
            id: 0,
            title: parsed.title,
            dateString: parsed.dateString,
            startTimeMinutes: parsed.startMinutes?.int32Value ?? 540,
            durationMinutes: parsed.durationMinutes?.int32Value ?? 60,
            category: parsed.category ?? "Work",
            hasFixedTime: parsed.startMinutes != nil
        )
        try? await store.upsertTasks(tasks: [task])
    }

    // MARK: - Running late

    func pushDayBack(minutes: Int32) async {
        let hours = WeeklyHours.shared.forDate(
            dateString: today,
            settings: settings ?? AppSettingsEntity(id: 0)
        )
        let outcome = RunningLate.shared.reflow(
            dayBlocks: allTasks.filter { $0.dateString == today && !$0.isBacklog },
            nowMinutes: nowMinutes,
            lateMinutes: minutes,
            dayEndMinutes: hours.end
        )
        if !outcome.moved.isEmpty { try? await store.upsertTasks(tasks: outcome.moved) }
        if !outcome.dropped.isEmpty { try? await store.upsertTasks(tasks: outcome.dropped) }
        message = outcome.describe()
    }

    // MARK: - Fill the gaps

    func fillGaps() async {
        let hours = WeeklyHours.shared.forDate(
            dateString: selectedDate,
            settings: settings ?? AppSettingsEntity(id: 0)
        )
        let plan = GapFiller.shared.plan(
            dayBlocks: tasksOnSelectedDate,
            backlog: backlog,
            hours: hours,
            dateString: selectedDate,
            notBefore: selectedDate == today ? nowMinutes : -1
        )
        if !plan.placed.isEmpty { try? await store.upsertTasks(tasks: plan.placed) }
        message = plan.describe()
    }
}

// MARK: - Pairing

extension PlannerModel {

    /// Claims a code, so two people can look after one companion.
    ///
    /// The code itself is generated and validated by the shared module, which is what keeps the
    /// two apps able to read each other's: an iOS-only alphabet would produce codes an Android
    /// user could not type.
    func pair(code: String) async throws {
        let normalised = PairingCode.shared.normalise(raw: code)
        guard PairingCode.shared.isValid(raw: normalised) else {
            message = "That code isn't six characters."
            return
        }
        try await store.savePairing(pairing: CompanionPairingEntity(
            id: 0,
            pairingCode: normalised,
            myName: profile?.name ?? "You"
        ))
        message = "Paired. Nothing reaches their phone yet — the transport isn't built."
    }

    func createPairingCode() async throws {
        let code = PairingCode.shared.generate(random: KotlinRandom.Default.shared)
        try await store.savePairing(pairing: CompanionPairingEntity(
            id: 0,
            pairingCode: code,
            myName: profile?.name ?? "You"
        ))
        message = "Your code is \(code). Read it to them."
    }

    func unpair() async throws {
        try await store.clearPairing()
    }

    /// The minute of the reader's own day, for every conversion on the companion screen.
    var minuteOfDay: Int32 { nowMinutes }

    /// The shape of my day, as spans a partner may see.
    ///
    /// Built from the same blocks the schedule draws from, so it cannot describe a day I am not
    /// having. Titles are attached only when the level allows it or the block is one we are both
    /// in — and the transport withholds them again on the way out, so one mistake is not enough
    /// to leak anything.
    var myBusySpans: [BusySpan] {
        let level = pairing?.sharingLevel ?? "BUSY"
        guard level != "COUNTS" else { return [] }
        let showTitles = level == "TITLES"
        let blocks = allTasks.filter { $0.dateString == today && !$0.isBacklog && $0.durationMinutes > 0 }
        return FreeBusy.shared.merge(spans: blocks.map { block in
            BusySpan(
                startMinutes: block.startTimeMinutes,
                endMinutes: block.startTimeMinutes + block.durationMinutes,
                label: (showTitles || block.isSharedWithPartner) ? block.title : nil,
                isShared: block.isSharedWithPartner
            )
        })
    }

    /// Their day's shape as last received, still in their own clock. Converted at the point of use.
    var partnerBusySpans: [BusySpan] {
        guard let raw = pairing?.partnerBusyJson, !raw.isEmpty else { return [] }
        return raw.split(separator: ";").compactMap { record in
            let parts = record.split(separator: "|", omittingEmptySubsequences: false)
            guard parts.count >= 4,
                  let start = Int32(parts[0]),
                  let end = Int32(parts[1])
            else { return nil }
            let label = String(parts[3])
            return BusySpan(
                startMinutes: start,
                endMinutes: end,
                label: label.isEmpty ? nil : label,
                isShared: parts[2] == "true"
            )
        }
    }

    func nudge() async {
        let message = CompanionActionNudge.companion.SUGGESTIONS.randomElement() ?? "Still with me?"
        await send(CompanionActionNudge(message: message), saying: "Sent. They'll see it.")
    }

    /// A tap that says nothing except that you thought of them. Free: this is not about the plan.
    func sayHello() async {
        await send(CompanionActionThinking.shared, saying: "Sent. No reply needed.")
    }

    func rescue() async {
        await send(CompanionActionRescue.shared, saying: "You covered their day. They'll know.")
    }

    private func send(_ action: CompanionAction, saying line: String) async {
        do {
            try await store.sendCompanionAction(action: action)
            message = line
        } catch {
            // A poke that did not arrive costs nothing: the seeds stay where they are, and the
            // failure is reported rather than swallowed.
            message = "Couldn't send that."
        }
    }

    func contributeToJar(seeds: Int32) async {
        do {
            let total = try await store.contributeToJar(seeds: seeds)
            message = "In the jar. \(total) between you."
        } catch {
            message = "Couldn't add those."
        }
    }

    func acceptHandoff(id: String) async {
        do {
            try await store.decideHandoff(id: id, accepted: true)
            message = "Taken on. It's on your day now."
        } catch {
            message = "Couldn't accept that."
        }
    }

    func declineHandoff(id: String) async {
        do {
            try await store.decideHandoff(id: id, accepted: false)
            message = "Passed. Nothing more is said about it."
        } catch {
            message = "Couldn't answer that."
        }
    }

    func setSharingLevel(_ level: String) async {
        guard let pairing else { return }
        try? await store.savePairing(pairing: pairing.doCopy(sharingLevel: level))
    }

    func setQuietHoursEnabled(_ enabled: Bool) async {
        guard let pairing else { return }
        try? await store.savePairing(pairing: pairing.doCopy(quietHoursEnabled: enabled))
    }
}

// MARK: - Settings and onboarding

extension PlannerModel {

    func saveSettings(_ updated: AppSettingsEntity) async {
        try? await store.saveSettings(settings: updated)
    }

    /// Writes the first-run answers and lets the app in.
    ///
    /// The seeds for finishing setup go through the ledger like every other earning, so
    /// reinstalling and running onboarding again does not pay twice.
    func finishOnboarding(name: String, startHour: Double, endHour: Double) async {
        let current = settings ?? AppSettingsEntity(id: 0)
        await saveSettings(current.doCopy(
            dayStartMinutes: Int32(startHour * 60),
            dayEndMinutes: Int32(endHour * 60),
            onboardingCompleted: true
        ))

        let trimmed = name.trimmingCharacters(in: .whitespaces)
        try? await store.saveProfile(profile: (profile ?? MascotProfileEntity(id: 0)).doCopy(
            name: trimmed.isEmpty ? "Timmy" : trimmed,
            hasBeenNamed: !trimmed.isEmpty
        ))

        _ = try? await store.recordEarningIfNew(
            eventKey: SeedEconomy.shared.ONBOARDING,
            seeds: SeedEconomy.Payout.shared.ONBOARDING,
            reason: "Set Timely up"
        )
    }
}

// MARK: - Editing blocks

extension PlannerModel {

    func openEditor(_ task: TaskBlockEntity? = nil) {
        editing = task
        isEditorOpen = true
    }

    func openEditorForSlot(startMinutes: Int32) {
        editing = TaskBlockEntity(
            id: 0,
            title: "",
            dateString: selectedDate,
            startTimeMinutes: startMinutes,
            durationMinutes: 60
        )
        isEditorOpen = true
    }

    /// Saves a block and whatever is listed inside it.
    ///
    /// Items are written after the block, because a new block has no id until it exists. Only when
    /// the editor actually passed a list — every other caller leaves the items alone.
    func save(_ task: TaskBlockEntity, items: [BlockItemEntity]?) async {
        isEditorOpen = false
        editing = nil

        var saved = task
        if task.id == 0 {
            try? await store.upsertTasks(tasks: [task])
            // Re-read to pick up the id SQLite assigned, so the items below attach to something.
            saved = (try? await store.tasksOn(dateString: task.dateString))?
                .last { $0.title == task.title && $0.startTimeMinutes == task.startTimeMinutes } ?? task
        } else {
            try? await store.upsertTasks(tasks: [task])
        }

        if let items { try? await store.replaceItems(taskId: saved.id, items: items) }
        await recalculateTravel(on: saved.dateString)
    }

    /// Deletes a block, keeping enough to put it back.
    ///
    /// A deletion is the only action here that repeating does not reverse, and since blocks gained
    /// checklists it takes those with it.
    func delete(_ task: TaskBlockEntity) async {
        let items = (try? await store.itemsFor(taskId: task.id)) ?? []
        let inSeries = Recurrence.shared.isPartOfSeries(block: task)

        if inSeries {
            // Recorded as an exception, or the next generation pass puts it straight back: a
            // missing occurrence looks exactly like one not yet generated.
            let seriesId = Recurrence.shared.seriesIdOf(block: task)
            if let seed = allTasks.first(where: { $0.id == seriesId }) {
                try? await store.upsertTasks(tasks: [
                    Recurrence.shared.withException(seed: seed, dateString: task.dateString)
                ])
            }
        }
        if task.id != Recurrence.shared.seriesIdOf(block: task) || !inSeries {
            try? await store.deleteTask(id: task.id)
        }

        undoable = DeletedBlock(task: task, items: items)
        message = inSeries
            ? "Deleted this \(task.title). The rest of the series stays."
            : "Deleted: \(task.title)"
        await recalculateTravel(on: task.dateString)
    }

    func undoDelete() async {
        guard let snapshot = undoable else { return }
        try? await store.upsertTasks(tasks: [snapshot.task])
        if !snapshot.items.isEmpty {
            try? await store.replaceItems(taskId: snapshot.task.id, items: snapshot.items)
        }
        undoable = nil
        message = "Put '\(snapshot.task.title)' back."
    }

    /// Ends a repeating block here: this occurrence and every later one, and no regeneration.
    func stopRepeating(_ task: TaskBlockEntity) async {
        let seriesId = Recurrence.shared.seriesIdOf(block: task)
        let doomed = allTasks.filter {
            $0.recurrenceParentId == seriesId && $0.dateString >= task.dateString
        }
        for occurrence in doomed { try? await store.deleteTask(id: occurrence.id) }

        if let seed = allTasks.first(where: { $0.id == seriesId }) {
            try? await store.upsertTasks(tasks: [
                seed.doCopy(recurrenceEndDate: Recurrence.shared.dateOffset(dateString: task.dateString, days: -1))
            ])
        }
        // Deliberately not undoable: it removes an unbounded number of future rows, and an "undo"
        // that silently regenerates dozens of blocks is not an undo.
        message = "Stopped '\(task.title)' repeating from here on."
    }

    func toggleCompletion(taskId: Int64) async {
        guard let task = allTasks.first(where: { $0.id == taskId }) else { return }
        await toggleCompletion(task)
    }

    func moveToBacklog(_ task: TaskBlockEntity) async {
        try? await store.upsertTasks(tasks: [task.doCopy(isBacklog: true)])
    }

    func deferToTomorrow(_ task: TaskBlockEntity) async {
        try? await store.upsertTasks(tasks: [
            task.doCopy(dateString: CalendarDate.shared.offset(dateString: task.dateString, days: 1))
        ])
    }
}

// MARK: - Travel

extension PlannerModel {

    /// Re-spaces a day so its journeys physically fit.
    ///
    /// Works only from travel times already on a block — measured by the router or entered by
    /// hand. It never invents one: a block with a location and no travel time is treated as
    /// somewhere you are already standing, which is the honest reading of "we don't know".
    func recalculateTravel(on dateString: String) async {
        let day = allTasks.filter { $0.dateString == dateString && !$0.isBacklog }
        guard !day.isEmpty else { return }
        let spaced = AutoSchedulerEngine.shared.insertTravelBuffers(tasks: day)
        try? await store.upsertTasks(tasks: spaced)
    }

    func autoSchedule() async {
        let hours = WeeklyHours.shared.forDate(
            dateString: selectedDate,
            settings: settings ?? AppSettingsEntity(id: 0)
        )
        let planned = AutoSchedulerEngine.shared.autoScheduleDay(
            dateString: selectedDate,
            currentScheduled: tasksOnSelectedDate,
            backlogTasks: backlog,
            habits: [],
            allowSplitting: true,
            dayStartMinutes: hours.start,
            dayEndMinutes: hours.end,
            earliestStartMinutes: selectedDate == today ? nowMinutes : 0,
            dayOff: hours.isDayOff
        )
        try? await store.upsertTasks(tasks: planned)
        message = hours.isDayOff
            ? "It's a day off — only your personal blocks were placed."
            : "Laid out \(planned.filter { !$0.isBacklog }.count) blocks."
    }
}

// MARK: - Focus

extension PlannerModel {

    /// Records real minutes against a block, and pays for the session once.
    ///
    /// The minutes matter beyond the timer: they are the only honest input the duration learner
    /// has, which is why an abandoned session logs what it actually spent.
    func logFocusMinutes(task: TaskBlockEntity, minutes: Int32) async {
        try? await store.upsertTasks(tasks: [
            task.doCopy(actualMinutesSpent: task.actualMinutesSpent + minutes)
        ])
        _ = try? await store.recordEarningIfNew(
            eventKey: SeedEconomy.shared.focusLogged(taskId: task.id),
            seeds: SeedEconomy.Payout.shared.FOCUS_LOGGED,
            reason: "Focused on \(task.title)"
        )
        message = "Logged \(minutes)m on \(task.title)."
    }
}

// MARK: - Progression, templates, rituals, import

extension PlannerModel {

    var todayRitual: DailyRitualEntity? { ritual }

    /// Ticks a ritual off and pays for it once.
    func completeMorningKickoff(intention: String) async {
        let existing = ritual ?? DailyRitualEntity(dateString: today)
        try? await store.saveRitual(ritual: existing.doCopy(
            morningKickoffCompleted: true,
            intention: intention
        ))
        _ = try? await store.recordEarningIfNew(
            eventKey: SeedEconomy.shared.morningKickoff(dateString: today),
            seeds: SeedEconomy.Payout.shared.RITUAL,
            reason: "Morning kick-off"
        )
        await refreshRitual()
        message = "Morning plan locked in."
    }

    func completeEveningWrapup(reflection: String) async {
        let existing = ritual ?? DailyRitualEntity(dateString: today)
        try? await store.saveRitual(ritual: existing.doCopy(
            eveningWrapupCompleted: true,
            reflection: reflection
        ))
        _ = try? await store.recordEarningIfNew(
            eventKey: SeedEconomy.shared.eveningWrapup(dateString: today),
            seeds: SeedEconomy.Payout.shared.RITUAL,
            reason: "Evening wrap-up"
        )
        await refreshRitual()
        message = "Wrapped up. Rest well."
    }

    func refreshRitual() async {
        ritual = try? await store.ritualFor(dateString: today)
    }

    /// Stakes seeds on clearing **tomorrow**.
    ///
    /// Never today. A bet on a day already underway is a report rather than a promise, and placed
    /// in the evening once the day has gone well it is free money — which was a real hole in the
    /// Android version until the engine started refusing it.
    func placeWager(stake: Int32) async {
        let tomorrow = CalendarDate.shared.offset(dateString: today, days: 1)
        let blocks = Int32(allTasks.filter { $0.dateString == tomorrow && !$0.isBacklog }.count)

        let result = DayWager.shared.place(
            dateString: tomorrow,
            stake: stake,
            seedsAvailable: profile?.seedsAvailable ?? 0,
            blocksOnDay: blocks,
            existing: sqliteStore?.wager(on: tomorrow),
            nowMillis: CalendarDate.shared.nowMillis(),
            todayDateString: today
        )

        switch result {
        case let placed as DayWager.PlaceResultPlaced:
            sqliteStore?.saveWager(placed.wager)
            if let profile {
                try? await store.saveProfile(profile: profile.doCopy(seedsAvailable: placed.seedsRemaining))
            }
            message = "\(stake) seeds staked on tomorrow. Clear it and you get \(stake * DayWager.shared.PAYOUT_MULTIPLIER) back."
            refreshProgression()
        case let refused as DayWager.PlaceResultRefused:
            message = refused.reason
        default:
            break
        }
    }

    // MARK: Templates

    func saveDayAsTemplate(name: String, from: Int32, to: Int32) async {
        let captured = DayTemplates.shared.capture(
            dayBlocks: tasksOnSelectedDate,
            fromMinutes: from,
            toMinutes: to
        )
        guard !captured.isEmpty else {
            message = "Nothing in that part of the day to save."
            return
        }
        sqliteStore?.saveTemplate(
            DayTemplateEntity(
                id: 0,
                name: name.trimmingCharacters(in: .whitespaces),
                capturedFromDate: selectedDate,
                createdAtMillis: Int64(CalendarDate.shared.nowMillis()),
                isPartial: from > 0 || to < 24 * 60
            ),
            blocks: captured
        )
        refreshProgression()
        message = "Saved \"\(name)\" — apply it to any day."
    }

    func applyTemplate(_ template: DayTemplateEntity, anchorMinutes: Int32?) async {
        guard let blocks = sqliteStore?.templateBlocks(template.id), !blocks.isEmpty else { return }

        let applied = DayTemplates.shared.apply(
            blocks: blocks,
            existingOnDay: tasksOnSelectedDate,
            dateString: selectedDate,
            anchorMinutes: anchorMinutes.map(KotlinInt.init)
        )
        if !applied.placed.isEmpty {
            try? await store.upsertTasks(tasks: applied.placed)
            sqliteStore?.markTemplateUsed(template.id)
            await recalculateTravel(on: selectedDate)
        }
        refreshProgression()
        message = applied.describe(templateName: template.name)
    }

    func deleteTemplate(_ template: DayTemplateEntity) async {
        sqliteStore?.deleteTemplate(template.id)
        refreshProgression()
    }

    // MARK: Backlog

    /// Puts one backlog task on the day on screen, at the nearest genuinely free time.
    func placeOnSelectedDay(_ task: TaskBlockEntity) async {
        let hours = WeeklyHours.shared.forDate(
            dateString: selectedDate,
            settings: settings ?? AppSettingsEntity(id: 0)
        )
        let plan = GapFiller.shared.plan(
            dayBlocks: tasksOnSelectedDate,
            backlog: [task],
            hours: hours,
            dateString: selectedDate,
            notBefore: selectedDate == today ? nowMinutes : -1
        )
        if let placed = plan.placed.first {
            try? await store.upsertTasks(tasks: [placed])
            await recalculateTravel(on: selectedDate)
            message = "Placed '\(task.title)' at \(CalendarDate.shared.formatClock(minutesOfDay: placed.startTimeMinutes))."
        } else {
            message = "No room left on that day for '\(task.title)'."
        }
    }

    // MARK: Calendar import

    func importDeviceCalendars(ids: Set<String>, using reader: DeviceCalendar) async {
        let imported = reader.importEvents(
            calendarIds: ids,
            subscriptionId: 1,
            existing: allTasks,
            privacyMasking: settings?.privacyMaskingEnabled ?? false
        )
        // The same duplicate guard Android uses: the same meeting arriving from two connected
        // calendars is one meeting, and importing both puts a ghost on the grid.
        let fresh = imported.filter { candidate in
            !allTasks.contains { ActivityMatcher.shared.isDuplicateOf(candidate: candidate, existing: $0) }
        }
        guard !fresh.isEmpty else {
            message = "Nothing new to import."
            return
        }
        try? await store.upsertTasks(tasks: fresh)
        message = "Imported \(fresh.count) event\(fresh.count == 1 ? "" : "s")."
    }
}

// MARK: - Acting from a notification

extension PlannerModel {

    /// Pushes a block back by the snooze interval, clamped inside the day.
    func snooze(taskId: Int64) async {
        guard let task = allTasks.first(where: { $0.id == taskId }) else { return }
        let pushed = min(24 * 60 - task.durationMinutes, task.startTimeMinutes + 15)
        try? await store.upsertTasks(tasks: [task.doCopy(startTimeMinutes: max(0, pushed))])
    }
}

/// So a block can drive a `.sheet(item:)`.
extension TaskBlockEntity: @retroactive Identifiable {}

// MARK: - Explore and export

extension PlannerModel {

    /// Adds a suggestion with no time on it, so the scheduler decides where it goes.
    func addIdea(title: String, category: String, minutes: Int32) async {
        try? await store.upsertTasks(tasks: [
            TaskBlockEntity(
                id: 0,
                title: title,
                dateString: selectedDate,
                startTimeMinutes: 9 * 60,
                durationMinutes: minutes,
                category: category,
                hasFixedTime: false,
                isBacklog: true
            )
        ])
        message = "Added '\(title)' to your unscheduled list."
    }

    /// Everything, as CSV.
    ///
    /// Written through the shared exporter so both platforms produce the same columns in the same
    /// order — an export that differs by platform is an export nobody can build a spreadsheet on.
    func exportCsv() -> URL? {
        let csv = CsvExportManager.shared.generateProductivityCsv(tasks: allTasks, habits: [])
        let url = FileManager.default.temporaryDirectory
            .appendingPathComponent("timely-\(CalendarDate.shared.today()).csv")
        do {
            try csv.write(to: url, atomically: true, encoding: .utf8)
            return url
        } catch {
            message = "Couldn't write the export."
            return nil
        }
    }
}
