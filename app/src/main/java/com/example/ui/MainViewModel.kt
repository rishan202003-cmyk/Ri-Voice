package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.BubbleVisualState
import com.example.data.OperatorLogEntry
import com.example.data.OperatorPreferences
import com.example.data.OperatorStateBus
import com.example.data.SttEngineMode
import com.example.input.TextInjector
import com.example.parser.BengaliCommandParser
import com.example.registry.AliasEntry
import com.example.registry.AppAliasRegistry
import com.example.registry.InstalledAppInfo
import com.example.stt.ModelInspection
import com.example.stt.SherpaOnnxEngine
import com.example.stt.VoiceCaptureController
import com.example.util.PermissionHelper
import com.example.util.PermissionSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class DashboardUiState(
    val permissions: PermissionSnapshot = PermissionSnapshot(
        overlayGranted = false,
        micGranted = false,
        notificationGranted = false,
        accessibilityEnabled = false,
        batteryUnrestricted = false
    ),
    val engineMode: SttEngineMode = SttEngineMode.AUTO,
    val speechLocale: String = "bn-BD",
    val activeEngineLabel: String = "Auto · Built-in বাংলা (bn-BD)",
    val systemRecognizerAvailable: Boolean = true,
    val onDeviceSpeechAvailable: Boolean = false,
    val isListeningInApp: Boolean = false,
    val modelPathInput: String = "",
    val defaultModelDir: String = "",
    val publicFallbackDir: String = "",
    val modelInspection: ModelInspection? = null,
    val autoInjectDictation: Boolean = false,
    val simulatorInput: String = "ইউটিউব খোলো",
    val simulatorPreviewIntent: String = "OPEN_APP(ইউটিউব)",
    val simulatorResult: String = "",
    val simulatorSuccess: Boolean? = null,
    val aliasQuery: String = "",
    val newAliasName: String = "",
    val newAliasPackage: String = "",
    val userMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val prefs = OperatorPreferences(appContext)
    private val engine = SherpaOnnxEngine()
    private val controller = VoiceCaptureController(appContext, engine)
    private val aliasRegistry = AppAliasRegistry(appContext)

    val bubbleState: StateFlow<BubbleVisualState> = OperatorStateBus.bubbleState
    val isOverlayRunning: StateFlow<Boolean> = OperatorStateBus.isOverlayRunning
    val isAccessibilityConnected: StateFlow<Boolean> = OperatorStateBus.isAccessibilityConnected
    val lastTranscript: StateFlow<String> = OperatorStateBus.lastTranscript
    val lastStatusMessage: StateFlow<String> = OperatorStateBus.lastStatusMessage
    val livePartialTranscript: StateFlow<String> = OperatorStateBus.livePartialTranscript
    val liveAmplitude: StateFlow<Float> = OperatorStateBus.liveAmplitude
    val logs: StateFlow<List<OperatorLogEntry>> = OperatorStateBus.logs
    val aliases: StateFlow<List<AliasEntry>> = aliasRegistry.aliases
    val installedApps: StateFlow<List<InstalledAppInfo>> = aliasRegistry.installedApps

    private val _uiState = MutableStateFlow(
        DashboardUiState(
            permissions = PermissionHelper.snapshot(appContext),
            engineMode = prefs.getEngineMode(),
            speechLocale = prefs.getSpeechLocale(),
            activeEngineLabel = controller.resolveActiveEngineLabel(),
            systemRecognizerAvailable = controller.isSystemRecognizerAvailable(),
            onDeviceSpeechAvailable = controller.systemDiagnostics().onDeviceAvailable,
            modelPathInput = prefs.getModelDir(),
            defaultModelDir = prefs.getDefaultModelDir(),
            publicFallbackDir = prefs.getPublicFallbackModelDir(),
            modelInspection = engine.inspectModelDir(prefs.getModelDir()),
            autoInjectDictation = prefs.isAutoInjectDictation(),
            simulatorPreviewIntent = BengaliCommandParser.formatIntentLabel(
                BengaliCommandParser.parse("ইউটিউব খোলো")
            )
        )
    )
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    init {
        OperatorStateBus.ensureInitialized(appContext)
        refreshStatus()
    }

    fun refreshStatus() {
        val modelDir = prefs.getModelDir()
        val diag = controller.systemDiagnostics()
        _uiState.value = _uiState.value.copy(
            permissions = PermissionHelper.snapshot(appContext),
            engineMode = prefs.getEngineMode(),
            speechLocale = prefs.getSpeechLocale(),
            activeEngineLabel = controller.resolveActiveEngineLabel(),
            systemRecognizerAvailable = diag.speechServiceAvailable,
            onDeviceSpeechAvailable = diag.onDeviceAvailable,
            modelPathInput = modelDir,
            modelInspection = engine.inspectModelDir(modelDir),
            autoInjectDictation = prefs.isAutoInjectDictation()
        )
        aliasRegistry.refresh()
    }

    fun onEngineModeSelected(mode: SttEngineMode) {
        prefs.setEngineMode(mode)
        _uiState.value = _uiState.value.copy(
            engineMode = mode,
            activeEngineLabel = controller.resolveActiveEngineLabel(),
            userMessage = "Engine: ${controller.resolveActiveEngineLabel()}"
        )
    }

    fun onSpeechLocaleSelected(localeTag: String) {
        prefs.setSpeechLocale(localeTag)
        _uiState.value = _uiState.value.copy(
            speechLocale = localeTag,
            activeEngineLabel = controller.resolveActiveEngineLabel(),
            userMessage = "Language set to $localeTag"
        )
    }

    fun startOrStopInAppListening(onPopupFallback: () -> Unit = {}) {
        if (_uiState.value.isListeningInApp || controller.isRecording) {
            controller.stopRecording()
            return
        }
        _uiState.value = _uiState.value.copy(
            isListeningInApp = true,
            simulatorResult = "শুনছি… বাংলায় বলুন",
            simulatorSuccess = null
        )
        viewModelScope.launch {
            try {
                val outcome = controller.captureAndProcess(
                    source = "APP_MIC",
                    onPartialResult = { partial ->
                        _uiState.value = _uiState.value.copy(
                            simulatorInput = partial,
                            simulatorPreviewIntent = BengaliCommandParser.formatIntentLabel(
                                BengaliCommandParser.parse(partial)
                            )
                        )
                    }
                )
                if (outcome.shouldLaunchPopupFallback) {
                    _uiState.value = _uiState.value.copy(
                        isListeningInApp = false,
                        simulatorResult = outcome.message,
                        simulatorSuccess = null
                    )
                    onPopupFallback()
                    return@launch
                }
                _uiState.value = _uiState.value.copy(
                    isListeningInApp = false,
                    simulatorInput = outcome.rawText.ifBlank { _uiState.value.simulatorInput },
                    simulatorPreviewIntent = if (outcome.rawText.isNotBlank()) outcome.intentLabel else _uiState.value.simulatorPreviewIntent,
                    simulatorResult = outcome.message,
                    simulatorSuccess = outcome.success
                )
            } finally {
                _uiState.value = _uiState.value.copy(isListeningInApp = false)
            }
        }
    }

    fun onSystemVoiceIntentResult(spokenText: String) {
        if (spokenText.isBlank()) return
        onSimulatorInputChanged(spokenText)
        val outcome = controller.executeTextCommand(spokenText, source = "APP_VOICE_INTENT")
        _uiState.value = _uiState.value.copy(
            simulatorResult = outcome.message,
            simulatorSuccess = outcome.success,
            simulatorPreviewIntent = outcome.intentLabel
        )
    }

    fun onSimulatorInputChanged(value: String) {
        val parsed = BengaliCommandParser.parse(value)
        _uiState.value = _uiState.value.copy(
            simulatorInput = value,
            simulatorPreviewIntent = BengaliCommandParser.formatIntentLabel(parsed)
        )
    }

    fun runSimulatedCommand(textOverride: String? = null) {
        val input = textOverride ?: _uiState.value.simulatorInput
        if (textOverride != null) {
            onSimulatorInputChanged(textOverride)
        }
        val outcome = controller.executeTextCommand(input, source = "SIMULATOR")
        _uiState.value = _uiState.value.copy(
            simulatorResult = outcome.message,
            simulatorSuccess = outcome.success,
            simulatorPreviewIntent = outcome.intentLabel
        )
    }

    fun copySimulatorText() {
        val text = _uiState.value.simulatorInput.trim()
        val ok = TextInjector.copyToClipboard(appContext, text)
        _uiState.value = _uiState.value.copy(
            userMessage = if (ok) "কপি হয়েছে" else "Enter Bengali text to copy."
        )
    }

    fun onModelPathInputChanged(path: String) {
        _uiState.value = _uiState.value.copy(modelPathInput = path)
    }

    fun saveAndInspectModelDir(pathOverride: String? = null) {
        val targetPath = (pathOverride ?: _uiState.value.modelPathInput).trim()
            .ifEmpty { prefs.getDefaultModelDir() }
        prefs.setModelDir(targetPath)
        val inspection = engine.inspectModelDir(targetPath)
        _uiState.value = _uiState.value.copy(
            modelPathInput = targetPath,
            modelInspection = inspection,
            userMessage = inspection.summary
        )
    }

    fun toggleAutoInjectDictation(enabled: Boolean) {
        prefs.setAutoInjectDictation(enabled)
        _uiState.value = _uiState.value.copy(autoInjectDictation = enabled)
    }

    fun onAliasQueryChanged(query: String) {
        _uiState.value = _uiState.value.copy(aliasQuery = query)
    }

    fun onNewAliasNameChanged(name: String) {
        _uiState.value = _uiState.value.copy(newAliasName = name)
    }

    fun onNewAliasPackageChanged(pkg: String) {
        _uiState.value = _uiState.value.copy(newAliasPackage = pkg)
    }

    fun selectInstalledApp(app: InstalledAppInfo) {
        _uiState.value = _uiState.value.copy(
            newAliasPackage = app.packageName,
            newAliasName = _uiState.value.newAliasName.ifBlank { app.label }
        )
    }

    fun saveAlias() {
        val alias = _uiState.value.newAliasName.trim()
        val pkg = _uiState.value.newAliasPackage.trim()
        if (alias.isEmpty() || pkg.isEmpty()) {
            _uiState.value = _uiState.value.copy(
                userMessage = "Enter both an alias name and a package name."
            )
            return
        }
        aliasRegistry.saveCustomAlias(alias, pkg)
        _uiState.value = _uiState.value.copy(
            newAliasName = "",
            newAliasPackage = "",
            userMessage = "Saved alias '$alias' → $pkg"
        )
    }

    fun removeAlias(alias: String) {
        aliasRegistry.removeCustomAlias(alias)
        _uiState.value = _uiState.value.copy(userMessage = "Removed alias '$alias'.")
    }

    fun clearLogs() {
        OperatorStateBus.clearLogs()
        _uiState.value = _uiState.value.copy(userMessage = "Action logs cleared.")
    }

    fun clearUserMessage() {
        _uiState.value = _uiState.value.copy(userMessage = null)
    }

    override fun onCleared() {
        controller.release()
        super.onCleared()
    }
}
