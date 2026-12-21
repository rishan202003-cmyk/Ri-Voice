package com.example.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

enum class BubbleVisualState {
    IDLE,
    LISTENING,
    PROCESSING,
    DONE
}

object OperatorStateBus {

    private val idCounter = AtomicLong(System.currentTimeMillis())

    private val _bubbleState = MutableStateFlow(BubbleVisualState.IDLE)
    val bubbleState: StateFlow<BubbleVisualState> = _bubbleState.asStateFlow()

    private val _isOverlayRunning = MutableStateFlow(false)
    val isOverlayRunning: StateFlow<Boolean> = _isOverlayRunning.asStateFlow()

    private val _isAccessibilityConnected = MutableStateFlow(false)
    val isAccessibilityConnected: StateFlow<Boolean> = _isAccessibilityConnected.asStateFlow()

    private val _lastTranscript = MutableStateFlow("")
    val lastTranscript: StateFlow<String> = _lastTranscript.asStateFlow()

    private val _lastStatusMessage = MutableStateFlow("তৈরি · বাবলে ট্যাপ করুন বা 'বাংলায় বলুন' চাপুন")
    val lastStatusMessage: StateFlow<String> = _lastStatusMessage.asStateFlow()

    private val _livePartialTranscript = MutableStateFlow("")
    val livePartialTranscript: StateFlow<String> = _livePartialTranscript.asStateFlow()

    private val _liveAmplitude = MutableStateFlow(0f)
    val liveAmplitude: StateFlow<Float> = _liveAmplitude.asStateFlow()

    private val _logs = MutableStateFlow<List<OperatorLogEntry>>(emptyList())
    val logs: StateFlow<List<OperatorLogEntry>> = _logs.asStateFlow()

    @Volatile
    private var prefs: OperatorPreferences? = null

    fun ensureInitialized(context: Context) {
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    val p = OperatorPreferences(context)
                    prefs = p
                    val loaded = p.loadLogs()
                    if (loaded.isNotEmpty()) {
                        _logs.value = loaded
                    }
                }
            }
        }
    }

    fun setBubbleState(state: BubbleVisualState) {
        _bubbleState.value = state
    }

    fun setOverlayRunning(running: Boolean) {
        _isOverlayRunning.value = running
    }

    fun setAccessibilityConnected(connected: Boolean) {
        _isAccessibilityConnected.value = connected
    }

    fun setTranscript(text: String, statusMessage: String) {
        _lastTranscript.value = text
        _lastStatusMessage.value = statusMessage
    }

    fun setStatusMessage(statusMessage: String) {
        _lastStatusMessage.value = statusMessage
    }

    fun setLivePartialTranscript(text: String) {
        _livePartialTranscript.value = text
    }

    fun setLiveAmplitude(level: Float) {
        _liveAmplitude.value = level.coerceIn(0f, 1f)
    }

    fun appendLog(
        source: String,
        rawText: String,
        intentLabel: String,
        resultMessage: String,
        success: Boolean
    ) {
        val entry = OperatorLogEntry(
            id = idCounter.incrementAndGet(),
            timestampMs = System.currentTimeMillis(),
            source = source,
            rawText = rawText,
            intentLabel = intentLabel,
            resultMessage = resultMessage,
            success = success
        )
        _logs.update { current ->
            val updated = (listOf(entry) + current).take(OperatorPreferences.MAX_LOGS)
            prefs?.saveLogs(updated)
            updated
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
        prefs?.saveLogs(emptyList())
    }
}
