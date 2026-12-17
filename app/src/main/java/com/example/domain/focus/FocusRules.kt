package com.example.domain.focus

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.location.LocationManager
import androidx.core.location.LocationManagerCompat
import com.example.domain.location.Locations
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import java.time.LocalDateTime
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class FocusPlace(val name: String, val lat: Double, val lon: Double, val radius: Int = 200)

data class FocusRule(
    val id: String = UUID.randomUUID().toString(),
    val packages: Set<String> = emptySet(),
    val enabled: Boolean = true,
    val start: Int = 540,
    val end: Int = 1020,
    val days: Int = 31,
    val place: FocusPlace? = null
) {
    /** An overnight span belongs to the weekday it starts on. The end is exclusive. */
    fun active(now: LocalDateTime, inside: Boolean): Boolean {
        if (!enabled) return false
        if (place != null) return inside
        val minute = now.hour * 60 + now.minute
        val weekday = if (end < start && minute < end) now.dayOfWeek.minus(1) else now.dayOfWeek
        if (days and (1 shl weekday.ordinal) == 0) return false
        return if (start <= end) minute in start until end else minute >= start || minute < end
    }
}

object FocusRules {
    fun prefs(context: Context) = context.getSharedPreferences("focus_rules", Context.MODE_PRIVATE)

    fun read(context: Context): List<FocusRule> = prefs(context).all.mapNotNull { (key, value) ->
        if (!key.startsWith("rule:")) return@mapNotNull null
        decode(key.removePrefix("rule:"), value as? String)
    }.sortedBy { it.start }

    fun encode(rule: FocusRule): String {
        val obj = JSONObject().put("apps", JSONArray(rule.packages)).put("enabled", rule.enabled)
            .put("start", rule.start).put("end", rule.end).put("days", rule.days)
        rule.place?.let { point ->
            obj.put("place", JSONObject().put("name", point.name).put("lat", point.lat)
                .put("lon", point.lon).put("radius", point.radius))
        }
        return obj.toString()
    }

    fun decode(id: String, value: String?): FocusRule? = runCatching {
        val json = JSONObject(value!!)
        val apps = json.getJSONArray("apps")
        FocusRule(id, (0 until apps.length()).map { apps.getString(it) }.toSet(),
            json.getBoolean("enabled"), json.getInt("start"), json.getInt("end"), json.getInt("days"),
            json.optJSONObject("place")?.let { FocusPlace(it.getString("name"), it.getDouble("lat"),
                it.getDouble("lon"), it.getInt("radius")) })
    }.getOrNull()

    fun save(context: Context, rule: FocusRule) {
        prefs(context).edit().putString("rule:${rule.id}", encode(rule)).apply()
        register(context, rule)
    }

    fun remove(context: Context, rule: FocusRule) {
        prefs(context).edit().remove("rule:${rule.id}").apply()
        register(context, rule.copy(enabled = false))
    }

    fun canLocate(context: Context) = Locations.hasPrecise(context) && Locations.hasBackground(context) &&
        LocationManagerCompat.isLocationEnabled(context.getSystemService(LocationManager::class.java))

    fun restore(context: Context) {
        read(context).filter { it.place != null }.forEach { register(context, it) }
    }

    /**
     * Location access can be revoked and restored without an exit event. Drop membership while
     * it is missing, and re-register failed fences once it is back, so only a fresh entry counts.
     */
    fun revalidate(context: Context) {
        val prefs = prefs(context)
        val placed = read(context).filter { it.place != null && it.enabled }
        if (!canLocate(context)) {
            placed.filter { prefs.contains("fence:${it.id}") || prefs.contains("inside:${it.id}") }.forEach { forget(context, it.id) }
        } else {
            placed.filter { prefs.getBoolean("error:${it.id}", false) || !prefs.contains("fence:${it.id}") }
                .forEach { register(context, it) }
        }
    }

    /**
     * Membership can't be trusted any more. Drop the fence too, so a late callback from it is
     * ignored; [revalidate] registers a new one, whose first event confirms membership afresh.
     */
    internal fun forget(context: Context, id: String) {
        val prefs = prefs(context)
        prefs.getString("fence:$id", null)?.let { old ->
            runCatching { LocationServices.getGeofencingClient(context).removeGeofences(listOf(old)) }
        }
        prefs.edit().remove("inside:$id").remove("fence:$id").putBoolean("error:$id", true).apply()
    }

    /**
     * After a process restart (revoking a permission kills the app) an outage may have gone
     * unseen. Re-register every place rule so only a fresh entry event can block apps.
     */
    fun reverify(context: Context) {
        read(context).filter { it.place != null && it.enabled }.forEach { register(context, it) }
    }

    /** New ids on edit prevent delayed callbacks for a previous pin from activating a rule. */
    @SuppressLint("MissingPermission")
    private fun register(context: Context, rule: FocusRule) {
        val prefs = prefs(context)
        val last = prefs.getString("fence:${rule.id}", null)
        val requestId = "${rule.id}/${UUID.randomUUID()}"
        val point = rule.place
        prefs.edit().remove("inside:${rule.id}").remove("error:${rule.id}").remove("fence:${rule.id}").apply()
        if (last != null) runCatching { LocationServices.getGeofencingClient(context).removeGeofences(listOf(last)) }
        if (point == null || !rule.enabled) return
        fun failed() {
            if (prefs.getString("fence:${rule.id}", null) == requestId) {
                prefs.edit().putBoolean("error:${rule.id}", true).remove("inside:${rule.id}").apply()
            }
        }
        prefs.edit().putString("fence:${rule.id}", requestId).apply()
        if (!canLocate(context)) { failed(); return }
        val fence = Geofence.Builder().setRequestId(requestId)
            .setCircularRegion(point.lat, point.lon, point.radius.toFloat())
            .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_ENTER or Geofence.GEOFENCE_TRANSITION_EXIT)
            .setExpirationDuration(Geofence.NEVER_EXPIRE).build()
        val request = GeofencingRequest.Builder().setInitialTrigger(GeofencingRequest.INITIAL_TRIGGER_ENTER)
            .addGeofence(fence).build()
        val pending = PendingIntent.getBroadcast(context, 0, Intent(context, FocusFenceReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE)
        runCatching {
            LocationServices.getGeofencingClient(context).addGeofences(request, pending).addOnFailureListener { failed() }
        }.onFailure { failed() }
    }
}

class FocusFenceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = GeofencingEvent.fromIntent(intent) ?: return
        val prefs = FocusRules.prefs(context)
        // Without location access an event can't be confirmed; revalidate re-registers later.
        if (!FocusRules.canLocate(context)) {
            FocusRules.read(context).filter { it.place != null && it.enabled }.forEach { FocusRules.forget(context, it.id) }
            return
        }
        if (event.hasError()) {
            // Includes GEOFENCE_NOT_AVAILABLE when location is switched off. Drop the fences so a
            // late event from them is ignored; revalidate registers new ones once location is back.
            FocusRules.read(context).filter { it.place != null && it.enabled }.forEach { FocusRules.forget(context, it.id) }
            return
        }
        for (fence in event.triggeringGeofences.orEmpty()) {
            val id = fence.requestId.substringBefore('/')
            if (prefs.getString("fence:$id", null) == fence.requestId) {
                val entered = event.geofenceTransition == Geofence.GEOFENCE_TRANSITION_ENTER
                prefs.edit().putBoolean("inside:$id", entered).remove("error:$id").apply()
            }
        }
    }
}
