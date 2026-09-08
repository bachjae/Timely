package com.example.domain.engine

import com.example.data.local.HabitEntity
import com.example.data.local.TaskBlockEntity
import com.example.domain.time.CalendarDate

object CsvExportManager {

    fun generateProductivityCsv(
        tasks: List<TaskBlockEntity>,
        habits: List<HabitEntity>
    ): String {
        val sb = StringBuilder()
        sb.append("=== TIMELY PRODUCTIVITY & TIME AUDIT LOG ===\n")
        sb.append("Generated on: ").append(CalendarDate.today()).append("\n\n")

        sb.append("--- SCHEDULED TIME BLOCKS & TASKS (WITH COMMUTE ALLOCATION) ---\n")
        sb.append("ID,Title,Category,Date,Start Time,Duration (Min),Location,Origin,Travel Time (Min),Travel Mode,Departure Time,Actual Logged (Min),Status,Energy Level,Source,Pinned,Defensive Locked\n")

        for (task in tasks) {
            val startHours = task.startTimeMinutes / 60
            val startMins = task.startTimeMinutes % 60
            val formattedTime = pad(startHours) + ":" + pad(startMins)
            val departureMins = (task.startTimeMinutes - task.travelTimeMinutes).coerceAtLeast(0)
            val departureFormatted = pad(departureMins / 60) + ":" + pad(departureMins % 60)
            val status = if (task.isCompleted) "Completed" else if (task.isBacklog) "Backlog" else "Scheduled"
            
            sb.append("${task.id},")
                .append("\"${escapeCsv(task.title)}\",")
                .append("\"${escapeCsv(task.category)}\",")
                .append("${task.dateString},")
                .append("$formattedTime,")
                .append("${task.durationMinutes},")
                .append("\"${escapeCsv(task.location)}\",")
                .append("\"${escapeCsv(task.originLocation)}\",")
                .append("${task.travelTimeMinutes},")
                .append("\"${escapeCsv(task.travelMode)}\",")
                .append(if (task.travelTimeMinutes > 0) "$departureFormatted," else "N/A,")
                .append("${task.actualMinutesSpent},")
                .append("$status,")
                .append("${task.energyLevel},")
                .append("${task.calendarSource},")
                .append("${task.isPinned},")
                .append("${task.isDefensiveLocked}\n")
        }

        sb.append("\n--- HABIT TRACKING & STREAKS ---\n")
        sb.append("ID,Habit Name,Category,Target Duration (Min),Frequency/Wk,Current Streak,Best Streak,Completed Days Total\n")

        for (habit in habits) {
            val completedCount = if (habit.completedDatesCsv.isBlank()) 0 else habit.completedDatesCsv.split(",").size
            sb.append("${habit.id},")
                .append("\"${escapeCsv(habit.title)}\",")
                .append("\"${escapeCsv(habit.category)}\",")
                .append("${habit.targetDurationMinutes},")
                .append("${habit.frequencyPerWeek},")
                .append("${habit.currentStreak},")
                .append("${habit.bestStreak},")
                .append("$completedCount\n")
        }

        return sb.toString()
    }

    /**
     * Makes a value safe to sit inside a quoted CSV field.
     *
     * Two problems, both reachable from a task title the user typed:
     *
     * - A newline or a stray quote broke the row structure, so one multi-line title shifted every
     *   subsequent column and silently corrupted the rest of the export.
     * - A value beginning `=`, `+`, `-` or `@` is interpreted as a *formula* when the file is
     *   opened in Excel, Sheets or Numbers. A title like `=HYPERLINK(...)` therefore executed on
     *   open. Prefixing a single quote neutralises it; spreadsheets strip the marker on display.
     */
    private fun escapeCsv(value: String): String {
        val flattened = value
            .replace("\r\n", " ")
            .replace('\n', ' ')
            .replace('\r', ' ')
            .replace("\"", "\"\"")
            .trim()
        return if (flattened.firstOrNull() in FORMULA_TRIGGERS) "'$flattened" else flattened
    }

    /** Leading characters a spreadsheet treats as the start of a formula. */
    private val FORMULA_TRIGGERS = setOf('=', '+', '-', '@', '\t')

    /** Two-digit minutes and hours, since there is no shared string formatter. */
    private fun pad(value: Int): String = value.toString().padStart(2, '0')
}
