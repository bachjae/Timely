package com.example.domain.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.os.UserManagerCompat
import com.example.MainActivity
import java.time.ZonedDateTime
import java.util.UUID
import org.json.JSONObject

/** ISO weekday bits, Monday first. No selected days means ring once. */
data class ClockAlarm(
    val id: String = UUID.randomUUID().toString(),
    val minute: Int = 420,
    val label: String = "",
    val days: Int = 0,
    val enabled: Boolean = true,
    val snoozeUntil: Long = 0
) {
    fun next(now: ZonedDateTime): Long? {
        if (!enabled) return null
        if (snoozeUntil > now.toInstant().toEpochMilli()) return snoozeUntil
        for (offset in 0L..7L) {
            val date = now.toLocalDate().plusDays(offset)
            if (days != 0 && days and (1 shl date.dayOfWeek.ordinal) == 0) continue
            val first = date.atTime(minute / 60, minute % 60).atZone(now.zone)
            // During the second pass through a repeated hour, use that pass for today's alarm.
            val candidate = if (offset == 0L && now.offset != now.withEarlierOffsetAtOverlap().offset)
                first.withLaterOffsetAtOverlap() else first
            if (candidate.isAfter(now)) return candidate.toInstant().toEpochMilli()
        }
        return null
    }
}

/** One-shot alarms are already disabled when they ring. Only a missing row means deletion. */
internal fun snoozeFailures(
    active: List<ClockAlarm>,
    stored: List<ClockAlarm>,
    until: Long,
    schedule: (ClockAlarm) -> Boolean
): List<ClockAlarm> {
    val byId = stored.associateBy { it.id }
    return active.mapNotNull { byId[it.id] }.filterNot {
        schedule(it.copy(enabled = true, snoozeUntil = until))
    }
}

object Alarms {
    const val OPEN = "com.example.timely.ALARMS"
    const val KEY = "alarmId"
    private const val PREFS = "clock_alarms"
    /** Null until this process tries the move once; the result then fixes the store for the process. */
    @Volatile internal var migrated: Boolean? = null

    /**
     * Device-protected storage, so alarms can be re-armed and can ring after a reboot
     * before the first unlock. Alarms saved by an earlier build are moved over once unlocked.
     * If that move fails, this process keeps using the old file, so listeners and writes never
     * straddle two stores and a later move can't overwrite newer alarms.
     */
    fun prefs(context: Context): SharedPreferences {
        val storage = context.createDeviceProtectedStorageContext()
        if (UserManagerCompat.isUserUnlocked(context)) {
            val moved = migrated ?: synchronized(this) {
                migrated ?: runCatching { storage.moveSharedPreferencesFrom(context, PREFS) }.getOrDefault(false)
                    .also { migrated = it }
            }
            if (!moved) return context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        }
        return storage.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun all(context: Context) = prefs(context).all.mapNotNull { (id, value) -> decode(id, value as? String) }
        .sortedBy { it.minute }

    fun encode(alarm: ClockAlarm): String = JSONObject().put("minute", alarm.minute).put("label", alarm.label)
        .put("days", alarm.days).put("enabled", alarm.enabled).put("snoozeUntil", alarm.snoozeUntil).toString()

    fun decode(id: String, value: String?): ClockAlarm? = runCatching {
        val obj = JSONObject(value!!)
        ClockAlarm(id, obj.getInt("minute"), obj.getString("label"), obj.getInt("days"),
            obj.getBoolean("enabled"), obj.optLong("snoozeUntil"))
    }.getOrNull()

    fun allowed(context: Context) = android.os.Build.VERSION.SDK_INT < 31 ||
        context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

    private fun trigger(context: Context, id: String) = PendingIntent.getForegroundService(
        context, 0, Intent(context, AlarmService::class.java).setAction(id).putExtra(KEY, id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )

    @SuppressLint("ScheduleExactAlarm")
    fun save(context: Context, alarm: ClockAlarm): Boolean {
        val manager = context.getSystemService(AlarmManager::class.java)
        val at = alarm.next(ZonedDateTime.now())
        if (at == null) manager.cancel(trigger(context, alarm.id))
        else {
            if (!allowed(context)) return false
            val show = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).setAction(OPEN),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            try {
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(at, show), trigger(context, alarm.id))
            } catch (_: SecurityException) {
                return false
            }
        }
        prefs(context).edit().putString(alarm.id, encode(alarm)).apply()
        return true
    }

    fun remove(context: Context, alarm: ClockAlarm) {
        context.getSystemService(AlarmManager::class.java).cancel(trigger(context, alarm.id))
        prefs(context).edit().remove(alarm.id).apply()
        silence(context, alarm.id)
    }

    /** A deleted or switched-off alarm stops ringing, so a later Snooze can't bring it back. Others keep ringing. */
    fun silence(context: Context, id: String) {
        if (AlarmService.ringing.value.none { it.id == id }) return
        runCatching { context.startService(AlarmService.action(context, AlarmService.STOP).putExtra(KEY, id)) }
    }

    fun restore(context: Context) {
        all(context).filter { it.enabled }.forEach { save(context, it) }
    }
}

/** Re-arms alarms after a reboot, including before the first unlock (direct boot). */
class AlarmBootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_LOCKED_BOOT_COMPLETED || intent.action == Intent.ACTION_BOOT_COMPLETED) {
            Alarms.restore(context)
        }
    }
}
