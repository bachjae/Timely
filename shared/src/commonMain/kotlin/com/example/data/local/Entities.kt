package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "task_blocks")
data class TaskBlockEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val description: String = "",
    val category: String = "Work", // "Essential", "Deep Work", "Work", "Health", "Exercise", "Home", "Relationship"
    val dateString: String, // "YYYY-MM-DD" e.g., "2026-08-20"
    val startTimeMinutes: Int, // 0 - 1440 (e.g. 540 = 9:00 AM)
    val durationMinutes: Int, // e.g. 60
    /**
     * False when the user did not choose a time and asked Timely to find one.
     *
     * [startTimeMinutes] is still a real number -- a provisional placement, so the block always
     * has somewhere to draw -- but it carries no intent, and Auto-Schedule is free to move it
     * anywhere that works. A block the user did time is only moved when it is neither pinned nor
     * locked.
     */
    val hasFixedTime: Boolean = true,
    /** True when [durationMinutes] came from a category default rather than the user. */
    val isDurationEstimated: Boolean = false,
    val isCompleted: Boolean = false,
    val isPinned: Boolean = false, // Locked to this exact slot
    val isDefensiveLocked: Boolean = false, // "Free" vs "Busy/Hard Locked"
    val energyLevel: String = "HIGH_DEEP", // "HIGH_DEEP", "MEDIUM_COLLAB", "LOW_SHALLOW", "EVENING_ROUTINE"
    val timeOfDayPreference: String = "ANY", // "MORNING", "MID_DAY", "AFTERNOON", "EVENING", "ANY"
    val bufferMinutes: Int = 10, // 5, 10, 15 min buffer
    val calendarSource: String = "LOCAL", // "LOCAL" or "ICS_IMPORT" (any subscribed .ics feed)
    /** Stable RFC 5545 UID of the source event, for re-sync matching. Empty for locally-created blocks. */
    val externalUid: String = "",
    /** Which [CalendarSubscriptionEntity] this block came from. 0 for locally-created blocks. */
    val calendarSubscriptionId: Long = 0,
    val isBacklog: Boolean = false, // in backlog drawer vs placed on schedule
    val actualMinutesSpent: Int = 0, // Planned vs Actual tracking
    val notes: String = "",
    val isSplitSubtask: Boolean = false,
    val parentTaskId: Long? = null,
    val location: String = "",
    val originLocation: String = "", // e.g. "Home", "Work Office"
    val travelTimeMinutes: Int = 0, // travel time required to get to this location (e.g. 25 min)
    val travelMode: String = "DRIVING", // "DRIVING", "TRANSIT", "WALKING", "CYCLING"
    val leaveAlertMinutes: Int = 10, // Alert N minutes prior to departure
    val isMeeting: Boolean = false,
    /**
     * True when the user goes home once this block finishes.
     *
     * Without it the app assumes you stay wherever a block left you, so an evening at the gym made
     * tomorrow morning's journey start from the gym. This is the flag that closes the loop on a
     * day, and it feeds the origin of whatever comes next.
     */
    val returnsHomeAfter: Boolean = false,
    /**
     * True when this block is one the pair are in together.
     *
     * Dinner at seven, the gym on Tuesday. Its title travels to the partner whatever the sharing
     * level says, because the level is about privacy and this block is not private from them --
     * they are in it. Nothing else about it crosses.
     */
    val isSharedWithPartner: Boolean = false,
    /**
     * True when [isCompleted] was set by the clock rather than by the user.
     *
     * A day that has passed gets its leftover blocks marked done so Timmy is not permanently cross
     * about a Tuesday nobody can act on any more. That courtesy must not be mistaken for effort:
     * the streak counted plain `isCompleted`, so every past day scored 100%, the streak could
     * never break, a banked freeze was never spent, and a wager on any day always paid out double.
     * Anything judging what the user actually did reads this flag and ignores these blocks.
     */
    val wasAutoSettled: Boolean = false,
    /**
     * How this block repeats, when it is the first of a series. Empty on a one-off and on every
     * generated occurrence -- see [com.example.domain.schedule.Recurrence].
     */
    val recurrenceRule: String = "",
    /** The seed block's id, on a generated occurrence. 0 on a one-off and on the seed itself. */
    val recurrenceParentId: Long = 0,
    /** Optional last date of the series. Empty means it runs indefinitely. */
    val recurrenceEndDate: String = "",
    /**
     * Dates of this series the user has deleted, comma-separated.
     *
     * Recorded rather than merely absent: a missing occurrence is exactly what "not generated yet"
     * looks like, so without this every deleted Tuesday would reappear on the next pass.
     */
    val recurrenceExceptionsCsv: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val formattedAddress: String? = null,
    val distanceKm: Double? = null
)

