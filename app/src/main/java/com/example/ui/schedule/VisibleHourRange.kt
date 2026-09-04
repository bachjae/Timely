package com.example.ui.schedule

import com.example.data.local.AppSettingsEntity
import com.example.data.local.TaskBlockEntity

/**
 * Which hours the day views draw.
 *
 * The two schedule views used to hardcode their own windows -- Today's timeline ran 08:00-19:00
 * and the calendar grid 07:00-22:00 -- so a 06:30 gym block was invisible on both, a 21:00 block
 * appeared on one view and not the other, and a night-shift worker whose whole day sits outside
 * 07:00-22:00 saw an empty calendar. Neither view had anywhere to draw the block; it simply was
 * not rendered, with nothing to say so.
 *
 * The range is now derived: it starts from the user's working window and then widens to cover
 * every block actually on the day, so nothing scheduled can fall outside what is drawn.
 */
object VisibleHourRange {

    /** Hours always shown even on a completely empty day, so the grid never collapses. */
    private const val MIN_SPAN_HOURS = 6

    fun forDay(tasks: List<TaskBlockEntity>, settings: AppSettingsEntity): IntRange {
        val scheduled = tasks.filter { !it.isBacklog }

        // An overnight working window wraps midnight, so on its own it spans the whole clock;
        // the blocks themselves then narrow it back down to what is actually in use.
        val windowWraps = settings.dayEndMinutes <= settings.dayStartMinutes
        val windowStartHour = if (windowWraps) 0 else settings.dayStartMinutes / 60
        val windowEndHour = if (windowWraps) 23 else lastHourOf(settings.dayEndMinutes)

        if (scheduled.isEmpty()) {
            return normalise(windowStartHour, windowEndHour)
        }

        val earliestBlock = scheduled.minOf {
            (it.startTimeMinutes - it.travelTimeMinutes.coerceAtLeast(0)).coerceAtLeast(0) / 60
        }
        val latestBlock = scheduled.maxOf {
            lastHourOf(it.startTimeMinutes + it.durationMinutes.coerceAtLeast(0))
        }

        return normalise(
            minOf(windowStartHour, earliestBlock),
            maxOf(windowEndHour, latestBlock)
        )
    }

    /**
     * The hour a block ending at [endMinutes] last touches. An exact hour boundary belongs to the
     * hour before it: a block ending at 17:00 occupies the 16:00 row, not the 17:00 one.
     */
    private fun lastHourOf(endMinutes: Int): Int {
        val clamped = endMinutes.coerceIn(0, 1440)
        val hour = if (clamped % 60 == 0) clamped / 60 - 1 else clamped / 60
        return hour.coerceIn(0, 23)
    }

    private fun normalise(startHour: Int, endHour: Int): IntRange {
        val start = startHour.coerceIn(0, 23)
        var end = endHour.coerceIn(start, 23)
        var begin = start
        // Widen a very short range upwards first, then downwards, so a day that starts late still
        // shows context around it rather than a single stranded row.
        while (end - begin + 1 < MIN_SPAN_HOURS && end < 23) end++
        while (end - begin + 1 < MIN_SPAN_HOURS && begin > 0) begin--
        return begin..end
    }
}
