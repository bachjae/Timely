package com.example.domain.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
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
        /** Stops one alarm (deleted or switched off) and leaves any others ringing. */
        const val STOP = "alarm.stop"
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
                    val failed = snoozeFailures(ringing.value, Alarms.all(this), until) {
                        try {
                            Alarms.save(this, it)
                        } catch (_: RuntimeException) {
                            // AlarmManager can also reject a request when the app hits its quota.
                            false
                        }
                    }
                    if (failed.isNotEmpty()) {
                        ringing.value = failed
                        getSystemService(NotificationManager::class.java)
                            .notify(NOTIFICATION, notification(failed, snoozeFailed = true))
                        return START_NOT_STICKY
                    }
                }
                stopSelf()
                return START_NOT_STICKY
            }
            STOP -> {
                val left = ringing.value.filterNot { it.id == intent.getStringExtra(Alarms.KEY) }
                if (left.isEmpty()) stopSelf()
                else if (left.size != ringing.value.size) {
                    ringing.value = left
                    getSystemService(NotificationManager::class.java).notify(NOTIFICATION, notification(left))
                }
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
        startForeground(NOTIFICATION, notification(active))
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
                sound.setOnErrorListener { _, _, _ -> beep(); true }
                sound.prepareAsync()
                player = sound
            }.onFailure { sound.release(); beep() }
            vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 1000), 0), attributes)
        }
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({ stopSelf() }, 10 * 60_000L)
        return START_NOT_STICKY
    }

    private fun notification(active: List<ClockAlarm>, snoozeFailed: Boolean = false): android.app.Notification {
        val fullScreen = PendingIntent.getActivity(this, 0, Intent(this, RingActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun button(command: String) = PendingIntent.getService(this, 0, action(this, command), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_timely)
            .setContentTitle(active.joinToString { it.label.ifBlank { "Alarm" } })
            .setContentText(if (snoozeFailed) "Snooze failed. Try again or dismiss." else Dates.formatTime(java.time.LocalTime.now()))
            .setOngoing(true).setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setContentIntent(fullScreen).setFullScreenIntent(fullScreen, true)
            .addAction(0, "Snooze 9 min", button(SNOOZE))
            .addAction(0, if (active.size > 1) "Dismiss all" else "Dismiss", button(DISMISS)).build()
    }

    // A custom tone can be unreadable (e.g. on storage that is still locked after a reboot).
    // Fall back to a generated beep so the alarm is never vibration-only.
    private val beeper = Handler(Looper.getMainLooper())
    private var tone: ToneGenerator? = null
    private fun beep() {
        player?.release()
        player = null
        if (tone != null) return
        val generator = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME) }.getOrNull() ?: return
        tone = generator
        beeper.post(object : Runnable {
            override fun run() {
                generator.startTone(ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD, 1_200)
                beeper.postDelayed(this, 2_000)
            }
        })
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        beeper.removeCallbacksAndMessages(null)
        tone?.release()
        player?.release()
        vibrator?.cancel()
        ringing.value = emptyList()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }
}
