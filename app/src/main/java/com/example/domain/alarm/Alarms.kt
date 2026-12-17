package com.example.domain.alarm

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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
            val candidate = date.atTime(minute / 60, minute % 60).atZone(now.zone)
            if (candidate.isAfter(now)) return candidate.toInstant().toEpochMilli()
        }
        return null
    }
}

object Alarms {
    const val OPEN = "com.example.timely.ALARMS"
    const val KEY = "alarmId"
    fun prefs(context: Context) = context.getSharedPreferences("clock_alarms", Context.MODE_PRIVATE)

    fun all(context: Context) = prefs(context).all.mapNotNull { (id, value) ->
        runCatching {
            val obj = JSONObject(value as String)
            ClockAlarm(id, obj.getInt("minute"), obj.getString("label"), obj.getInt("days"),
                obj.getBoolean("enabled"), obj.optLong("snoozeUntil"))
        }.getOrNull()
    }.sortedBy { it.minute }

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
        val record = JSONObject().put("minute", alarm.minute).put("label", alarm.label)
            .put("days", alarm.days).put("enabled", alarm.enabled).put("snoozeUntil", alarm.snoozeUntil)
        prefs(context).edit().putString(alarm.id, record.toString()).apply()
        return true
    }

    fun remove(context: Context, alarm: ClockAlarm) {
        context.getSystemService(AlarmManager::class.java).cancel(trigger(context, alarm.id))
        prefs(context).edit().remove(alarm.id).apply()
    }

    fun restore(context: Context) {
        all(context).filter { it.enabled }.forEach { save(context, it) }
    }
}
