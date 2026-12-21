package com.example.domain.engine

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.schedule.HabitStreaks
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CsvExportManager {

    fun generateProductivityCsv(
        tasks: List<TaskBlockEntity>,
        habits: List<HabitEntity>
    ): String {
        val sb = StringBuilder()
        sb.append("=== TIMELY PRODUCTIVITY & TIME AUDIT LOG ===\n")
        sb.append("Generated on: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date())).append("\n\n")

        sb.append("--- SCHEDULED TIME BLOCKS & TASKS (WITH COMMUTE ALLOCATION) ---\n")
        sb.append("ID,Title,Category,Date,Start Time,Duration (Min),Location,Origin,Travel Time (Min),Travel Mode,Travel Source,Departure Time,Actual Logged (Min),Status,Energy Level,Source,Pinned,Defensive Locked\n")

        for (task in tasks) {
            val formattedTime = clock(task.startTimeMinutes)
            val departureFormatted = clock((task.startTimeMinutes - task.travelTimeMinutes).coerceAtLeast(0))
            val status = if (task.isCompleted) "Completed" else if (task.isBacklog) "Backlog" else "Scheduled"

            sb.append("${task.id},")
                .append("${text(task.title)},")
                .append("${text(task.category)},")
                .append("${text(task.dateString)},")
                .append("$formattedTime,")
                .append("${task.durationMinutes},")
                .append("${text(task.location)},")
                .append("${text(task.originLocation)},")
                .append("${task.travelTimeMinutes},")
                .append("${text(task.travelMode)},")
                .append("${text(task.travelSource)},")
                .append(if (task.travelTimeMinutes > 0) "$departureFormatted," else "N/A,")
                .append("${task.actualMinutesSpent},")
                .append("$status,")
                .append("${text(task.energyLevel)},")
                .append("${text(task.calendarSource)},")
                .append("${task.isPinned},")
                .append("${task.isDefensiveLocked}\n")
        }

        sb.append("\n--- HABIT TRACKING & STREAKS ---\n")
        sb.append("ID,Habit Name,Category,Target Duration (Min),Frequency/Wk,Current Streak,Best Streak,Completed Days Total\n")

        for (habit in habits) {
            // Streaks are worked out from the dates so a missed day shows, whatever was stored.
            val streak = HabitStreaks.of(habit.completedDatesCsv)
            val completedCount = habit.completedDatesCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.distinct().size
            sb.append("${habit.id},")
                .append("${text(habit.title)},")
                .append("${text(habit.category)},")
                .append("${habit.targetDurationMinutes},")
                .append("${habit.frequencyPerWeek},")
                .append("${streak.current},")
                .append("${streak.best},")
                .append("$completedCount\n")
        }

        return sb.toString()
    }

    private fun clock(minutes: Int): String = String.format(Locale.US, "%02d:%02d", minutes / 60, minutes % 60)

    /**
     * A quoted text cell. One that a spreadsheet would run as a formula gets a leading apostrophe,
     * since titles and places can come from someone else's calendar invite.
     */
    private fun text(value: String): String {
        val safe = if (value.isNotEmpty() && value[0] in "=+-@\t\r") "'$value" else value
        return "\"" + safe.replace("\"", "\"\"") + "\""
    }
}
