package com.example.domain.travel

import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.ceil

/**
 * The one departure time that drives the timeline, reminders, the map and notifications.
 *
 *   leave = arrival - adjusted travel - buffer
 *
 * Free routers don't know live traffic, so a weekday rush-hour factor is applied to driving when
 * the departure falls in a peak window. Durations already adjusted for traffic are used as-is.
 */
object LeaveTimeCalculator {

    const val RUSH_HOUR_FACTOR = 1.25
    const val FIRST_ALERT_MINUTES = 15

    private val MORNING_PEAK = LocalTime.of(7, 0) to LocalTime.of(9, 0)
    private val EVENING_PEAK = LocalTime.of(16, 0) to LocalTime.of(19, 0)

    data class Plan(
        val arrival: LocalDateTime,
        val rawTravelSeconds: Double,
        val travelMinutes: Int,
        val bufferMinutes: Int,
        val departure: LocalDateTime,
        val rushHourApplied: Boolean,
        val zone: ZoneId = ZoneId.systemDefault()
    ) {
        val departureInstant = arrival.atZone(zone).minusMinutes((travelMinutes + bufferMinutes).toLong()).toInstant()
        val firstAlert: LocalDateTime get() = departureInstant.minusSeconds(FIRST_ALERT_MINUTES * 60L).atZone(zone).toLocalDateTime()
    }

    enum class Stage { UPCOMING, LEAVE_SOON, LEAVE_NOW, LATE }

    fun isRushHour(time: LocalDateTime): Boolean {
        if (time.dayOfWeek == DayOfWeek.SATURDAY || time.dayOfWeek == DayOfWeek.SUNDAY) return false
        val t = time.toLocalTime()
        return listOf(MORNING_PEAK, EVENING_PEAK).any { (start, end) -> !t.isBefore(start) && t.isBefore(end) }
    }

    fun plan(
        arrival: LocalDateTime,
        rawTravelSeconds: Double,
        mode: TravelMode,
        bufferMinutes: Int,
        trafficAdjusted: Boolean = false,
        zone: ZoneId = ZoneId.systemDefault()
    ): Plan {
        val rawMinutes = rawTravelSeconds / 60.0
        val unadjustedDeparture = arrival.atZone(zone).minusSeconds((rawTravelSeconds + bufferMinutes * 60).toLong())
        val rush = mode == TravelMode.DRIVING && !trafficAdjusted && isRushHour(unadjustedDeparture.toLocalDateTime())
        val travel = ceil(rawMinutes * (if (rush) RUSH_HOUR_FACTOR else 1.0) - 1e-9).toInt().coerceAtLeast(1)
        val departure = arrival.atZone(zone).minusMinutes((travel + bufferMinutes).toLong()).toLocalDateTime()
        return Plan(arrival, rawTravelSeconds, travel, bufferMinutes, departure, rush, zone)
    }

    /** Whole minutes until departure, rounded up so "Leave in 1 min" never shows at 0:59 late. */
    fun minutesUntilDeparture(plan: Plan, now: LocalDateTime): Int {
        val seconds = Duration.between(now.atZone(plan.zone).toInstant(), plan.departureInstant).seconds
        return if (seconds <= 0) (seconds / 60).toInt() else ceil(seconds / 60.0).toInt()
    }

    fun stage(plan: Plan, now: LocalDateTime): Stage {
        val mins = minutesUntilDeparture(plan, now)
        return when {
            !now.isBefore(plan.arrival) -> Stage.LATE
            mins <= 0 -> Stage.LEAVE_NOW
            mins <= FIRST_ALERT_MINUTES -> Stage.LEAVE_SOON
            else -> Stage.UPCOMING
        }
    }

    /**
     * How long to wait before measuring the route again: rarely while departure is far off, every
     * 15 minutes inside two hours, every 5 inside the last hour.
     */
    fun nextCheckDelayMinutes(minutesUntilDeparture: Int): Long = when {
        minutesUntilDeparture > 120 -> (minutesUntilDeparture - 120).toLong().coerceAtLeast(15)
        minutesUntilDeparture > 60 -> 15
        else -> 5
    }
}

enum class TravelMode(val valhallaCosting: String, val label: String) {
    DRIVING("auto", "Drive"),
    WALKING("pedestrian", "Walk"),
    CYCLING("bicycle", "Cycle");

    companion object {
        fun from(value: String?): TravelMode =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: DRIVING
    }
}
