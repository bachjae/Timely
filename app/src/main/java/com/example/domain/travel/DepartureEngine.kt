package com.example.domain.travel

import com.example.data.local.DepartureEstimateEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.TaskBlockEntity
import com.example.data.remote.LatLng
import com.example.data.remote.RouteSummary
import com.example.domain.RETURN_TITLE
import com.example.domain.location.Fix
import com.example.domain.time.Dates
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
    /**
     * The trip starts somewhere other than where the phone is now (the "Back home" leg starts at
     * the event), so [knownTravelMinutes] is used instead of routing from the current fix.
     */
    val fixedOrigin: Boolean = false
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
                    fixedOrigin = t.parentTaskId != null && t.title == RETURN_TITLE && t.travelTimeMinutes > 0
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
        /** New trips beyond the live window measured per refresh. */
        const val MAX_ADVANCE_ROUTES = 4
    }

    suspend fun refresh(
        targets: List<TravelTarget>,
        previous: Map<String, DepartureEstimateEntity>,
        fix: Fix?,
        now: LocalDateTime,
        nowMillis: Long,
        /** Saved Home, used as the start when there is no recent fix and nothing measured yet. */
        home: LatLng? = null
    ): List<DepartureEstimateEntity> {
        val usableFix = fix?.takeIf { nowMillis - it.timeMillis <= MAX_FIX_AGE_MS }
        // Targets arrive soonest first. Trips beyond the live window are measured a few per pass,
        // so a week of new events can't hold up an alert that is due now.
        var advanceBudget = MAX_ADVANCE_ROUTES
        return targets.mapNotNull { target ->
            if (target.fixedOrigin) {
                return@mapNotNull estimate(target, target.knownTravelMinutes * 60.0, isLive = false, nowMillis, trafficAdjusted = true)
            }
            val prior = previous[target.key]?.takeIf {
                it.arrivalMillis == target.arrival.toMillis() &&
                    it.destinationLatitude == target.destination.latitude &&
                    it.destinationLongitude == target.destination.longitude &&
                    it.travelMode == target.mode.name
            }
            val withinLiveWindow = !target.arrival.isAfter(now.plusHours(LIVE_WINDOW_HOURS))
            val mayRoute = withinLiveWindow || (prior == null && advanceBudget > 0)
            if (!withinLiveWindow && prior == null) advanceBudget--
            val measured = if (usableFix != null && mayRoute) {
                route(usableFix.point, target.destination, target.mode)
            } else null
            // Without a fix, the start is Home. Live-window trips are re-measured from Home too
            // until a fix arrives; later ones once.
            val fromHome = if (measured == null && usableFix == null && mayRoute && (prior == null || !prior.isLive) &&
                home != null && home != target.destination) {
                route(home, target.destination, target.mode)
            } else null

            when {
                measured != null -> estimate(target, measured.seconds, isLive = true, nowMillis)
                fromHome != null -> estimate(target, fromHome.seconds, isLive = false, nowMillis)
                prior != null -> prior.copy(
                    title = target.title,
                    destinationName = target.destinationName,
                    bufferMinutes = target.bufferMinutes,
                    departureMillis = prior.arrivalMillis - (prior.travelMinutes + target.bufferMinutes) * 60_000L,
                    isLive = false
                )
                target.knownTravelMinutes > 0 ->
                    estimate(target, target.knownTravelMinutes * 60.0, isLive = false, nowMillis, trafficAdjusted = true)
                else -> null
            }
        }
    }

    private fun estimate(
        target: TravelTarget,
        seconds: Double,
        isLive: Boolean,
        nowMillis: Long,
        trafficAdjusted: Boolean = false
    ): DepartureEstimateEntity {
        val plan = LeaveTimeCalculator.plan(target.arrival, seconds, target.mode, target.bufferMinutes, trafficAdjusted, zone)
        return DepartureEstimateEntity(
            targetKey = target.key,
            title = target.title,
            destinationName = target.destinationName,
            destinationLatitude = target.destination.latitude,
            destinationLongitude = target.destination.longitude,
            travelMode = target.mode.name,
            arrivalMillis = target.arrival.toMillis(),
            departureMillis = plan.departureInstant.toEpochMilli(),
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

    /** Wake at either alert boundary even when it falls between route checks. */
    fun nextAlertCheckMillis(estimates: List<DepartureEstimateEntity>, nowMillis: Long): Long {
        var delay = nextCheckMinutes(estimates, nowMillis) * 60_000L
        for (estimate in estimates) {
            val remaining = estimate.departureMillis - nowMillis
            if (remaining <= 0 || estimate.arrivalMillis <= nowMillis) continue
            val first = remaining - LeaveTimeCalculator.FIRST_ALERT_MINUTES * 60_000L
            delay = minOf(delay, if (first > 0) first else remaining)
        }
        return delay
    }
}