@Entity(tableName = "habits")
data class HabitEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val category: String = "Health",
    val frequencyPerWeek: Int = 5,
    val targetDurationMinutes: Int = 30,
    val preferredWindowStart: Int = 960, // 4:00 PM (16:00)
    val preferredWindowEnd: Int = 1140, // 7:00 PM (19:00)
    val currentStreak: Int = 0,
    val bestStreak: Int = 0,
    val completedDatesCsv: String = "", // comma-separated YYYY-MM-DD
    val iconName: String = "fitness_center",
    val reminderMinutes: Int = 990 // 4:30 PM
)

@Entity(tableName = "daily_rituals")
data class DailyRitualEntity(
    @PrimaryKey
    val dateString: String, // "YYYY-MM-DD"
    val morningKickoffCompleted: Boolean = false,
    val morningNotes: String = "",
    val eveningWrapupCompleted: Boolean = false,
    val eveningReflection: String = "",
    val productivityScore: Int = 85,
    val actualFocusMinutes: Int = 240,
    val plannedFocusMinutes: Int = 270,
    val meetingMinutes: Int = 120
)

/**
 * Singleton row (id is always 0) holding Timmy's persistent gamification state:
 * economy (seeds/xp/level), Autopilot Energy, and wardrobe unlock/equip sets.
 */
@Entity(tableName = "mascot_profile")
data class MascotProfileEntity(
    @PrimaryKey
    val id: Int = 0,
    val name: String = "Timmy",
    val level: Int = 1,
    val currentXp: Int = 0,
    val xpToNextLevel: Int = 100,
    val seedsAvailable: Int = 0,
    val totalSeedsHarvested: Int = 0,
    /**
     * The rare currency. Golden seeds come only from real milestones -- a cleared week, a badge --
     * and buy nothing but cosmetics.
     *
     * Two currencies because one cannot do both jobs. Ordinary seeds are earned constantly and
     * spent on things that keep the day running (a streak freeze, a wager stake); if hats came out
     * of the same pot, every cosmetic purchase would be a decision to go unprotected tomorrow.
     */
    val goldenSeeds: Int = 0,
    val totalGoldenSeedsHarvested: Int = 0,

    /** Consecutive days with a plan that was actually finished. See `StreakEngine`. */
    val currentStreakDays: Int = 0,
    val bestStreakDays: Int = 0,
    /** The last date counted toward the streak, so a day is never counted twice. */
    val lastStreakDate: String = "",
    /**
     * Freezes bought with seeds. One is spent automatically on a missed day rather than losing the
     * streak: a streak you can lose in one bad evening is a streak people quit over.
     */
    val streakFreezes: Int = 0,

    /** False until the user has given Timmy his name, which is asked at the end of setup. */
    val hasBeenNamed: Boolean = false,
    val autopilotEnergy: Float = 0.5f, // 0f..1f, value as-of lastFedTimestamp (decays with time -- see GamificationEngine)
    val lastFedTimestamp: Long = 0L,
    val equippedAccessoriesCsv: String = "acc_glasses_default",
    val unlockedAccessoriesCsv: String = "acc_glasses_default"
)

/**
 * A subscribed calendar feed. Timely connects to any calendar app through the one format they
 * all publish -- a plain iCalendar (.ics) subscription URL -- so there is no per-provider
 * integration, no OAuth, and no account to sign into.
 */
