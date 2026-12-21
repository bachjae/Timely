package com.example.data.local

import androidx.room.ColumnInfo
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
    val distanceKm: Double? = null,
    /** Where [travelTimeMinutes] came from: a [com.example.domain.travel.TravelSource] name, or "" when unknown. */
    @ColumnInfo(defaultValue = "")
    val travelSource: String = ""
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
    /** When the user's day starts. The auto-scheduler places nothing earlier. */
    val dayStartMinutes: Int = 420, // 7:00 AM
    /** When the user's day ends. The auto-scheduler places nothing later. */
    val dayEndMinutes: Int = 1320, // 10:00 PM
    val defaultFocusMinutes: Int = 25,
    /** Master switch for every local notification Timely posts. */
    val notificationsEnabled: Boolean = true,
    /** "Starting in N minutes" and "leave now" alerts for upcoming blocks. */
    val taskRemindersEnabled: Boolean = true,
    val reminderLeadMinutes: Int = 10,
    /** Re-fetch subscribed calendar feeds in the background. */
    val autoSyncCalendarsEnabled: Boolean = true,
    /** Replace imported event titles with "Busy" so private details stay off the schedule view. */
    val privacyMaskingEnabled: Boolean = false,
    val onboardingCompleted: Boolean = false,
    /** Minutes of slack added before every departure, on top of the measured travel time. */
    @ColumnInfo(defaultValue = "10")
    val leaveBufferMinutes: Int = 10,
    /** Base URL of the Valhalla routing server used for travel times and navigation. */
    @ColumnInfo(defaultValue = DEFAULT_ROUTING_URL)
    val routingServerUrl: String = DEFAULT_ROUTING_URL,
    @ColumnInfo(defaultValue = "")
    val displayName: String = "",
    /** Date ("YYYY-MM-DD") the kickoff / wrap-up prompts were last shown, so each shows once. */
    @ColumnInfo(defaultValue = "")
    val lastKickoffPromptDate: String = "",
    @ColumnInfo(defaultValue = "")
    val lastWrapupPromptDate: String = "",
    /** Working hours, inside the day. Read them through [com.example.domain.schedule.workHours]. */
    @ColumnInfo(defaultValue = "540")
    val workStartMinutes: Int = 540, // 9:00 AM
    @ColumnInfo(defaultValue = "1020")
    val workEndMinutes: Int = 1020, // 5:00 PM
    /** ISO weekdays worked, comma-separated (1 = Monday). Empty means no fixed work hours. */
    @ColumnInfo(defaultValue = "1,2,3,4,5")
    val workDays: String = "1,2,3,4,5",
    /** Work out journeys between located blocks and show them on the schedule. */
    @ColumnInfo(defaultValue = "1")
    val autoTravelEnabled: Boolean = true
) {
    companion object {
        const val DEFAULT_ROUTING_URL = "https://valhalla1.openstreetmap.de"
    }
}

/**
 * A reminder, modelled on Samsung Reminder: a title is enough, and everything else -- a time, a
 * place to arrive at or leave, a repeat rule, an image, a checklist -- is optional.
 */
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val notes: String = "",
    /** Epoch millis the reminder is due, or null for an undated reminder. */
    val dueAtMillis: Long? = null,
    /** True when only the date matters (no time of day). */
    val isAllDay: Boolean = false,
    /** NONE, DAILY, WEEKLY, MONTHLY, YEARLY, or EVERY_N_DAYS. */
    val repeatRule: String = REPEAT_NONE,
    /** For WEEKLY: comma-separated ISO weekdays (1 = Monday). For EVERY_N_DAYS: N. */
    val repeatDetail: String = "",
    val repeatUntilMillis: Long? = null,
    val placeName: String = "",
    val placeAddress: String = "",
    val placeLatitude: Double? = null,
    val placeLongitude: Double? = null,
    /** NONE, ARRIVE or LEAVE -- when the place geofence should fire. */
    val placeTrigger: String = TRIGGER_NONE,
    val placeRadiusMeters: Int = 200,
    /** Content URI of an attached image, or empty. */
    val imageUri: String = "",
    /** Checklist items, one per line; a leading "[x] " marks an item done. */
    val checklist: String = "",
    val isCompleted: Boolean = false,
    val completedAtMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
) {
    companion object {
        const val REPEAT_NONE = "NONE"
        const val TRIGGER_NONE = "NONE"
        const val TRIGGER_ARRIVE = "ARRIVE"
        const val TRIGGER_LEAVE = "LEAVE"
    }
}

/** A place the user saved from the map: Home, Work, the gym. */
@Entity(tableName = "saved_places")
data class SavedPlaceEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val savedAtMillis: Long = System.currentTimeMillis()
)

/**
 * The latest departure time worked out for something the user has to travel to: a schedule block
 * or a timed place reminder. One row per target, shared by the timeline, reminders, map and the
 * notifications, so they never disagree.
 */
@Entity(tableName = "departure_estimates")
data class DepartureEstimateEntity(
    /** "task:<id>" or "reminder:<id>". */
    @PrimaryKey
    val targetKey: String,
    val title: String,
    val destinationName: String,
    val destinationLatitude: Double,
    val destinationLongitude: Double,
    val travelMode: String,
    val arrivalMillis: Long,
    val departureMillis: Long,
    val travelMinutes: Int,
    val bufferMinutes: Int,
    val rushHourApplied: Boolean,
    /** True when measured from a live GPS fix; false for an estimate from a planned origin. */
    val isLive: Boolean,
    val computedAtMillis: Long
)
