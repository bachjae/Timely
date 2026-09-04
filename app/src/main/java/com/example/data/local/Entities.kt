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
    val onboardingCompleted: Boolean = false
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