@Entity(tableName = "calendar_subscriptions")
data class CalendarSubscriptionEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val url: String,
    val label: String,
    val isEnabled: Boolean = true,
    val lastSyncedAtMillis: Long = 0L,
    val lastEventCount: Int = 0,
    /** Last failure message, or empty when the most recent sync succeeded. */
    val lastErrorMessage: String = "",
    /**
     * Where the events come from: [SOURCE_ICS] for a subscribed feed URL, [SOURCE_DEVICE] for a
     * calendar the phone already syncs. Both reconcile through the same path; only the fetch
     * differs.
     */
    val sourceType: String = SOURCE_ICS,
    /** `CalendarContract.Calendars._ID` when [sourceType] is [SOURCE_DEVICE]; 0 otherwise. */
    val deviceCalendarId: Long = 0L,
    /** Which account the device calendar belongs to, shown to tell same-named calendars apart. */
    val accountName: String = ""
) {
    companion object {
        const val SOURCE_ICS = "ICS"
        const val SOURCE_DEVICE = "DEVICE"
    }
}

/**
 * Singleton row (id is always 0) of real, persisted user preferences. Everything here changes
 * actual app behaviour -- there are no decorative toggles.
 */
@Entity(tableName = "app_settings")
data class AppSettingsEntity(
    @PrimaryKey
    val id: Int = 0,
    /** Earliest minute-of-day the auto-scheduler may place a block. */
    val dayStartMinutes: Int = 480, // 8:00 AM
    /** Latest minute-of-day the auto-scheduler may place a block. */
    val dayEndMinutes: Int = 1290, // 9:30 PM
    val defaultFocusMinutes: Int = 25,
    /** Master switch for every local notification Timely posts. */
    val notificationsEnabled: Boolean = true,
    /** Timmy's overdue / collision / hunger nudges. */
    val moodNudgesEnabled: Boolean = true,
    /** "Starting in N minutes" and "leave now" alerts for upcoming blocks. */
    val taskRemindersEnabled: Boolean = true,
    val reminderLeadMinutes: Int = 10,
    /** Re-fetch subscribed calendar feeds in the background. */
    val autoSyncCalendarsEnabled: Boolean = true,
    /** Replace imported event titles with "Busy" so private details stay off the schedule view. */
    val privacyMaskingEnabled: Boolean = false,
    val onboardingCompleted: Boolean = false,
    /**
     * Per-weekday working windows, as `MON=480-1290;SAT=OFF;...`. See `WeeklyHours`.
     *
     * [dayStartMinutes] and [dayEndMinutes] remain the default for any day this string does not
     * mention, so an empty value means "the same hours every day" -- which is what the app did
     * before, and is still what most people want on a Tuesday.
     */
    val weeklyHoursCsv: String = "",
    /**
     * Whether "leave now" may check where you actually are.
     *
     * Off, and off by default, because it is the only thing in the app that needs a location
     * permission -- everything else works from what you typed. Turned on, a departure alert is
     * held back when you are already at the place you were going, and brought forward when you are
     * further away than the journey assumed. Turned off, or refused at the permission prompt, the
     * reminder still fires on the clock exactly as before.
     */
    val locationAwareRemindersEnabled: Boolean = false
)

/** Today's 3-objective "Daily Schedule Contract" ("The Heist"), one row per date. */
@Entity(tableName = "daily_contract")
data class DailyContractEntity(
    @PrimaryKey
    val dateString: String,
    val morningAnchorDone: Boolean = false,
    val zeroOverlapsDone: Boolean = false,
    val afternoonTriageDone: Boolean = false,
    val rewardClaimed: Boolean = false
)

/**
 * Brings a task row inside the bounds the rest of the app assumes.
 *
 * Every write path funnels through here, because a single out-of-range row poisons more than its
 * own display: a negative duration makes the slot finder treat a block as occupying time
 * backwards, a start beyond midnight has nowhere to render on the hour grid, and an unbounded
 * title stretches a card until its controls leave the screen.
 *
 * This normalises rather than rejects. A user who types a duration of 0 means "as short as
 * possible", not "fail my save".
 */
fun TaskBlockEntity.sanitized(): TaskBlockEntity {
    val safeStart = startTimeMinutes.coerceIn(0, MINUTES_PER_DAY - 1)
    val safeDuration = durationMinutes.coerceIn(MIN_BLOCK_MINUTES, MINUTES_PER_DAY)
    return copy(
        title = title.trim().take(MAX_TITLE_LENGTH).ifBlank { "Untitled block" },
        description = description.trim().take(MAX_NOTES_LENGTH),
        notes = notes.trim().take(MAX_NOTES_LENGTH),
        location = location.trim().take(MAX_LOCATION_LENGTH),
        originLocation = originLocation.trim().take(MAX_LOCATION_LENGTH),
        startTimeMinutes = safeStart,
        durationMinutes = safeDuration,
        travelTimeMinutes = travelTimeMinutes.coerceIn(0, MINUTES_PER_DAY),
        bufferMinutes = bufferMinutes.coerceIn(0, MAX_BUFFER_MINUTES),
        actualMinutesSpent = actualMinutesSpent.coerceAtLeast(0),
        leaveAlertMinutes = leaveAlertMinutes.coerceIn(0, MAX_BUFFER_MINUTES)
    )
}

