package com.example.domain.travel

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.RouteSummary
import com.example.domain.location.Fix
import com.example.domain.time.Dates
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Something with a place and an arrival time: a schedule block or a timed place reminder. */
data class TravelTarget(
    val key: String,
    val title: String,
    val destinationName: String,
    val destination: LatLng,
    val mode: TravelMode,
    val arrival: LocalDateTime,
    val bufferMinutes: Int,
    /** A travel time the user set or that was measured earlier; 0 when unknown. */
    val knownTravelMinutes: Int,
    /** Public transit: never routed, only a typed time is known. */
    val transit: Boolean = false,
    /** False when the user won't be setting off for this from where they are now. */
    val useFix: Boolean = true,
    /** The user typed [knownTravelMinutes]: it wins over any route. */
    val knownIsUser: Boolean = false,
    /** [knownTravelMinutes] came from a router, so the rush-hour factor still applies to it. */
    val knownIsRaw: Boolean = false
)

object TravelTargets {

    fun taskKey(id: Long) = "task:$id"
    fun reminderKey(id: Long) = "reminder:$id"

    fun from(
        tasks: List<TaskBlockEntity>,
        reminders: List<ReminderEntity>,
        defaultBufferMinutes: Int,
        now: LocalDateTime,
        horizonHours: Long = 24,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<TravelTarget> {
        val horizon = now.plusHours(horizonHours)
        val fromTasks = tasks.asSequence()
            .filter { !it.isCompleted && !it.isBacklog && it.latitude != null && it.longitude != null }
            .mapNotNull { t ->
                val date = Dates.parseOrNull(t.dateString) ?: return@mapNotNull null
                TravelTarget(
                    key = taskKey(t.id),
                    title = t.title,
                    destinationName = t.location.ifBlank { t.formattedAddress ?: "" },
                    destination = LatLng(t.latitude!!, t.longitude!!),
                    mode = TravelMode.from(t.travelMode),
                    arrival = date.atStartOfDay().plusMinutes(t.startTimeMinutes.toLong()),
                    bufferMinutes = t.leaveAlertMinutes.takeIf { it >= 0 } ?: defaultBufferMinutes,
                    knownTravelMinutes = t.travelTimeMinutes,
                    transit = t.travelMode.equals("TRANSIT", ignoreCase = true),
                    useFix = !startsElsewhere(t, date, tasks, now),
                    knownIsUser = t.travelSource == TravelSource.USER.name,
                    knownIsRaw = t.travelSource == TravelSource.MEASURED.name ||
                        t.travelSource == TravelSource.ESTIMATED.name
                )
            }
        val fromReminders = reminders.asSequence()
            .filter {
                !it.isCompleted && !it.isAllDay && it.dueAtMillis != null &&
                    it.placeLatitude != null && it.placeLongitude != null
            }
            .map { r ->
                TravelTarget(
                    key = reminderKey(r.id),
                    title = r.title,
                    destinationName = r.placeName,
                    destination = LatLng(r.placeLatitude!!, r.placeLongitude!!),
                    mode = TravelMode.DRIVING,
                    arrival = Dates.toLocalDateTime(r.dueAtMillis!!, zone),
                    bufferMinutes = defaultBufferMinutes,
                    knownTravelMinutes = 0
                )
            }
        return (fromTasks + fromReminders)
            .filter { it.arrival.isAfter(now) && !it.arrival.isAfter(horizon) }
            .sortedBy { it.arrival }
            .toList()
    }

    /**
     * True when the journey to [t] doesn't start where the user is now: an earlier block that
     * hasn't finished is somewhere else, or [t] is on a later day and far off with a time to go by.
     */
    private fun startsElsewhere(
        t: TaskBlockEntity, date: LocalDate, tasks: List<TaskBlockEntity>, now: LocalDateTime
    ): Boolean {
        val arrival = date.atStartOfDay().plusMinutes(t.startTimeMinutes.toLong())
        if (date.isAfter(now.toLocalDate()) && t.travelTimeMinutes > 0 &&
            arrival.isAfter(now.plusHours(DepartureEngine.LIVE_WINDOW_HOURS))
        ) return true
        val previous = tasks
            .filter {
                it.id != t.id && !it.isBacklog && it.dateString == t.dateString &&
                    it.startTimeMinutes < t.startTimeMinutes && TravelPlanner.isLocated(it)
            }
            .maxByOrNull { it.startTimeMinutes } ?: return false
        if (previous.isCompleted) return false
        val end = date.atStartOfDay().plusMinutes((previous.startTimeMinutes + previous.durationMinutes).toLong())
        return end.isAfter(now) && !TravelPlanner.samePlace(
            TravelPlanner.placeName(previous), TravelPlanner.pointOf(previous),
            TravelPlanner.placeName(t), TravelPlanner.pointOf(t)
        )
    }
}

/**
 * Re-measures the journey to each upcoming target and stores the departure time.
 *
 * With a recent GPS fix the route is measured from where the user actually is. Without one the
 * last measurement stands (marked not live), or a travel time the user set is used as an
 * estimate. With neither, nothing is stored -- the UI says "Check travel time" rather than
 * inventing one.
 */
class DepartureEngine(
    private val route: suspend (LatLng, LatLng, TravelMode) -> RouteSummary?,
    private val zone: ZoneId = ZoneId.systemDefault()
) {

    companion object {
        const val MAX_FIX_AGE_MS = 5 * 60_000L
        /** Targets further away than this are measured, but not re-measured every few minutes. */
        const val LIVE_WINDOW_HOURS = 3L
    }

    suspend fun refresh(
        targets: List<TravelTarget>,
        previous: Map<String, DepartureEstimateEntity>,
        fix: Fix?,
        now: LocalDateTime,
        nowMillis: Long
    ): List<DepartureEstimateEntity> {
        val usableFix = fix?.takeIf { nowMillis - it.timeMillis <= MAX_FIX_AGE_MS }
        return targets.mapNotNull { target ->
            // A stored estimate only stands for the same arrival, place and way of getting there.
            val prior = previous[target.key]?.takeIf {
                it.arrivalMillis == target.arrival.toMillis() &&
                    it.destinationLatitude == target.destination.latitude &&
                    it.destinationLongitude == target.destination.longitude &&
                    it.travelMode == target.modeName
            }
            val known = target.knownTravelMinutes
            val routable = !target.transit && !(target.knownIsUser && known > 0) && target.useFix
            val withinLiveWindow = !target.arrival.isAfter(now.plusHours(LIVE_WINDOW_HOURS))
            val measured = if (usableFix != null && routable && (withinLiveWindow || prior == null)) {
                route(usableFix.point, target.destination, target.mode)
            } else null

            when {
                measured != null -> estimate(target, measured.seconds, isLive = true, nowMillis)
                // Not measuring now: show the same time as the schedule does.
                known > 0 ->
                    estimate(target, known * 60.0, isLive = false, nowMillis, trafficAdjusted = !target.knownIsRaw)
                prior != null && !target.transit && target.useFix -> prior.copy(
                    title = target.title,
                    bufferMinutes = target.bufferMinutes,
                    departureMillis = target.arrival.minusMinutes((prior.travelMinutes + target.bufferMinutes).toLong()).toMillis(),
                    isLive = false
                )
                else -> null
            }
        }
    }

    private val TravelTarget.modeName: String get() = if (transit) "TRANSIT" else mode.name

    private fun estimate(
        target: TravelTarget,
        seconds: Double,
        isLive: Boolean,
        nowMillis: Long,
        trafficAdjusted: Boolean = false
    ): DepartureEstimateEntity {
        val plan = LeaveTimeCalculator.plan(target.arrival, seconds, target.mode, target.bufferMinutes, trafficAdjusted)
        return DepartureEstimateEntity(
            targetKey = target.key,
            title = target.title,
            destinationName = target.destinationName,
            destinationLatitude = target.destination.latitude,
            destinationLongitude = target.destination.longitude,
            travelMode = target.modeName,
            arrivalMillis = target.arrival.toMillis(),
            departureMillis = plan.departure.toMillis(),
            travelMinutes = plan.travelMinutes,
            bufferMinutes = plan.bufferMinutes,
            rushHourApplied = plan.rushHourApplied,
            isLive = isLive,
            computedAtMillis = nowMillis
        )
    }

    private fun LocalDateTime.toMillis(): Long = atZone(zone).toInstant().toEpochMilli()
}

/** Which leave alert, if any, is due for an estimate. Pure, so the timing rules are tested. */
object LeaveAlertPlanner {

