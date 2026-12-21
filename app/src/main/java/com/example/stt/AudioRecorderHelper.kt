package com.example.stt

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class AudioRecorderHelper(private val context: Context) {

    private val isRecordingFlag = AtomicBoolean(false)

    val isRecording: Boolean
        get() = isRecordingFlag.get()

    fun hasMicPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun requestStop() {
        isRecordingFlag.set(false)
    }

    @SuppressLint("MissingPermission")
    suspend fun recordUntilSilenceOrStop(
        maxDurationMs: Long = 10_000L,
        silenceThresholdRms: Double = 320.0,
        silenceDurationMs: Long = 1_600L,
        onAmplitude: (Float) -> Unit = {}
    ): Result<ShortArray> = withContext(Dispatchers.IO) {
        if (!hasMicPermission()) {
            return@withContext Result.failure(
                SecurityException("Microphone permission (RECORD_AUDIO) is not granted.")
            )
        }

        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuffer <= 0) {
            return@withContext Result.failure(
                IllegalStateException("Device does not support 16kHz mono PCM capture.")
            )
        }

        val bufferSizeBytes = maxOf(minBuffer * 2, FRAME_SIZE_SAMPLES * 2 * 4)
        var recorder: AudioRecord? = null

        try {
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufferSizeBytes
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) {
                return@withContext Result.failure(
                    IllegalStateException("AudioRecord failed to initialize on this device.")
                )
            }

            isRecordingFlag.set(true)
            recorder.startRecording()

            val frame = ShortArray(FRAME_SIZE_SAMPLES)
            val collected = ArrayList<Short>(SAMPLE_RATE * 6)
            val startMs = System.currentTimeMillis()
            var lastVoiceMs = startMs
            var heardSpeech = false

            while (isRecordingFlag.get()) {
                val readCount = recorder.read(frame, 0, frame.size)
                if (readCount > 0) {
                    for (i in 0 until readCount) {
                        collected.add(frame[i])
                    }
                    val rms = computeRms(frame, readCount)
                    val normalizedLevel = (rms / 2400.0).toFloat().coerceIn(0f, 1f)
                    onAmplitude(normalizedLevel)

                    val now = System.currentTimeMillis()
                    if (rms >= silenceThresholdRms) {
                        heardSpeech = true
                        lastVoiceMs = now
                    }
                    val elapsed = now - startMs
                    if (elapsed >= maxDurationMs) break
                    if (heardSpeech && (now - lastVoiceMs) >= silenceDurationMs && elapsed >= 1_200L) {
                        break
                    }
                } else if (readCount < 0) {
                    break
                }
            }

            Result.success(collected.toShortArray())
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            isRecordingFlag.set(false)
            runCatching {
                recorder?.stop()
            }
            runCatching {
                recorder?.release()
            }
        }
    }

    private fun computeRms(samples: ShortArray, count: Int): Double {
        if (count <= 0) return 0.0
        var sumSq = 0.0
        for (i in 0 until count) {
            val s = samples[i].toDouble()
            sumSq += s * s
        }
        return sqrt(sumSq / count)
    }

    companion object {
        const val SAMPLE_RATE = 16_000
        private const val FRAME_SIZE_SAMPLES = 1_600 // 100ms chunks at 16kHz
    }
}