/** Same treatment for habits, which feed the scheduler through the same slot finder. */
fun HabitEntity.sanitized(): HabitEntity = copy(
    title = title.trim().take(MAX_TITLE_LENGTH).ifBlank { "Untitled habit" },
    targetDurationMinutes = targetDurationMinutes.coerceIn(MIN_BLOCK_MINUTES, MINUTES_PER_DAY),
    frequencyPerWeek = frequencyPerWeek.coerceIn(1, 7),
    preferredWindowStart = preferredWindowStart.coerceIn(0, MINUTES_PER_DAY),
    preferredWindowEnd = preferredWindowEnd.coerceIn(0, MINUTES_PER_DAY),
    currentStreak = currentStreak.coerceAtLeast(0),
    bestStreak = bestStreak.coerceAtLeast(0)
)

private const val MINUTES_PER_DAY = 1440
private const val MIN_BLOCK_MINUTES = 5
private const val MAX_BUFFER_MINUTES = 240
private const val MAX_TITLE_LENGTH = 200
private const val MAX_NOTES_LENGTH = 5000
private const val MAX_LOCATION_LENGTH = 300

/**
 * One row per seed-earning event that has actually happened.
 *
 * Seeds used to be granted by the button press: every tap of Auto-Schedule paid one, and a task
 * ticked, unticked and ticked again paid every time. The economy is therefore keyed on the *event*
 * rather than the action -- "task 42 was completed", "2026-09-04 was auto-scheduled" -- and the
 * primary key is what makes it idempotent. Re-earning is impossible because the second insert is
 * a no-op, not because the UI hides the button.
 */
@Entity(tableName = "seed_ledger")
data class SeedLedgerEntity(
    /** Stable identity of the thing that was earned, e.g. `task_complete:42`. See `SeedEconomy`. */
    @PrimaryKey
    val eventKey: String,
    val seedsAwarded: Int,
    val reason: String = "",
    val awardedAtMillis: Long = 0L
)

/**
 * A place the user goes often enough to name: home, the office, their gym.
 *
 * Typing a full address into every block is the kind of friction that stops travel times being
 * used at all, and a half-typed address geocodes to the wrong city. A saved place is geocoded
 * once and then referred to by name.
 */
@Entity(tableName = "saved_places")
data class SavedPlaceEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** What the user calls it -- "Home", "Work", "Gym". Matched case-insensitively. */
    val label: String,
    /** The address that was geocoded, kept so it can be shown and re-resolved. */
    val address: String = "",
    val latitude: Double? = null,
    val longitude: Double? = null,
    /** Ordering in the picker; most-used first is a later refinement. */
    val sortOrder: Int = 0
)

/**
 * A shared-Timmy pairing, and the last day each side published.
 *
 * One row per pairing code. Both sides' summaries live here because the local implementation of
 * [com.example.domain.companion.CompanionSync] has nowhere else to put them; a networked
 * implementation would fill `partner*` from the wire instead, and nothing else would change.
 */