    enum class Alert { LEAVE_SOON, LEAVE_NOW }

    data class Due(val estimate: DepartureEstimateEntity, val alert: Alert, val minutesLeft: Int) {
        val dedupeKey: String get() = "${estimate.targetKey}:${estimate.arrivalMillis}:$alert"
    }

    fun due(estimates: List<DepartureEstimateEntity>, nowMillis: Long, alreadySent: Set<String>): List<Due> =
        estimates.mapNotNull { e ->
            if (nowMillis >= e.arrivalMillis) return@mapNotNull null
            val secondsLeft = (e.departureMillis - nowMillis) / 1000.0
            val minutesLeft = if (secondsLeft <= 0) 0 else kotlin.math.ceil(secondsLeft / 60.0).toInt()
            val alert = when {
                minutesLeft <= 0 -> Alert.LEAVE_NOW
                minutesLeft <= LeaveTimeCalculator.FIRST_ALERT_MINUTES -> Alert.LEAVE_SOON
                else -> return@mapNotNull null
            }
            val due = Due(e, alert, minutesLeft)
            val nowKey = "${e.targetKey}:${e.arrivalMillis}:${Alert.LEAVE_NOW}"
            when {
                due.dedupeKey in alreadySent -> null
                // Never step back from "Leave now" to "Leave in N min".
                alert == Alert.LEAVE_SOON && nowKey in alreadySent -> null
                else -> due
            }
        }

    /** Minutes until the next check worth doing, given the soonest departure. */
    fun nextCheckMinutes(estimates: List<DepartureEstimateEntity>, nowMillis: Long): Long {
        val soonest = estimates.filter { it.arrivalMillis > nowMillis }
            .minOfOrNull { (it.departureMillis - nowMillis) / 60_000 } ?: return 60
        return LeaveTimeCalculator.nextCheckDelayMinutes(soonest.toInt()).coerceIn(5, 60)
    }
}
