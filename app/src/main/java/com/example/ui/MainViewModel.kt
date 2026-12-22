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
import com.example.stt.BundledModelExtractor
import com.example.stt.BundledModelStatus
import com.example.stt.EngineReadiness
import com.example.stt.ModelDiagnostics
import com.example.stt.SherpaOnnxEngine
import com.example.stt.VoiceCaptureController
import com.example.util.PermissionHelper
import com.example.util.PermissionSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class DashboardUiState(
    val permissions: PermissionSnapshot = PermissionSnapshot(
        overlayGranted = false,
        micGranted = false,
        notificationGranted = false,
        accessibilityEnabled = false,
        batteryUnrestricted = false
    ),
    val engineMode: SttEngineMode = SttEngineMode.SHERPA_LOCAL,
    val speechLocale: String = "bn-BD",
    val activeEngineLabel: String = "Sherpa-ONNX · Bundled বাংলা (100% Offline)",
    val systemRecognizerAvailable: Boolean = true,
    val onDeviceSpeechAvailable: Boolean = false,
    val isListeningInApp: Boolean = false,
    val modelDiagnostics: ModelDiagnostics? = null,
    val isPreparingModel: Boolean = false,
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
            modelDiagnostics = buildModelDiagnostics(BundledModelExtractor.peek(appContext)),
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
        // First launch: copy the bundled Bengali model from APK assets into filesDir once.
        prepareBundledModel(force = false, verifyChecksums = false, announce = false)
    }

    fun refreshStatus() {
        val diag = controller.systemDiagnostics()
        val modelDiag = if (_uiState.value.isPreparingModel) {
            _uiState.value.modelDiagnostics
        } else {
            buildModelDiagnostics(BundledModelExtractor.peek(appContext))
        }
        _uiState.update {
            it.copy(
                permissions = PermissionHelper.snapshot(appContext),
                engineMode = prefs.getEngineMode(),
                speechLocale = prefs.getSpeechLocale(),
                activeEngineLabel = controller.resolveActiveEngineLabel(),
                systemRecognizerAvailable = diag.speechServiceAvailable,
                onDeviceSpeechAvailable = diag.onDeviceAvailable,
                modelDiagnostics = modelDiag,
                autoInjectDictation = prefs.isAutoInjectDictation()
            )
        }
        aliasRegistry.refresh()
    }

    private fun buildModelDiagnostics(status: BundledModelStatus): ModelDiagnostics {
        val inspection = engine.inspectModelDir(status.directoryPath)
        val ready = status.ready && inspection.readiness == EngineReadiness.READY
        val mergedMissing = buildList {
            addAll(status.missingFiles)
            inspection.missingFiles.forEach { if (it !in this) add(it) }
        }
        val summary = when {
            !status.bundledAvailable && !status.extracted -> status.statusMessage
            !status.extracted -> status.statusMessage
            !ready -> inspection.summary
            else -> status.statusMessage
        }
        val backend = when {
            !inspection.nativeLibraryAvailable -> "sherpa-onnx AAR missing"
            inspection.architecture.startsWith("Streaming") -> "OnlineRecognizer · streaming transducer"
            inspection.architecture.startsWith("Transducer") -> "OfflineRecognizer · transducer"
            else -> "OfflineRecognizer · single model"
        }
        return ModelDiagnostics(
            bundled = status.bundledAvailable,
            extracted = status.extracted,
            ready = ready,
            extractedNow = status.extractedNow,
            checksumVerified = status.checksumVerified,
            modelId = BundledModelExtractor.MODEL_ID,
            directoryPath = status.directoryPath,
            tokensPath = inspection.tokensPath,
            encoderPath = inspection.encoderPath,
            decoderPath = inspection.decoderPath,
            joinerPath = inspection.joinerPath,
            singleModelPath = inspection.singleModelPath,
            architecture = inspection.architecture,
            backend = backend,
            nativeLibraryAvailable = inspection.nativeLibraryAvailable,
            foundFiles = status.files.ifEmpty { inspection.foundFiles },
            missingFiles = if (ready) emptyList() else mergedMissing,
            summary = summary
        )
    }

    /**
     * Extracts (or re-extracts) the bundled model on [Dispatchers.IO] and refreshes the
     * Bundled / Extracted / Ready indicators and file diagnostics when finished.
     */
    fun prepareBundledModel(
        force: Boolean = false,
        verifyChecksums: Boolean = false,
        announce: Boolean = false
    ) {
        if (_uiState.value.isPreparingModel) return
        _uiState.update { it.copy(isPreparingModel = true) }
        viewModelScope.launch {
            val diagnostics = withContext(Dispatchers.IO) {
                val status = BundledModelExtractor.ensureExtracted(
                    context = appContext,
                    force = force,
                    verifyChecksums = verifyChecksums || force
                )
                buildModelDiagnostics(status)
            }
            _uiState.update {
                it.copy(
                    isPreparingModel = false,
                    modelDiagnostics = diagnostics,
                    userMessage = if (announce) diagnostics.summary else it.userMessage
                )
            }
        }
    }

    /** Dashboard button: overwrite internal files from APK assets and verify SHA-256. */
    fun reextractAndVerifyModel() {
        prepareBundledModel(force = true, verifyChecksums = true, announce = true)
    }

    fun onEngineModeSelected(mode: SttEngineMode) {
        prefs.setEngineMode(mode)
        val label = controller.resolveActiveEngineLabel()
        _uiState.update {
            it.copy(
                engineMode = mode,
                activeEngineLabel = label,
                userMessage = when (mode) {
                    SttEngineMode.SHERPA_LOCAL -> "Offline engine: $label"
                    SttEngineMode.SYSTEM_BN -> "Optional fallback enabled: $label"
                }
            )
        }
    }

    fun onSpeechLocaleSelected(localeTag: String) {
        prefs.setSpeechLocale(localeTag)
        _uiState.update {
            it.copy(
                speechLocale = localeTag,
                activeEngineLabel = controller.resolveActiveEngineLabel(),
                userMessage = "Fallback language: $localeTag"
            )
        }
    }

    fun startOrStopInAppListening(onPopupFallback: () -> Unit = {}) {
        if (_uiState.value.isListeningInApp || controller.isRecording) {
            controller.stopRecording()
            return
        }
        _uiState.update {
            it.copy(
                isListeningInApp = true,
                simulatorResult = if (prefs.getEngineMode() == SttEngineMode.SHERPA_LOCAL) {
                    "শুনছি… বাংলায় বলুন (Sherpa-ONNX Offline)"
                } else {
                    "শুনছি… বাংলায় বলুন (System fallback)"
                },
                simulatorSuccess = null
            )
        }
        viewModelScope.launch {
            try {
                val outcome = controller.captureAndProcess(
                    source = "APP_MIC",
                    onPartialResult = { partial ->
                        _uiState.update {
                            it.copy(
                                simulatorInput = partial,
                                simulatorPreviewIntent = BengaliCommandParser.formatIntentLabel(
                                    BengaliCommandParser.parse(partial)
                                )
                            )
                        }
                    }
                )
                if (outcome.shouldLaunchPopupFallback) {
                    _uiState.update {
                        it.copy(
                            isListeningInApp = false,
                            simulatorResult = outcome.message,
                            simulatorSuccess = null
                        )
                    }
                    onPopupFallback()
                    return@launch
                }
                _uiState.update { current ->
                    current.copy(
                        isListeningInApp = false,
                        simulatorInput = outcome.rawText.ifBlank { current.simulatorInput },
                        simulatorPreviewIntent = if (outcome.rawText.isNotBlank()) {
                            outcome.intentLabel
                        } else {
                            current.simulatorPreviewIntent
                        },
                        simulatorResult = outcome.message,
                        simulatorSuccess = outcome.success
                    )
                }
            } finally {
                _uiState.update { it.copy(isListeningInApp = false) }
            }
        }
    }

    fun onSystemVoiceIntentResult(spokenText: String) {
        if (spokenText.isBlank()) return
        onSimulatorInputChanged(spokenText)
        val outcome = controller.executeTextCommand(spokenText, source = "SYSTEM_FALLBACK")
        _uiState.update {
            it.copy(
                simulatorResult = outcome.message,
                simulatorSuccess = outcome.success,
                simulatorPreviewIntent = outcome.intentLabel
            )
        }
    }

    fun onSimulatorInputChanged(value: String) {
        val parsed = BengaliCommandParser.parse(value)
        _uiState.update {
            it.copy(
                simulatorInput = value,
                simulatorPreviewIntent = BengaliCommandParser.formatIntentLabel(parsed)
            )
        }
    }

    fun runSimulatedCommand(textOverride: String? = null) {
        val input = textOverride ?: _uiState.value.simulatorInput
        if (textOverride != null) {
            onSimulatorInputChanged(textOverride)
        }
        val outcome = controller.executeTextCommand(input, source = "SIMULATOR")
        _uiState.update {
            it.copy(
                simulatorResult = outcome.message,
                simulatorSuccess = outcome.success,
                simulatorPreviewIntent = outcome.intentLabel
            )
        }
    }

    fun copySimulatorText() {
        val text = _uiState.value.simulatorInput.trim()
        val ok = TextInjector.copyToClipboard(appContext, text)
        _uiState.update {
            it.copy(userMessage = if (ok) "কপি হয়েছে" else "Enter Bengali text to copy.")
        }
    }

    fun toggleAutoInjectDictation(enabled: Boolean) {
        prefs.setAutoInjectDictation(enabled)
        _uiState.update { it.copy(autoInjectDictation = enabled) }
    }

    fun onAliasQueryChanged(query: String) {
        _uiState.update { it.copy(aliasQuery = query) }
    }

    fun onNewAliasNameChanged(name: String) {
        _uiState.update { it.copy(newAliasName = name) }
    }

    fun onNewAliasPackageChanged(pkg: String) {
        _uiState.update { it.copy(newAliasPackage = pkg) }
    }

    fun selectInstalledApp(app: InstalledAppInfo) {
        _uiState.update {
            it.copy(
                newAliasPackage = app.packageName,
                newAliasName = it.newAliasName.ifBlank { app.label }
            )
        }
    }

    fun saveAlias() {
        val alias = _uiState.value.newAliasName.trim()
        val pkg = _uiState.value.newAliasPackage.trim()
        if (alias.isEmpty() || pkg.isEmpty()) {
            _uiState.update { it.copy(userMessage = "Enter both an alias name and a package name.") }
            return
        }
        aliasRegistry.saveCustomAlias(alias, pkg)
        _uiState.update {
            it.copy(
                newAliasName = "",
                newAliasPackage = "",
                userMessage = "Saved alias '$alias' → $pkg"
            )
        }
    }

    fun removeAlias(alias: String) {
        aliasRegistry.removeCustomAlias(alias)
        _uiState.update { it.copy(userMessage = "Removed alias '$alias'.") }
    }

    fun clearLogs() {
        OperatorStateBus.clearLogs()
        _uiState.update { it.copy(userMessage = "Action logs cleared.") }
    }

    fun clearUserMessage() {
        _uiState.update { it.copy(userMessage = null) }
    }

    override fun onCleared() {
        controller.release()
        super.onCleared()
    }
}