@Entity(tableName = "companion_pairing")
data class CompanionPairingEntity(
    @PrimaryKey
    val pairingCode: String,
    val myName: String = "",
    val partnerName: String = "",
    val isActive: Boolean = true,
    val createdAtMillis: Long = 0L,

    /** My most recent published day. */
    val myDateString: String = "",
    val myCompleted: Int = 0,
    val myTotal: Int = 0,
    val myOverdue: Int = 0,
    val myProgress: Int = 0,
    val myUpdatedAtMillis: Long = 0L,
    val myStreakDays: Int = 0,

    /** The partner's most recent day, as last received. */
    val partnerDateString: String = "",
    val partnerCompleted: Int = 0,
    val partnerTotal: Int = 0,
    val partnerOverdue: Int = 0,
    val partnerProgress: Int = 0,
    val partnerUpdatedAtMillis: Long = 0L,
    val partnerStreakDays: Int = 0,
    val partnerStreakFreezes: Int = 0,
    /** Kept days this week, for the shared weekly goal. */
    val partnerKeptDaysThisWeek: Int = 0,

    // --- What I share, and when I am not to be disturbed -----------------------------------

    /** COUNTS, BUSY or TITLES. Defaults to BUSY: when I'm free, never what I'm doing. */
    val sharingLevel: String = "BUSY",
    val quietHoursEnabled: Boolean = true,
    val quietStartMinutes: Int = 22 * 60,
    val quietEndMinutes: Int = 7 * 60,

    // --- Where the other person is, in time ------------------------------------------------

    /**
     * Their offset from UTC in minutes, as last published.
     *
     * Stored rather than derived because it is the only way this phone can say what time it is
     * where they are -- and that is what stops a "still with me?" landing at 3am.
     */
    val partnerUtcOffsetMinutes: Int = 0,
    /** Their day's shape as published JSON, in their own clock. Empty at COUNTS. */
    val partnerBusyJson: String = "",
    val partnerQuietEnabled: Boolean = true,
    val partnerQuietStartMinutes: Int = 22 * 60,
    val partnerQuietEndMinutes: Int = 7 * 60,
    /** Their local minute a focus session ends, or -1. Never what they are focusing on. */
    val partnerFocusUntilMinutes: Int = -1,

    // --- What the pair own together --------------------------------------------------------

    val sharedStreakDays: Int = 0,
    val sharedFreezes: Int = 0,
    val sharedStreakLastDate: String = "",
    /** Days both of them kept. The only thing the shared pet's growth is counted from. */
    val sharedDays: Int = 0,
    /** Days running one of them has been carried, so the carry can run out at three. */
    val carriedDays: Int = 0,
    val jarSeeds: Int = 0,
    val myJarContribution: Int = 0,
    val partnerJarContribution: Int = 0,

    // --- Rate limiting, so a companion never becomes a nag ----------------------------------

    val nudgesSentOnDate: String = "",
    val nudgesSentToday: Int = 0,
    val lastNudgeAtMillis: Long = 0L
)

/**
 * A milestone the pair reached, kept once.
 *
 * Mirrors the `memories` table so the shelf still reads on a plane. Every row was detected from
 * something that actually happened -- there is no writer anywhere that invents one to fill it.
 */
@Entity(tableName = "shared_memories")
data class SharedMemoryEntity(
    @PrimaryKey
    val kind: String,
    val pairingCode: String = "",
    val dateString: String = "",
    val caption: String = "",
    val keptAtMillis: Long = 0L
)

/**
 * Something one person offered to take off the other's day.
 *
 * Cached locally so an offer is visible before the network answers, and so declining is instant.
 * The authority is still the server row: this is a copy, not the record.
 */
@Entity(tableName = "handoffs")
data class HandoffEntity(
    @PrimaryKey
    val id: String,
    val pairingCode: String = "",
    /** True when this device made the offer, which decides whether it is answerable here. */
    val isMine: Boolean = false,
    val fromName: String = "",
    val title: String = "",
    val category: String = "Home",
    val durationMinutes: Int = 0,
    val dateString: String = "",
    val note: String = "",
    val state: String = "OFFERED",
    val createdAtMillis: Long = 0L
)

/**
 * A day the user staked seeds on clearing.
 *
 * One row per date. The stake is taken when the wager is placed, not when it settles, so the cost
 * is felt at the moment of over-planning -- which is the entire point.
 */
@Entity(tableName = "day_wagers")
data class DayWagerEntity(
    @PrimaryKey
    val dateString: String,
    val stakedSeeds: Int,
    /** How many blocks were on the day when the wager was placed. Padding it later is cheating. */
    val blocksAtStake: Int,
    val placedAtMillis: Long = 0L,
    val isSettled: Boolean = false,
    val wasWon: Boolean = false
)

/** A badge the user has earned, with the day they earned it. */
@Entity(tableName = "earned_badges")
data class EarnedBadgeEntity(
    @PrimaryKey
    val badgeId: String,
    val earnedOnDate: String,
    val earnedAtMillis: Long = 0L
)

