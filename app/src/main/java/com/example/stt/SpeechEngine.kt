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
    val summary: String
)

interface SpeechEngine {
    val engineName: String
    val lastStatus: String
    fun initialize(modelDir: String): Boolean
    fun transcribePcm(pcm: ShortArray): TranscriptionResult
    fun release()
}
