package com.example.shield

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.example.data.SoundscapeType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Offline procedural ambient soundscape engine using Android AudioTrack.
 * Generates warm brown noise, soft rain, calm focus harmonic hum, and a
 * gentle completion singing-bowl chime without requiring internet or external MP3s.
 */
class FocusAudioEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var playbackJob: Job? = null
    @Volatile
    private var currentVolume: Float = 0.55f
    @Volatile
    private var activeType: SoundscapeType = SoundscapeType.NONE

    fun setVolume(volume: Float) {
        currentVolume = volume.coerceIn(0.05f, 1.0f)
    }

    fun start(type: SoundscapeType, volume: Float = currentVolume) {
        currentVolume = volume.coerceIn(0.05f, 1.0f)
        if (type == SoundscapeType.NONE) {
            stop()
            return
        }
        if (activeType == type && playbackJob?.isActive == true) {
            return
        }
        stop()
        activeType = type

        playbackJob = scope.launch {
            val sampleRate = 22050
            val minBuffer = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(2048)

            val track = try {
                AudioTrack.Builder()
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
                    .setBufferSizeInBytes(minBuffer * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            } catch (e: Exception) {
                Log.w("FocusAudio", "Unable to initialize AudioTrack: ${e.message}")
                return@launch
            }

            try {
                track.play()
                val chunkSamples = 1024
                val buffer = ShortArray(chunkSamples)
                var brownLast = 0.0
                var rainFilter = 0.0
                var rainDropEnv = 0.0
                var phase1 = 0.0
                var phase2 = 0.0
                var lfoPhase = 0.0
                val rand = Random(System.currentTimeMillis())

                while (isActive) {
                    val vol = currentVolume.toDouble()
                    when (type) {
                        SoundscapeType.BROWN_NOISE -> {
                            for (i in 0 until chunkSamples) {
                                val white = rand.nextDouble(-1.0, 1.0)
                                brownLast = (brownLast + (0.028 * white)) / 1.028
                                val sample = (brownLast * 3.1 * vol).coerceIn(-0.92, 0.92)
                                buffer[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                            }
                        }
                        SoundscapeType.SOFT_RAIN -> {
                            for (i in 0 until chunkSamples) {
                                val white = rand.nextDouble(-1.0, 1.0)
                                rainFilter = 0.84 * rainFilter + 0.16 * white
                                if (rand.nextInt(900) == 0) {
                                    rainDropEnv = rand.nextDouble(0.35, 0.75)
                                }
                                rainDropEnv *= 0.9965
                                val patter = white * rainDropEnv * 0.25
                                val sample = ((rainFilter * 0.85 + patter) * vol).coerceIn(-0.9, 0.9)
                                buffer[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                            }
                        }
                        SoundscapeType.FOCUS_HUM -> {
                            val step1 = 2.0 * PI * 144.0 / sampleRate
                            val step2 = 2.0 * PI * 216.0 / sampleRate
                            val lfoStep = 2.0 * PI * 0.12 / sampleRate
                            for (i in 0 until chunkSamples) {
                                val breath = 0.72 + 0.28 * sin(lfoPhase)
                                val tone = (0.55 * sin(phase1) + 0.30 * sin(phase2)) * breath
                                val sample = (tone * 0.42 * vol).coerceIn(-0.85, 0.85)
                                buffer[i] = (sample * Short.MAX_VALUE).toInt().toShort()
                                phase1 += step1
                                phase2 += step2
                                lfoPhase += lfoStep
                                if (phase1 > 2.0 * PI) phase1 -= 2.0 * PI
                                if (phase2 > 2.0 * PI) phase2 -= 2.0 * PI
                                if (lfoPhase > 2.0 * PI) lfoPhase -= 2.0 * PI
                            }
                        }
                        SoundscapeType.NONE -> break
                    }
                    track.write(buffer, 0, chunkSamples)
                }
            } catch (e: Exception) {
                Log.w("FocusAudio", "Audio playback loop ended: ${e.message}")
            } finally {
                runCatching {
                    track.pause()
                    track.flush()
                    track.release()
                }
            }
        }
    }

    fun stop() {
        activeType = SoundscapeType.NONE
        playbackJob?.cancel()
        playbackJob = null
    }

    fun playCompletionChime() {
        scope.launch {
            val sampleRate = 22050
            val durationSec = 1.6
            val totalSamples = (sampleRate * durationSec).toInt()
            val samples = ShortArray(totalSamples)
            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sampleRate
                val env = exp(-t * 2.4) * (1.0 - exp(-t * 45.0))
                val wave = 0.65 * sin(2.0 * PI * 528.0 * t) +
                    0.25 * sin(2.0 * PI * 792.0 * t) +
                    0.10 * sin(2.0 * PI * 1056.0 * t)
                val value = (wave * env * 0.55).coerceIn(-0.9, 0.9)
                samples[i] = (value * Short.MAX_VALUE).toInt().toShort()
            }

            val track = try {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sampleRate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(totalSamples * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
            } catch (_: Exception) {
                return@launch
            }

            try {
                track.write(samples, 0, totalSamples)
                track.play()
                kotlinx.coroutines.delay(1700L)
            } finally {
                runCatching {
                    track.stop()
                    track.release()
                }
            }
        }
    }

    fun release() {
        stop()
        scope.cancel()
    }
}
