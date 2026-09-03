package com.example.domain.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sin
import kotlin.random.Random

object FocusAudioSynthesizer {

    enum class SoundType(val displayName: String, val description: String) {
        PINK_NOISE("Soft Pink Noise", "Balanced frequency spectrum for deep coding focus"),
        RAIN_STREAM("Gentle Rain & Stream", "Relaxing natural acoustic ambience"),
        BINAURAL_GAMMA("40Hz Gamma Focus", "Binaural pulse for peak cognitive flow"),
        CLOCK_PULSE("Lo-Fi Rhythm Pulse", "Steady subtle metronome cadence for deep work")
    }

    private var audioTrack: AudioTrack? = null
    private var synthJob: Job? = null
    private var isPlaying = false
    private var currentType = SoundType.PINK_NOISE

    fun startSound(scope: CoroutineScope, soundType: SoundType) {
        stopSound()
        currentType = soundType
        isPlaying = true

        val sampleRate = 44100
        val bufferSize = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )

        try {
            audioTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(bufferSize * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()

            audioTrack?.play()

            synthJob = scope.launch(Dispatchers.Default) {
                val shortBuffer = ShortArray(bufferSize)
                var phase1 = 0.0
                var phase2 = 0.0
                var b0 = 0.0
                var b1 = 0.0
                var b2 = 0.0

                while (isActive && isPlaying) {
                    for (i in shortBuffer.indices) {
                        val sampleValue: Double = when (currentType) {
                            SoundType.PINK_NOISE -> {
                                val white = Random.nextDouble(-1.0, 1.0)
                                b0 = 0.99765 * b0 + white * 0.0990460
                                b1 = 0.96300 * b1 + white * 0.1444730
                                b2 = 0.57000 * b2 + white * 0.5362480
                                (b0 + b1 + b2 + white * 0.1) * 0.15
                            }
                            SoundType.RAIN_STREAM -> {
                                val white = Random.nextDouble(-1.0, 1.0)
                                b0 = 0.98 * b0 + white * 0.15
                                val gentleWave = sin(phase1) * 0.3
                                phase1 += 2.0 * Math.PI * 0.4 / sampleRate
                                (b0 + gentleWave * white) * 0.2
                            }
                            SoundType.BINAURAL_GAMMA -> {
                                // 200 Hz carrier with 40 Hz difference
                                val carrier = sin(phase1)
                                val mod = sin(phase2)
                                phase1 += 2.0 * Math.PI * 220.0 / sampleRate
                                phase2 += 2.0 * Math.PI * 40.0 / sampleRate
                                carrier * mod * 0.35
                            }
                            SoundType.CLOCK_PULSE -> {
                                val pulseFreq = 1.0 // 1 tick per second
                                val mod = kotlin.math.max(0.0, sin(phase1))
                                val tone = sin(phase2)
                                phase1 += 2.0 * Math.PI * pulseFreq / sampleRate
                                phase2 += 2.0 * Math.PI * 440.0 / sampleRate
                                val tick = if (mod > 0.97) tone * 0.4 else 0.0
                                tick
                            }
                        }

                        val clamped = sampleValue.coerceIn(-1.0, 1.0)
                        shortBuffer[i] = (clamped * 32767.0).toInt().toShort()
                    }
                    audioTrack?.write(shortBuffer, 0, shortBuffer.size)
                }
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun stopSound() {
        isPlaying = false
        synthJob?.cancel()
        synthJob = null
        try {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        } catch (e: Exception) {
            // Ignore
        }
        audioTrack = null
    }

    fun isCurrentlyPlaying(): Boolean = isPlaying
    fun getActiveSoundType(): SoundType = currentType
}
