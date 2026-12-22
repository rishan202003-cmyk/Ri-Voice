package com.example.stt

import android.content.Context
import com.example.accessibility.AccessibilityBridge
import com.example.data.BubbleVisualState
import com.example.data.OperatorPreferences
import com.example.data.OperatorStateBus
import com.example.data.SttEngineMode
import com.example.input.TextInjector
import com.example.parser.BengaliCommandParser
import com.example.parser.VoiceIntent
import com.example.registry.AppAliasRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

data class CommandExecutionOutcome(
    val rawText: String,
    val intent: VoiceIntent,
    val intentLabel: String,
    val success: Boolean,
    val message: String,
    val shouldOpenTranscriptCard: Boolean = false,
    val shouldLaunchPopupFallback: Boolean = false
)

class VoiceCaptureController(
    private val context: Context,
    private val sherpaEngine: SherpaOnnxEngine = SherpaOnnxEngine()
) {
    private val prefs = OperatorPreferences(context)
    private val recorder = AudioRecorderHelper(context)
    private val systemRecognizer = AndroidSpeechRecognizerEngine(context)
    private val aliasRegistry = AppAliasRegistry(context)
    private val activeCapture = AtomicBoolean(false)

    val isRecording: Boolean
        get() = activeCapture.get() || recorder.isRecording || systemRecognizer.isListening

    fun isSystemRecognizerAvailable(): Boolean = systemRecognizer.isAvailable()

    fun systemDiagnostics(): SystemSpeechDiagnostics = systemRecognizer.diagnostics()

    fun inspectCurrentModel(): ModelInspection {
        val dir = prefs.getModelDir()
        return sherpaEngine.inspectModelDir(dir)
    }

    fun initializeEngine(): Boolean {
        return sherpaEngine.initialize(prefs.getModelDir())
    }

    fun resolveActiveEngineLabel(): String {
        return when (prefs.getEngineMode()) {
            SttEngineMode.SHERPA_LOCAL -> "Sherpa-ONNX · Bundled বাংলা (100% Offline)"
            SttEngineMode.SYSTEM_BN -> "Android/Google Speech fallback (${prefs.getSpeechLocale()})"
        }
    }

    fun stopRecording() {
        recorder.requestStop()
        systemRecognizer.stopListening()
    }

    fun cancelRecording() {
        recorder.requestStop()
        systemRecognizer.cancel()
        activeCapture.set(false)
        OperatorStateBus.setLiveAmplitude(0f)
        OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
    }

    suspend fun captureAndProcess(
        source: String = "VOICE",
        onAmplitude: (Float) -> Unit = {},
        onPartialResult: (String) -> Unit = {}
    ): CommandExecutionOutcome {
        OperatorStateBus.ensureInitialized(context)

        if (!recorder.hasMicPermission()) {
            val msg = "মাইক্রোফোন অনুমতি দেওয়া নেই। ড্যাশবোর্ডে Microphone Grant করুন।"
            OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
            OperatorStateBus.setStatusMessage(msg)
            OperatorStateBus.appendLog(source, "", "PERMISSION", msg, false)
            return CommandExecutionOutcome(
                rawText = "",
                intent = VoiceIntent.DictateCopy(""),
                intentLabel = "PERMISSION",
                success = false,
                message = msg,
                shouldOpenTranscriptCard = true
            )
        }

        if (!activeCapture.compareAndSet(false, true)) {
            stopRecording()
            return CommandExecutionOutcome(
                rawText = "",
                intent = VoiceIntent.DictateCopy(""),
                intentLabel = "STOPPING",
                success = false,
                message = "শোনা বন্ধ হচ্ছে…",
                shouldOpenTranscriptCard = false
            )
        }

        try {
            val mode = prefs.getEngineMode()
            val localeTag = prefs.getSpeechLocale()
            val useSherpa = mode == SttEngineMode.SHERPA_LOCAL

            // The bundled model is extracted lazily here as a second safety net (first launch
            // is normally handled by MainViewModel). Sherpa mode never falls back to Google.
            if (useSherpa) {
                val extraction = withContext(Dispatchers.IO) {
                    BundledModelExtractor.ensureExtracted(context)
                }
                prefs.setModelDir(extraction.directoryPath)
            }
            val activeModelDir = prefs.getModelDir()
            val sherpaInspection = withContext(Dispatchers.IO) {
                sherpaEngine.inspectModelDir(activeModelDir)
            }

            if (useSherpa && sherpaInspection.readiness != EngineReadiness.READY) {
                val msg = "Bundled বাংলা মডেল প্রস্তুত নয় (${sherpaInspection.summary})। ড্যাশবোর্ডে 'Re-extract / Verify Model' চাপুন।"
                OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
                OperatorStateBus.setStatusMessage(msg)
                OperatorStateBus.appendLog(source, "", "MODEL_NOT_READY", msg, false)
                return CommandExecutionOutcome(
                    rawText = "",
                    intent = VoiceIntent.DictateCopy(""),
                    intentLabel = "MODEL_NOT_READY",
                    success = false,
                    message = msg,
                    shouldOpenTranscriptCard = true
                )
            }

            OperatorStateBus.setLivePartialTranscript("")
            OperatorStateBus.setLiveAmplitude(0f)
            OperatorStateBus.setBubbleState(BubbleVisualState.LISTENING)

            val transcription = if (useSherpa) {
                OperatorStateBus.setStatusMessage("শুনছি (Sherpa-ONNX 16kHz Offline)… বাংলায় বলুন")
                val audioResult = recorder.recordUntilSilenceOrStop(
                    onAmplitude = { level ->
                        OperatorStateBus.setLiveAmplitude(level)
                        onAmplitude(level)
                    }
                )
                val pcm = audioResult.getOrElse { error ->
                    val msg = "অডিও রেকর্ডিং সমস্যা: ${error.message ?: "unknown error"}"
                    OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
                    OperatorStateBus.setStatusMessage(msg)
                    OperatorStateBus.setLiveAmplitude(0f)
                    OperatorStateBus.appendLog(source, "", "AUDIO_ERROR", msg, false)
                    return CommandExecutionOutcome(
                        rawText = "",
                        intent = VoiceIntent.DictateCopy(""),
                        intentLabel = "AUDIO_ERROR",
                        success = false,
                        message = msg,
                        shouldOpenTranscriptCard = true
                    )
                }

                OperatorStateBus.setLiveAmplitude(0f)
                OperatorStateBus.setBubbleState(BubbleVisualState.PROCESSING)
                OperatorStateBus.setStatusMessage("অফলাইন বাংলা ডিকোড করছি…")

                withContext(Dispatchers.IO) {
                    if (sherpaEngine.initialize(activeModelDir)) {
                        sherpaEngine.transcribePcm(pcm)
                    } else {
                        TranscriptionResult(
                            text = "",
                            success = false,
                            statusMessage = sherpaEngine.lastStatus,
                            durationMs = (pcm.size.toLong() * 1000L) / AudioRecorderHelper.SAMPLE_RATE
                        )
                    }
                }
            } else {
                // Only reached when the user explicitly enabled Android/Google fallback.
                OperatorStateBus.setStatusMessage("শুনছি (System fallback · $localeTag)… বাংলায় বলুন")
                val result = systemRecognizer.listenOnce(
                    localeTag = localeTag,
                    preferOffline = true,
                    strictOfflineOnly = false,
                    onReady = {
                        OperatorStateBus.setBubbleState(BubbleVisualState.LISTENING)
                        OperatorStateBus.setStatusMessage("এখন বাংলায় বলুন ($localeTag)…")
                    },
                    onPartialResult = { partial ->
                        OperatorStateBus.setLivePartialTranscript(partial)
                        OperatorStateBus.setTranscript(partial, "শুনছি: $partial")
                        onPartialResult(partial)
                    },
                    onAmplitude = { level ->
                        OperatorStateBus.setLiveAmplitude(level)
                        onAmplitude(level)
                    }
                )
                OperatorStateBus.setLiveAmplitude(0f)
                if (result.success) {
                    OperatorStateBus.setBubbleState(BubbleVisualState.PROCESSING)
                }
                result
            }

            if (!transcription.success || transcription.text.isBlank()) {
                val popupRequested = transcription.statusMessage.startsWith(
                    AndroidSpeechRecognizerEngine.POPUP_FALLBACK_PREFIX
                )
                val cleanMessage = transcription.statusMessage.removePrefix(
                    AndroidSpeechRecognizerEngine.POPUP_FALLBACK_PREFIX
                )
                OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
                OperatorStateBus.setStatusMessage(cleanMessage)
                OperatorStateBus.appendLog(
                    source = source,
                    rawText = if (transcription.durationMs > 0L) "(${transcription.durationMs}ms)" else "",
                    intentLabel = if (popupRequested) "POPUP_FALLBACK" else "STT_ERROR",
                    resultMessage = cleanMessage,
                    success = false
                )
                return CommandExecutionOutcome(
                    rawText = "",
                    intent = VoiceIntent.DictateCopy(""),
                    intentLabel = if (popupRequested) "POPUP_FALLBACK" else "STT_ERROR",
                    success = false,
                    message = cleanMessage,
                    shouldOpenTranscriptCard = !popupRequested,
                    shouldLaunchPopupFallback = popupRequested
                )
            }

            OperatorStateBus.setLivePartialTranscript(transcription.text)
            return executeTextCommand(text = transcription.text, source = source)
        } finally {
            OperatorStateBus.setLiveAmplitude(0f)
            activeCapture.set(false)
        }
    }

    fun executeTextCommand(
        text: String,
        source: String = "COMMAND"
    ): CommandExecutionOutcome {
        OperatorStateBus.ensureInitialized(context)
        val normalized = BengaliCommandParser.normalize(text)
        val intent = BengaliCommandParser.parse(normalized)
        val intentLabel = BengaliCommandParser.formatIntentLabel(intent)

        if (normalized.isEmpty()) {
            val msg = "প্রথমে কোনো বাংলা কমান্ড বলুন বা লিখুন।"
            OperatorStateBus.setStatusMessage(msg)
            return CommandExecutionOutcome(
                rawText = "",
                intent = intent,
                intentLabel = intentLabel,
                success = false,
                message = msg,
                shouldOpenTranscriptCard = true
            )
        }

        val (ok, message, showCard) = when (intent) {
            is VoiceIntent.OpenApp -> {
                val res = aliasRegistry.launchApp(intent.target)
                Triple(res.first, res.second, !res.first)
            }

            is VoiceIntent.ClickTarget -> {
                val res = AccessibilityBridge.clickByLabel(intent.label)
                Triple(res.first, res.second, !res.first)
            }

            is VoiceIntent.Scroll -> {
                val res = AccessibilityBridge.scroll(intent.direction)
                Triple(res.first, res.second, !res.first)
            }

            is VoiceIntent.GlobalAction -> {
                val res = AccessibilityBridge.performGlobal(intent.type)
                Triple(res.first, res.second, !res.first)
            }

            is VoiceIntent.DictateCopy -> {
                val shouldInject = intent.preferInject || prefs.isAutoInjectDictation()
                if (shouldInject) {
                    val res = AccessibilityBridge.injectText(intent.text)
                    if (!res.first) {
                        TextInjector.copyToClipboard(context, intent.text)
                    }
                    Triple(true, res.second, true)
                } else {
                    val copied = TextInjector.copyToClipboard(context, intent.text)
                    val msg = if (copied) {
                        "কপি হয়েছে: '${intent.text}'"
                    } else {
                        "লেখা প্রস্তুত আছে।"
                    }
                    Triple(true, msg, true)
                }
            }
        }

        OperatorStateBus.setTranscript(normalized, message)
        OperatorStateBus.setBubbleState(if (ok) BubbleVisualState.DONE else BubbleVisualState.IDLE)
        OperatorStateBus.appendLog(
            source = source,
            rawText = normalized,
            intentLabel = intentLabel,
            resultMessage = message,
            success = ok
        )

        return CommandExecutionOutcome(
            rawText = normalized,
            intent = intent,
            intentLabel = intentLabel,
            success = ok,
            message = message,
            shouldOpenTranscriptCard = showCard
        )
    }

    fun release() {
        activeCapture.set(false)
        recorder.requestStop()
        systemRecognizer.release()
        sherpaEngine.release()
    }
}
