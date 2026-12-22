package com.example.stt

data class TranscriptionResult(
    val text: String,
    val success: Boolean,
    val statusMessage: String,
    val durationMs: Long = 0L
)

enum class EngineReadiness {
    MISSING_DIRECTORY,
    MISSING_MODEL_FILES,
    AWAITING_SHERPA_AAR,
    READY,
    INIT_ERROR
}

data class ModelInspection(
    val directoryPath: String,
    val readiness: EngineReadiness,
    val foundFiles: List<String>,
    val missingFiles: List<String>,
    val summary: String,
    val tokensPath: String? = null,
    val encoderPath: String? = null,
    val decoderPath: String? = null,
    val joinerPath: String? = null,
    val singleModelPath: String? = null,
    val architecture: String = "Unknown",
    val expectedBackend: String = "Sherpa-ONNX",
    val nativeLibraryAvailable: Boolean = false
)

/**
 * Full runtime picture shown in the dashboard: what is inside the APK, what has been
 * extracted to internal storage, and the exact files handed to the native engine.
 */
data class ModelDiagnostics(
    val bundled: Boolean,
    val extracted: Boolean,
    val ready: Boolean,
    val extractedNow: Boolean,
    val checksumVerified: Boolean,
    val modelId: String,
    val directoryPath: String,
    val tokensPath: String?,
    val encoderPath: String?,
    val decoderPath: String?,
    val joinerPath: String?,
    val singleModelPath: String?,
    val architecture: String,
    val backend: String,
    val nativeLibraryAvailable: Boolean,
    val foundFiles: List<String>,
    val missingFiles: List<String>,
    val summary: String
)

interface SpeechEngine {
    val engineName: String
    val lastStatus: String
    fun initialize(modelDir: String): Boolean
    fun transcribePcm(pcm: ShortArray): TranscriptionResult
    fun release()
}
