package com.example.stt

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume

data class SystemSpeechDiagnostics(
    val speechServiceAvailable: Boolean,
    val onDeviceAvailable: Boolean
)

/**
 * Built-in Android SpeechRecognizer wrapper tuned for Bengali (`bn-BD` / `bn-IN`).
 *
 * Key reliability improvements:
 * - Only sends `EXTRA_PREFER_OFFLINE = true` when requested AND on-device recognition is
 *   actually available (prevents silent failures / ERROR_LANGUAGE_UNAVAILABLE on phones
 *   without the offline Bengali voice pack downloaded).
 * - Waits 250ms before retrying without offline preference to avoid `ERROR_RECOGNIZER_BUSY`.
 * - Tracks `shouldFallbackToPopup` so callers can seamlessly launch `VoicePromptActivity`
 *   if an OEM restricts background `SpeechRecognizer` calls.
 */
class AndroidSpeechRecognizerEngine(private val context: Context) {

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val listeningFlag = AtomicBoolean(false)

    private var activeRecognizer: SpeechRecognizer? = null
    private var activeContinuation: CancellableContinuation<TranscriptionResult>? = null

    val isListening: Boolean
        get() = listeningFlag.get()

    fun diagnostics(): SystemSpeechDiagnostics {
        val serviceOk = isAvailable()
        val onDeviceOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext) }
                .getOrDefault(false)
        } else {
            false
        }
        return SystemSpeechDiagnostics(
            speechServiceAvailable = serviceOk,
            onDeviceAvailable = onDeviceOk
        )
    }

    fun isAvailable(): Boolean {
        return runCatching { SpeechRecognizer.isRecognitionAvailable(appContext) }
            .getOrDefault(false)
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { activeRecognizer?.stopListening() }
        }
    }

    fun cancel() {
        mainHandler.post {
            val cont = activeContinuation
            activeContinuation = null
            listeningFlag.set(false)
            destroyRecognizerOnMain()
            if (cont != null && cont.isActive) {
                cont.resume(
                    TranscriptionResult(
                        text = "",
                        success = false,
                        statusMessage = "বাতিল করা হয়েছে।"
                    )
                )
            }
        }
    }

    fun release() {
        cancel()
    }

    suspend fun listenOnce(
        localeTag: String = "bn-BD",
        preferOffline: Boolean = true,
        strictOfflineOnly: Boolean = true,
        onReady: () -> Unit = {},
        onPartialResult: (String) -> Unit = {},
        onAmplitude: (Float) -> Unit = {}
    ): TranscriptionResult {
        val diag = diagnostics()

        if (strictOfflineOnly) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !diag.onDeviceAvailable) {
                return TranscriptionResult(
                    text = "",
                    success = false,
                    statusMessage = "অফলাইন বাংলা ভয়েস প্যাক এই ফোনে নেই। নিচে 'Offline বাংলা প্যাক' বাটনে ট্যাপ করে ডাউনলোড করুন, অথবা Sherpa-ONNX মডেল দিন।"
                )
            }
            if (!diag.speechServiceAvailable && !diag.onDeviceAvailable) {
                return TranscriptionResult(
                    text = "",
                    success = false,
                    statusMessage = "ফোনে কোনো অফলাইন Speech ইঞ্জিন নেই। Sherpa-ONNX বাংলা মডেল রাখুন অথবা Google Speech Services-এ offline বাংলা প্যাক ডাউনলোড করুন।"
                )
            }
        } else if (!diag.speechServiceAvailable) {
            return TranscriptionResult(
                text = "",
                success = false,
                statusMessage = "${POPUP_FALLBACK_PREFIX}এই ফোনে সরাসরি Speech সার্ভিস পাওয়া যায়নি — সিস্টেম পপআপ মাইক খুলছে।"
            )
        }

        val tryOfflineFirst = strictOfflineOnly || (preferOffline && diag.onDeviceAvailable)

        val firstAttempt = performRecognitionAttempt(
            localeTag = localeTag,
            preferOffline = tryOfflineFirst,
            strictOfflineOnly = strictOfflineOnly,
            onReady = onReady,
            onPartialResult = onPartialResult,
            onAmplitude = onAmplitude
        )

        val shouldRetryWithoutOffline = !strictOfflineOnly &&
            tryOfflineFirst &&
            !firstAttempt.success &&
            firstAttempt.statusMessage == RETRY_WITHOUT_OFFLINE_TOKEN

        if (shouldRetryWithoutOffline) {
            delay(250L)
            return performRecognitionAttempt(
                localeTag = localeTag,
                preferOffline = false,
                strictOfflineOnly = false,
                onReady = onReady,
                onPartialResult = onPartialResult,
                onAmplitude = onAmplitude
            )
        }

        return firstAttempt
    }

    private suspend fun performRecognitionAttempt(
        localeTag: String,
        preferOffline: Boolean,
        strictOfflineOnly: Boolean,
        onReady: () -> Unit,
        onPartialResult: (String) -> Unit,
        onAmplitude: (Float) -> Unit
    ): TranscriptionResult = suspendCancellableCoroutine { continuation ->
        val startedAtMs = System.currentTimeMillis()
        val finished = AtomicBoolean(false)
        var lastPartialText = ""
        var maxRmsPercent = 0
        var heardBeginningOfSpeech = false

        val timeoutRunnable = Runnable {
            if (finished.compareAndSet(false, true)) {
                listeningFlag.set(false)
                activeContinuation = null
                destroyRecognizerOnMain()
                val fallbackText = lastPartialText.trim()
                if (fallbackText.isNotEmpty()) {
                    if (continuation.isActive) {
                        continuation.resume(
                            TranscriptionResult(
                                text = fallbackText,
                                success = true,
                                statusMessage = "শোনা গেছে: $fallbackText",
                                durationMs = System.currentTimeMillis() - startedAtMs
                            )
                        )
                    }
                } else if (continuation.isActive) {
                    val diagMsg = if (!heardBeginningOfSpeech && maxRmsPercent < 8) {
                        "মাইক থেকে কোনো শব্দ আসেনি (Peak: ${maxRmsPercent}%)। ব্রাউজার এমুলেটরে মাইক কাজ করে না — আসল Android ফোনে APK ইনস্টল করে চেক করুন, অথবা বাংলা লিখে 'Run Command' চাপুন।"
                    } else {
                        "মাইকে শব্দ এসেছে (Peak: ${maxRmsPercent}%), কিন্তু বাংলা কথা বোঝা যায়নি। 'bn-IN' বা 'পপআপ মাইক' দিয়ে আবার চেষ্টা করুন।"
                    }
                    continuation.resume(
                        TranscriptionResult(
                            text = "",
                            success = false,
                            statusMessage = diagMsg,
                            durationMs = System.currentTimeMillis() - startedAtMs
                        )
                    )
                }
            }
        }

        fun finish(result: TranscriptionResult) {
            if (!finished.compareAndSet(false, true)) return
            mainHandler.removeCallbacks(timeoutRunnable)
            listeningFlag.set(false)
            activeContinuation = null
            destroyRecognizerOnMain()
            if (continuation.isActive) {
                continuation.resume(result)
            }
        }

        continuation.invokeOnCancellation {
            mainHandler.post {
                if (finished.compareAndSet(false, true)) {
                    mainHandler.removeCallbacks(timeoutRunnable)
                    listeningFlag.set(false)
                    activeContinuation = null
                    destroyRecognizerOnMain()
                }
            }
        }

        mainHandler.post {
            try {
                destroyRecognizerOnMain()
                val recognizer = if (strictOfflineOnly &&
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                    SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
                ) {
                    SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
                } else {
                    SpeechRecognizer.createSpeechRecognizer(appContext)
                }
                activeRecognizer = recognizer
                activeContinuation = continuation
                listeningFlag.set(true)

                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        if (!finished.get()) {
                            onReady()
                        }
                    }

                    override fun onBeginningOfSpeech() {
                        if (!finished.get()) {
                            heardBeginningOfSpeech = true
                        }
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        if (finished.get()) return
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        val pct = (normalized * 100f).toInt()
                        if (pct > maxRmsPercent) {
                            maxRmsPercent = pct
                        }
                        onAmplitude(normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) = Unit

                    override fun onEndOfSpeech() {
                        onAmplitude(0f)
                    }

                    override fun onError(error: Int) {
                        val duration = System.currentTimeMillis() - startedAtMs
                        val partial = lastPartialText.trim()
                        if (partial.isNotEmpty() &&
                            (error == SpeechRecognizer.ERROR_NO_MATCH ||
                                error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT ||
                                error == SpeechRecognizer.ERROR_CLIENT)
                        ) {
                            finish(
                                TranscriptionResult(
                                    text = partial,
                                    success = true,
                                    statusMessage = "শোনা গেছে: $partial",
                                    durationMs = duration
                                )
                            )
                            return
                        }

                        if (!strictOfflineOnly && preferOffline &&
                            (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                                error == SpeechRecognizer.ERROR_SERVER ||
                                error == SpeechRecognizer.ERROR_NETWORK ||
                                error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                                error == SpeechRecognizer.ERROR_CLIENT ||
                                error == SpeechRecognizer.ERROR_NO_MATCH)
                        ) {
                            finish(
                                TranscriptionResult(
                                    text = "",
                                    success = false,
                                    statusMessage = RETRY_WITHOUT_OFFLINE_TOKEN,
                                    durationMs = duration
                                )
                            )
                            return
                        }

                        val needsPopup = !strictOfflineOnly &&
                            (error == SpeechRecognizer.ERROR_CLIENT ||
                                error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                                error == SpeechRecognizer.ERROR_AUDIO)
                        val readable = when {
                            strictOfflineOnly && (error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ||
                                error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                                error == SpeechRecognizer.ERROR_NETWORK ||
                                error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT ||
                                error == SpeechRecognizer.ERROR_SERVER) ->
                                "Offline বাংলা ($localeTag) প্যাক এই ডিভাইসে ডাউনলোড করা নেই (error $error)। আসল ফোনে 'Offline বাংলা প্যাক সেটিংস' থেকে ডাউনলোড করুন, অথবা Sherpa-ONNX মডেল দিন।"
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT && !heardBeginningOfSpeech && maxRmsPercent < 8 ->
                                "মাইক থেকে কোনো শব্দ আসেনি (Peak: ${maxRmsPercent}%)। ব্রাউজার এমুলেটরে মাইক কাজ করে না — আসল ফোনে APK দিয়ে চেক করুন, অথবা বাংলা লিখে 'Run Command' চাপুন।"
                            error == SpeechRecognizer.ERROR_NO_MATCH && maxRmsPercent >= 8 ->
                                "মাইকে শব্দ এসেছে (Peak: ${maxRmsPercent}%), কিন্তু '$localeTag' কথা শনাক্ত হয়নি। 'bn-IN' অথবা 'Sherpa-ONNX' দিয়ে চেষ্টা করুন।"
                            else -> "${describeSpeechError(error)} (Peak: ${maxRmsPercent}%, code $error)"
                        }
                        finish(
                            TranscriptionResult(
                                text = "",
                                success = false,
                                statusMessage = if (needsPopup) "$POPUP_FALLBACK_PREFIX$readable" else readable,
                                durationMs = duration
                            )
                        )
                    }

                    override fun onResults(results: Bundle?) {
                        val duration = System.currentTimeMillis() - startedAtMs
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val best = matches?.firstOrNull { it.isNotBlank() }?.trim()
                            ?: lastPartialText.trim()

                        if (best.isNotEmpty()) {
                            finish(
                                TranscriptionResult(
                                    text = best,
                                    success = true,
                                    statusMessage = "শোনা গেছে: $best",
                                    durationMs = duration
                                )
                            )
                        } else {
                            finish(
                                TranscriptionResult(
                                    text = "",
                                    success = false,
                                    statusMessage = "কথা স্পষ্ট বোঝা যায়নি — আরেকবার বলুন।",
                                    durationMs = duration
                                )
                            )
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        if (finished.get()) return
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull { it.isNotBlank() }
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotEmpty()) {
                            lastPartialText = partial
                            onPartialResult(partial)
                        }
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                    )
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                    if (preferOffline) {
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2500L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
                    putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                }

                mainHandler.postDelayed(timeoutRunnable, 15_000L)
                recognizer.startListening(intent)
            } catch (t: Throwable) {
                finish(
                    TranscriptionResult(
                        text = "",
                        success = false,
                        statusMessage = "${POPUP_FALLBACK_PREFIX}মাইক শুরু করা যায়নি: ${t.message ?: "unknown error"}"
                    )
                )
            }
        }
    }

    private fun destroyRecognizerOnMain() {
        val recognizer = activeRecognizer ?: return
        activeRecognizer = null
        runCatching { recognizer.cancel() }
        runCatching { recognizer.destroy() }
    }

    companion object {
        const val POPUP_FALLBACK_PREFIX = "POPUP_FALLBACK:"
        private const val RETRY_WITHOUT_OFFLINE_TOKEN = "OFFLINE_RETRY"

        fun describeSpeechError(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "অডিও রেকর্ডিং সমস্যা (মাইক অন্য অ্যাপ ব্যবহার করছে কিনা দেখুন)।"
            SpeechRecognizer.ERROR_CLIENT -> "ফোনের Speech সার্ভিস সরাসরি রেসপন্স দেয়নি — 'পপআপ মাইক' চালু হচ্ছে।"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "মাইক্রোফোন অনুমতি দেওয়া নেই (RECORD_AUDIO grant করুন)।"
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ইন্টারনেট বা বাংলা offline pack পাওয়া যায়নি। ইন্টারনেট চালু করুন অথবা Google Speech-এ বাংলা ডাউনলোড করুন।"
            SpeechRecognizer.ERROR_NO_MATCH -> "বাংলা কথা বোঝা যায়নি — একটু স্পষ্ট ও কাছ থেকে বলুন।"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech সার্ভিস ব্যস্ত — পপআপ মাইক ব্যবহার করুন অথবা ১ সেকেন্ড পরে আবার ট্যাপ করুন।"
            SpeechRecognizer.ERROR_SERVER -> "Speech সার্ভারে সংযোগ করা যায়নি। ইন্টারনেট বা offline Bengali pack চেক করুন।"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "কোনো কথা শোনা যায়নি — ট্যাপ করে সাথে সাথে বাংলায় বলুন।"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "বাংলা ($error) ভাষা প্যাক নেই — 'bn-IN' বেছে নিন অথবা Google Speech-এ বাংলা ডাউনলোড করুন।"
            else -> "ভয়েস এরর (code $error) — 'পপআপ মাইক' দিয়ে চেষ্টা করুন।"
        }
    }
}