/** A piece of furniture bought for Timmy's room. */
@Entity(tableName = "habitat_items")
data class HabitatItemEntity(
    @PrimaryKey
    val itemId: String,
    val purchasedAtMillis: Long = 0L,
    val isPlaced: Boolean = true
)

/** Which quests were drawn for a day, and which are done. */
@Entity(tableName = "daily_quests")
data class DailyQuestEntity(
    @PrimaryKey
    val dateString: String,
    /** Comma-separated quest ids, in the order they were drawn. */
    val questIdsCsv: String,
    val claimedIdsCsv: String = "",
    val allClaimedRewarded: Boolean = false
)

/**
 * A day worth repeating, saved so it can be laid out again in one tap.
 *
 * Most weeks are not novel. The same Tuesday — gym, two deep-work stretches, the standing call —
 * gets rebuilt block by block every time, and rebuilding it is the friction that stops people
 * planning at all. Saving one is cheap; the value is entirely in applying it.
 */
@Entity(tableName = "day_templates")
data class DayTemplateEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    /** The date it was captured from, so the user can see what it was built out of. */
    val capturedFromDate: String = "",
    val createdAtMillis: Long = 0L,
    val lastUsedAtMillis: Long = 0L,
    val timesUsed: Int = 0,
    /**
     * True when this covers part of a day rather than all of it.
     *
     * A partial template is a shape, not a time: applying it asks where to start, and the blocks
     * shift together so the gaps between them survive.
     */
    val isPartial: Boolean = false
)

/**
 * One block inside a [DayTemplateEntity].
 *
 * A copy of the shape of a block, not a reference to one: a template must survive the day it came
 * from being edited or deleted, or applying it a month later produces something that no longer
 * resembles what was saved.
 */
@Entity(tableName = "day_template_blocks")
data class DayTemplateBlockEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val templateId: Long,
    val title: String,
    val category: String = "Work",
    val startTimeMinutes: Int,
    val durationMinutes: Int,
    val hasFixedTime: Boolean = true,
    val energyLevel: String = "HIGH_DEEP",
    val location: String = "",
    /** Carried, not recomputed: the app never invents a journey, so dropping this loses the commute. */
    val travelTimeMinutes: Int = 0,
    val travelMode: String = "DRIVING",
    val returnsHomeAfter: Boolean = false,
    val isMeeting: Boolean = false,
    val notes: String = ""
)

/**
 * Something to do inside a block.
 *
 * A working day is not seven separate blocks; it is one long "Work" stretch with a dozen things
 * inside it, some of which are somewhere else. Splitting those into top-level blocks was the only
 * way to record them, and it wrecked the schedule: eight ten-minute blocks read as a fragmented
 * day, and each one counted separately towards the streak, the score and the seeds.
 *
 * So these are items, not blocks. They never appear on the hour grid and they never earn anything
 * on their own — the parent block is the unit of work. What they do carry is a place and, when it
 * has been measured, the journey to it, because "go to the bank at some point this afternoon" is
 * exactly the kind of thing that needs travel time and never gets it.
 */
@Entity(tableName = "block_items")
data class BlockItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** The [TaskBlockEntity] this lives inside. */
    val parentTaskId: Long,
    val title: String,
    val isDone: Boolean = false,
    /** Position within the block. Auto-Schedule rewrites these; nothing else does. */
    val orderIndex: Int = 0,
    /** 0 when the user did not give one — an untimed thing to remember, not a slot to fill. */
    val durationMinutes: Int = 0,
    /**
     * A time the user pinned this to, or -1 to let it flow.
     *
     * The reason an item needs its own clock: a dentist appointment inside a "Errands" afternoon
     * is at 2:15 whatever else you do, and an item that could only ever flow in order could not
     * say so. A pinned item anchors the block's running order; everything flexible fits around it.
     */
    val startTimeMinutes: Int = -1,
    val hasFixedTime: Boolean = false,
    val location: String = "",
    /** Measured by the router or entered by the user. Never invented, exactly as for a block. */
    val travelTimeMinutes: Int = 0,
    val travelMode: String = "DRIVING",
    val latitude: Double? = null,
    val longitude: Double? = null,
    val formattedAddress: String? = null
)
