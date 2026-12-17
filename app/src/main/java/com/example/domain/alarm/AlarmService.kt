package com.example.domain.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.domain.time.Dates
import kotlinx.coroutines.flow.MutableStateFlow

/** AlarmClockInfo wakes this service even with the activity closed. */
class AlarmService : Service() {
    companion object {
        private const val CHANNEL = "clock_alarm"
        private const val NOTIFICATION = 73001
        const val SNOOZE = "alarm.snooze"
        const val DISMISS = "alarm.dismiss"
        val ringing = MutableStateFlow<List<ClockAlarm>>(emptyList())

        fun action(context: Context, action: String) =
            Intent(context, AlarmService::class.java).setAction(action)

        fun ensureChannel(context: Context) {
            val manager = context.getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL) != null) return
            manager.createNotificationChannel(NotificationChannel(CHANNEL, "Alarm clock", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null)
            })
        }

        /** True when the user turned off the alarm channel, which hides Snooze and Dismiss. */
        fun channelBlocked(context: Context): Boolean =
            context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)
                ?.importance == NotificationManager.IMPORTANCE_NONE

        const val CHANNEL_ID = CHANNEL
    }

    private val handler = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private val vibrator by lazy { getSystemService(Vibrator::class.java) }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            SNOOZE, DISMISS -> {
                if (intent.action == SNOOZE) {
                    val until = System.currentTimeMillis() + 9 * 60_000L
                    // Snooze the stored alarm, so edits are kept and a deleted alarm stays deleted.
                    val stored = Alarms.all(this).associateBy { it.id }
                    ringing.value.forEach { ring ->
                        stored[ring.id]?.let { Alarms.save(this, it.copy(enabled = true, snoozeUntil = until)) }
                    }
                }
                stopSelf()
                return START_NOT_STICKY
            }
        }
        val alarm = Alarms.all(this).firstOrNull { it.id == intent?.getStringExtra(Alarms.KEY) && it.enabled }
        if (alarm == null) {
            if (ringing.value.isEmpty()) {
                // Started with startForegroundService(): Android requires startForeground() even
                // when there is nothing to ring, or it kills the app.
                ensureChannel(this)
                startForeground(NOTIFICATION, NotificationCompat.Builder(this, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_timely).setContentTitle("Alarm").setSilent(true).build())
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelfResult(startId)
            }
            return START_NOT_STICKY
        }

        val active = (ringing.value + alarm).distinctBy { it.id }
        ringing.value = active
        ensureChannel(this)
        val fullScreen = PendingIntent.getActivity(this, 0, Intent(this, RingActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun button(command: String) = PendingIntent.getService(this, 0, action(this, command), PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_timely)
            .setContentTitle(active.joinToString { it.label.ifBlank { "Alarm" } })
            .setContentText(Dates.formatTime(java.time.LocalTime.now()))
            .setOngoing(true).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(fullScreen).setFullScreenIntent(fullScreen, true)
            .addAction(0, "Snooze 9 min", button(SNOOZE))
            .addAction(0, "Dismiss", button(DISMISS)).build()
        startForeground(NOTIFICATION, notification)
        Alarms.save(this, alarm.copy(enabled = alarm.days != 0, snoozeUntil = 0))

        if (player == null) {
            val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
            val tone = RingtoneManager.getActualDefaultRingtoneUri(this, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            val sound = MediaPlayer()
            runCatching {
                sound.setAudioAttributes(attributes)
                sound.setWakeMode(this, PowerManager.PARTIAL_WAKE_LOCK)
                sound.setDataSource(this, tone)
                sound.isLooping = true
                sound.setOnPreparedListener { it.start() }
                sound.prepareAsync()
                player = sound
            }.onFailure { sound.release() }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 1000), 0), attributes)
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopSelf() }, 10 * 60_000L)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        player?.release()
        vibrator?.cancel()
        ringing.value = emptyList()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
