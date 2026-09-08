package com.example.data.repository

import com.example.data.local.DailyRitualEntity
import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object SampleDataProvider {

    /**
     * The date key every table is written under.
     *
     * Locale.US is deliberate and load-bearing, not boilerplate. With Locale.getDefault() a device
     * set to a non-Gregorian calendar (Thai Buddhist, Umm al-Qura) formats the year in that
     * calendar -- "2569-09-04" -- so keys written on one device would not match keys parsed on
     * another, and the day's schedule would simply not be found.
     */
    fun getTodayDateString(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        return sdf.format(Date())
    }

    /** Minutes since local midnight, e.g. 9:30 AM -> 570. Used by the gamification engine's live mood/contract checks. */
    fun getNowMinutesOfDay(): Int {
        val cal = Calendar.getInstance()
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    fun getDateOffset(daysOffset: Int, fromDate: String? = null): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val calendar = Calendar.getInstance()
        if (!fromDate.isNullOrBlank()) {
            try {
                val parsed = sdf.parse(fromDate)
                if (parsed != null) calendar.time = parsed
            } catch (_: Exception) {}
        }
        calendar.add(Calendar.DAY_OF_YEAR, daysOffset)
        return sdf.format(calendar.time)
    }

    fun getInitialTasks(): List<TaskBlockEntity> {
        val today = getTodayDateString()
        val yesterday = getDateOffset(-1)
        val tomorrow = getDateOffset(1)

        return listOf(
            // Today Scheduled Blocks
            TaskBlockEntity(
                title = "Morning Kick-Off & Daily Planning Ritual",
                description = "Review auto-schedule, approve circadian time blocks, and set primary intention",
                category = "Essential",
                dateString = today,
                startTimeMinutes = 510, // 8:30 AM
                durationMinutes = 30,
                isCompleted = true,
                isPinned = true,
                isDefensiveLocked = true,
                energyLevel = "HIGH_DEEP",
                timeOfDayPreference = "MORNING",
                bufferMinutes = 5,
                calendarSource = "LOCAL",
                actualMinutesSpent = 25,
                location = "Home",
                originLocation = "Home",
                travelTimeMinutes = 0
            ),
            TaskBlockEntity(
                title = "Product Architecture & Deep Work Sprint",
                description = "Core scheduling engine optimization, algorithm reflow testing, and database transactions",
                category = "Deep Work",
                dateString = today,
                startTimeMinutes = 550, // 9:10 AM
                durationMinutes = 80,
                isCompleted = false,
                isPinned = true,
                isDefensiveLocked = true,
                energyLevel = "HIGH_DEEP",
                timeOfDayPreference = "MORNING",
                bufferMinutes = 10,
                calendarSource = "LOCAL",
                actualMinutesSpent = 0,
                location = "Home",
                originLocation = "Home",
                travelTimeMinutes = 0
            ),
            TaskBlockEntity(
                title = "Engineering & Design Sync Meeting",
                description = "Two-way Google Calendar event with team leads. Reviewing UI mockups and sprint roadmap.",
                category = "Work",
                dateString = today,
                startTimeMinutes = 660, // 11:00 AM (Leave Home at 10:35 AM for 25m commute)
                durationMinutes = 45,
                isCompleted = false,
                isPinned = true,
                isDefensiveLocked = true,
                energyLevel = "MEDIUM_COLLAB",
                timeOfDayPreference = "MID_DAY",
                bufferMinutes = 10,
                calendarSource = "GOOGLE_CALENDAR",
                isMeeting = true,
                location = "Work Office",
                originLocation = "Home",
                travelTimeMinutes = 25, // 25 mins to get to work
                travelMode = "DRIVING",
                leaveAlertMinutes = 10,
                latitude = 37.7892,
                longitude = -122.4014,
                formattedAddress = "100 Market St, San Francisco, CA",
                distanceKm = 3.9
            ),
            TaskBlockEntity(
                title = "PR Code Reviews & Technical Documentation",
                description = "Review open pull requests and document new API endpoints",
                category = "Work",
                dateString = today,
                startTimeMinutes = 780, // 1:00 PM
                durationMinutes = 60,
                isCompleted = false,
                isPinned = false,
                isDefensiveLocked = false, // Free block - can be rescheduled
                energyLevel = "MEDIUM_COLLAB",
                timeOfDayPreference = "MID_DAY",
                bufferMinutes = 10,
                calendarSource = "LOCAL",
                location = "Work Office",
                originLocation = "Work Office",
                travelTimeMinutes = 0,
                latitude = 37.7892,
                longitude = -122.4014,
                formattedAddress = "100 Market St, San Francisco, CA",
                distanceKm = 0.0
            ),
            TaskBlockEntity(
                title = "Customer Feedback Triaging & Inbox Zero",
                description = "Triage user bug reports, respond to emails, update Linear board",
                category = "Essential",
                dateString = today,
                startTimeMinutes = 900, // 3:00 PM
                durationMinutes = 45,
                isCompleted = false,
                isPinned = false,
                isDefensiveLocked = false,
                energyLevel = "LOW_SHALLOW",
                timeOfDayPreference = "AFTERNOON",
                bufferMinutes = 10,
                calendarSource = "TODOIST",
                location = "Work Office",
                originLocation = "Work Office",
                travelTimeMinutes = 0,
                latitude = 37.7892,
                longitude = -122.4014,
                formattedAddress = "100 Market St, San Francisco, CA",
                distanceKm = 0.0
            ),
            TaskBlockEntity(
                title = "Exercise (Brisk Walk & Mobility)",
                description = "Workout session at fitness center to recharge physical energy",
                category = "Exercise",
                dateString = today,
                startTimeMinutes = 1020, // 5:00 PM (Leave Work at 4:45 PM for 15m drive)
                durationMinutes = 45,
                isCompleted = false,
                isPinned = false,
                isDefensiveLocked = false,
                energyLevel = "EVENING_ROUTINE",
                timeOfDayPreference = "EVENING",
                bufferMinutes = 15,
                calendarSource = "LOCAL",
                location = "Fitness / Gym",
                originLocation = "Work Office",
                travelTimeMinutes = 15,
                travelMode = "DRIVING",
                latitude = 37.7680,
                longitude = -122.4280,
                formattedAddress = "Equinox Sports Club, 757 Market St",
                distanceKm = 2.8
            ),
            TaskBlockEntity(
                title = "Evening Wrap-Up & Habit Reflection",
                description = "Review achievements, log actual focus hours, and roll over incomplete backlog items",
                category = "Essential",
                dateString = today,
                startTimeMinutes = 1170, // 7:30 PM (Leave Gym at 7:10 PM for 20m drive Home)
                durationMinutes = 20,
                isCompleted = false,
                isPinned = false,
                isDefensiveLocked = true,
                energyLevel = "EVENING_ROUTINE",
                timeOfDayPreference = "EVENING",
                bufferMinutes = 0,
                calendarSource = "LOCAL",
                location = "Home",
                originLocation = "Fitness / Gym",
                travelTimeMinutes = 20,
                travelMode = "DRIVING",
                latitude = 37.7749,
                longitude = -122.4194,
                formattedAddress = "Home (Residential Base)",
                distanceKm = 3.5
            ),

            // Backlog Dock Tasks
            TaskBlockEntity(
                title = "Refactor Database Schema Migration",
                description = "Enhance Room migration scripts with SQLite index optimizations",
                category = "Work",
                dateString = today,
                startTimeMinutes = 0,
                durationMinutes = 75,
                isCompleted = false,
                isPinned = false,
                isDefensiveLocked = false,
                energyLevel = "HIGH_DEEP",
                timeOfDayPreference = "MORNING",
                calendarSource = "LINEAR",
                isBacklog = true
            ),
            TaskBlockEntity(
                title = "Q4 Strategic Vision & OKR Alignment",
                description = "Draft strategic goals document for upcoming quarterly review",
                category = "Deep Work",
                dateString = today,
                startTimeMinutes = 0,
                durationMinutes = 120,
                isCompleted = false,
                isPinned = false,
                isDefensiveLocked = false,
                energyLevel = "HIGH_DEEP",
                timeOfDayPreference = "MORNING",
                calendarSource = "NOTION",
                isBacklog = true
            ),
            TaskBlockEntity(
                title = "Audit Cloud Security Policies",
                description = "Review IAM permissions and API token rotation protocols",
                category = "Essential",
                dateString = today,
                startTimeMinutes = 0,
                durationMinutes = 45,
                isCompleted = false,
                isPinned = false,
                isDefensiveLocked = false,
                energyLevel = "LOW_SHALLOW",
                timeOfDayPreference = "AFTERNOON",
                calendarSource = "LOCAL",
                isBacklog = true
            )
        )
    }

    fun getInitialHabits(): List<HabitEntity> {
        val today = getTodayDateString()
        val yesterday = getDateOffset(-1)
        val twoDaysAgo = getDateOffset(-2)

        return listOf(
            HabitEntity(
                title = "Exercise (walk)",
                category = "Exercise",
                frequencyPerWeek = 5,
                targetDurationMinutes = 45,
                preferredWindowStart = 960, // 4:00 PM
                preferredWindowEnd = 1140, // 7:00 PM
                currentStreak = 7,
                bestStreak = 14,
                completedDatesCsv = "$twoDaysAgo,$yesterday,$today",
                iconName = "directions_walk",
                reminderMinutes = 1000
            ),
            HabitEntity(
                title = "Reading & Research",
                category = "Health",
                frequencyPerWeek = 7,
                targetDurationMinutes = 30,
                preferredWindowStart = 1140, // 7:00 PM
                preferredWindowEnd = 1320, // 10:00 PM
                currentStreak = 12,
                bestStreak = 21,
                completedDatesCsv = "$twoDaysAgo,$yesterday,$today",
                iconName = "menu_book",
                reminderMinutes = 1200
            ),
            HabitEntity(
                title = "Deep Focus Meditation",
                category = "Health",
                frequencyPerWeek = 5,
                targetDurationMinutes = 20,
                preferredWindowStart = 480, // 8:00 AM
                preferredWindowEnd = 600, // 10:00 AM
                currentStreak = 5,
                bestStreak = 9,
                completedDatesCsv = "$yesterday,$today",
                iconName = "self_improvement",
                reminderMinutes = 490
            ),
            HabitEntity(
                title = "Relationship & Family Check-in",
                category = "Relationship",
                frequencyPerWeek = 4,
                targetDurationMinutes = 30,
                preferredWindowStart = 1080, // 6:00 PM
                preferredWindowEnd = 1260, // 9:00 PM
                currentStreak = 4,
                bestStreak = 8,
                completedDatesCsv = "$yesterday",
                iconName = "favorite",
                reminderMinutes = 1100
            )
        )
    }

    fun getInitialRituals(): List<DailyRitualEntity> {
        val today = getTodayDateString()
        val yesterday = getDateOffset(-1)
        val twoDaysAgo = getDateOffset(-2)

        return listOf(
            DailyRitualEntity(
                dateString = twoDaysAgo,
                morningKickoffCompleted = true,
                morningNotes = "Focus on backend API endpoints",
                eveningWrapupCompleted = true,
                eveningReflection = "Great flow state in the morning, finished 3 deep tasks.",
                productivityScore = 92,
                actualFocusMinutes = 280,
                plannedFocusMinutes = 270,
                meetingMinutes = 60
            ),
            DailyRitualEntity(
                dateString = yesterday,
                morningKickoffCompleted = true,
                morningNotes = "Address bug fixes and UI polish",
                eveningWrapupCompleted = true,
                eveningReflection = "Meeting ran over by 20 mins, auto-rescheduler shifted afternoon walk nicely.",
                productivityScore = 84,
                actualFocusMinutes = 230,
                plannedFocusMinutes = 250,
                meetingMinutes = 110
            ),
            DailyRitualEntity(
                dateString = today,
                morningKickoffCompleted = true,
                morningNotes = "Architecture & time blocking day",
                eveningWrapupCompleted = false,
                eveningReflection = "",
                productivityScore = 88,
                actualFocusMinutes = 180,
                plannedFocusMinutes = 280,
                meetingMinutes = 45
            )
        )
    }
}
