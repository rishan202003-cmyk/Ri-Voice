package com.example.stt

import android.content.res.AssetManager
import java.io.File

/**
 * 100% offline Bengali STT adapter for the native `sherpa-onnx` Android AAR.
 *
 * The APK bundles the official `sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09`
 * model under `assets/models/bn-sherpa/` (extracted to internal `filesDir` by
 * [BundledModelExtractor]). That model is a streaming Zipformer transducer, so it is
 * decoded with `OnlineRecognizer` in ~100 ms chunks. Offline transducer (`encoder`,
 * `decoder`, `joiner`) and single-file CTC/Paraformer/SenseVoice models are still
 * accepted as a fallback for compatible user builds.
 *
 * Reflection keeps this class independent of the exact AAR revision, while
 * [inspectModelDir] reports honest diagnostics for the dashboard before anything is loaded.
 */
class SherpaOnnxEngine : SpeechEngine {

    override val engineName: String = "Sherpa-ONNX (100% Offline, Bengali)"

    @Volatile
    override var lastStatus: String = "Uninitialized"
        private set

    @Volatile
    private var initializedModelDir: String? = null

    @Volatile
    private var isReady: Boolean = false

    @Volatile
    private var recognizerInstance: Any? = null

    @Volatile
    private var useOnlineRecognizer: Boolean = false

    @Volatile
    private var detectedModelFiles: DetectedModelFiles? = null

    data class DetectedModelFiles(
        val tokens: File,
        val encoder: File? = null,
        val decoder: File? = null,
        val joiner: File? = null,
        val singleModel: File? = null
    ) {
        val isTransducer: Boolean get() = encoder != null && decoder != null && joiner != null
    }

    fun inspectModelDir(modelDir: String): ModelInspection {
        val dir = File(modelDir)
        if (!dir.exists() || !dir.isDirectory) {
            return ModelInspection(
                directoryPath = modelDir,
                readiness = EngineReadiness.MISSING_DIRECTORY,
                foundFiles = emptyList(),
                missingFiles = listOf("tokens.txt", "encoder*.onnx / model*.onnx"),
                summary = "মডেল ফোল্ডার পাওয়া যায়নি: $modelDir",
                nativeLibraryAvailable = isSherpaClassAvailable()
            )
        }

        val allFiles = dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        val files = allFiles.map { it.name }
        // A zero-byte file is a placeholder, not a usable model.
        val usableFiles = allFiles.filter { it.length() > 0L }

        val tokens = usableFiles.firstOrNull { it.name.equals("tokens.txt", ignoreCase = true) }
        val encoder = usableFiles.firstOrNull {
            it.name.contains("encoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }
        val decoder = usableFiles.firstOrNull {
            it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }
        val joiner = usableFiles.firstOrNull {
            it.name.contains("joiner", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }
        val singleModel = usableFiles.firstOrNull {
            it.name.contains("model", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }

        val hasTransducer = encoder != null && decoder != null && joiner != null
        val hasValidGraph = hasTransducer || singleModel != null

        if (tokens == null || !hasValidGraph) {
            val missing = buildList {
                if (tokens == null) add("tokens.txt")
                if (!hasValidGraph) {
                    if (singleModel == null) {
                        if (encoder == null) add("encoder*.onnx")
                        if (decoder == null) add("decoder*.onnx")
                        if (joiner == null) add("joiner*.onnx")
                        add("(অথবা একক model*.onnx)")
                    }
                }
            }
            return ModelInspection(
                directoryPath = modelDir,
                readiness = EngineReadiness.MISSING_MODEL_FILES,
                foundFiles = files,
                missingFiles = missing,
                summary = "মডেল ফাইল কম বা খালি: ${missing.joinToString(", ")}",
                tokensPath = tokens?.absolutePath,
                encoderPath = encoder?.absolutePath,
                decoderPath = decoder?.absolutePath,
                joinerPath = joiner?.absolutePath,
                singleModelPath = singleModel?.absolutePath,
                architecture = describeArchitecture(dir, encoder, decoder, joiner, singleModel),
                nativeLibraryAvailable = isSherpaClassAvailable()
            )
        }

        val architecture = describeArchitecture(dir, encoder, decoder, joiner, singleModel)
        val hasSherpaLibrary = isSherpaClassAvailable()
        val paths = Triple(tokens.absolutePath, encoder?.absolutePath, singleModel?.absolutePath)
        return if (hasSherpaLibrary) {
            ModelInspection(
                directoryPath = modelDir,
                readiness = EngineReadiness.READY,
                foundFiles = files,
                missingFiles = emptyList(),
                summary = "বাংলা মডেল প্রস্তুত · $architecture · ${files.size}টি ফাইল",
                tokensPath = tokens.absolutePath,
                encoderPath = encoder?.absolutePath,
                decoderPath = decoder?.absolutePath,
                joinerPath = joiner?.absolutePath,
                singleModelPath = singleModel?.absolutePath,
                architecture = architecture,
                expectedBackend = if (architecture.startsWith("Streaming")) {
                    "Sherpa-ONNX OnlineRecognizer (streaming)"
                } else {
                    "Sherpa-ONNX OfflineRecognizer"
                },
                nativeLibraryAvailable = true
            )
        } else {
            ModelInspection(
                directoryPath = modelDir,
                readiness = EngineReadiness.AWAITING_SHERPA_AAR,
                foundFiles = files,
                missingFiles = listOf("sherpa-onnx AAR (app/libs/)"),
                summary = "মডেল ফাইল পাওয়া গেছে (${paths.first}), কিন্তু APK-তে native sherpa-onnx AAR নেই।",
                tokensPath = tokens.absolutePath,
                encoderPath = encoder?.absolutePath,
                decoderPath = decoder?.absolutePath,
                joinerPath = joiner?.absolutePath,
                singleModelPath = singleModel?.absolutePath,
                architecture = architecture,
                nativeLibraryAvailable = false
            )
        }
    }

    @Synchronized
    override fun initialize(modelDir: String): Boolean {
        val inspection = inspectModelDir(modelDir)
        if (inspection.readiness != EngineReadiness.READY) {
            releaseRecognizerOnly()
            initializedModelDir = modelDir
            isReady = false
            lastStatus = inspection.summary
            return false
        }

        val detected = locateModelFiles(File(modelDir))
        if (detected == null) {
            releaseRecognizerOnly()
            initializedModelDir = modelDir
            isReady = false
            lastStatus = "মডেল ফাইল শনাক্ত করা যায়নি: $modelDir"
            return false
        }

        val preferOnline = inspection.architecture.startsWith("Streaming") && detected.isTransducer
        val current = recognizerInstance
        if (current != null &&
            initializedModelDir == modelDir &&
            detectedModelFiles == detected &&
            useOnlineRecognizer == preferOnline
        ) {
            isReady = true
            return true
        }

        releaseRecognizerOnly()
        initializedModelDir = modelDir
        detectedModelFiles = detected
        isReady = false

        var firstError: Throwable? = null
        val created: Any? = if (preferOnline) {
            val online = runCatching { createOnlineRecognizerViaReflection(detected) }
                .onFailure { firstError = it }
                .getOrNull()
            if (online != null) {
                useOnlineRecognizer = true
                online
            } else {
                val offline = runCatching { createOfflineRecognizerViaReflection(detected) }
                    .onFailure { if (firstError == null) firstError = it }
                    .getOrNull()
                useOnlineRecognizer = false
                offline
            }
        } else {
            val offline = runCatching { createOfflineRecognizerViaReflection(detected) }
                .onFailure { firstError = it }
                .getOrNull()
            if (offline != null) {
                useOnlineRecognizer = false
                offline
            } else if (detected.isTransducer) {
                val online = runCatching { createOnlineRecognizerViaReflection(detected) }
                    .onFailure { if (firstError == null) firstError = it }
                    .getOrNull()
                useOnlineRecognizer = true
                online
            } else {
                null
            }
        }

        return if (created != null) {
            recognizerInstance = created
            isReady = true
            lastStatus = if (useOnlineRecognizer) {
                "Sherpa-ONNX Streaming অফলাইন বাংলা ইঞ্জিন প্রস্তুত।"
            } else {
                "Sherpa-ONNX অফলাইন বাংলা ইঞ্জিন প্রস্তুত।"
            }
            true
        } else {
            useOnlineRecognizer = false
            isReady = false
            lastStatus = "Sherpa-ONNX চালু করা যায়নি: ${firstError?.message ?: "native recognizer তৈরি হয়নি"}"
            false
        }
    }

    @Synchronized
    override fun transcribePcm(pcm: ShortArray): TranscriptionResult {
        val durationMs = ((pcm.size.toLong() * 1000L) / AudioRecorderHelper.SAMPLE_RATE).coerceAtLeast(0L)
        if (pcm.isEmpty()) {
            return TranscriptionResult(
                text = "",
                success = false,
                statusMessage = "কোনো অডিও রেকর্ড হয়নি। মাইকের কাছে স্পষ্ট করে বলুন।",
                durationMs = 0L
            )
        }

        val dirPath = initializedModelDir
        if (dirPath.isNullOrBlank()) {
            return TranscriptionResult(
                text = "",
                success = false,
                statusMessage = "অফলাইন মডেল এখনো লোড করা হয়নি।",
                durationMs = durationMs
            )
        }

        val inspection = inspectModelDir(dirPath)
        if (inspection.readiness != EngineReadiness.READY) {
            lastStatus = inspection.summary
            return TranscriptionResult(
                text = "",
                success = false,
                statusMessage = inspection.summary,
                durationMs = durationMs
            )
        }

        if (recognizerInstance == null && !initialize(dirPath)) {
            return TranscriptionResult(
                text = "",
                success = false,
                statusMessage = lastStatus,
                durationMs = durationMs
            )
        }

        val recognizer = recognizerInstance ?: return TranscriptionResult(
            text = "",
            success = false,
            statusMessage = lastStatus,
            durationMs = durationMs
        )
        return decodeWithReflection(recognizer, pcm, durationMs)
    }

    @Synchronized
    override fun release() {
        releaseRecognizerOnly()
        initializedModelDir = null
        detectedModelFiles = null
        isReady = false
        lastStatus = "Released"
    }

    private fun releaseRecognizerOnly() {
        val instance = recognizerInstance
        recognizerInstance = null
        useOnlineRecognizer = false
        isReady = false
        if (instance != null) {
            runCatching { instance.javaClass.getMethod("release").invoke(instance) }
        }
    }

    private fun describeArchitecture(
        dir: File,
        encoder: File?,
        decoder: File?,
        joiner: File?,
        singleModel: File?
    ): String {
        val metadata = runCatching { File(dir, "model.json").takeIf { it.isFile }?.readText().orEmpty() }
            .getOrDefault("")
        val metadataStreaming = metadata.contains("\"architecture\"", ignoreCase = true) &&
            metadata.contains("streaming", ignoreCase = true)
        val encoderName = encoder?.name.orEmpty()

        return when {
            encoder != null && decoder != null && joiner != null &&
                (metadataStreaming || encoderName.contains("streaming", ignoreCase = true)) ->
                "Streaming Zipformer transducer (online)"
            encoder != null && decoder != null && joiner != null ->
                "Transducer (encoder/decoder/joiner)"
            singleModel != null && singleModel.name.contains("paraformer", ignoreCase = true) ->
                "Paraformer (single model)"
            singleModel != null && singleModel.name.contains("sense", ignoreCase = true) ->
                "SenseVoice (single model)"
            singleModel != null ->
                "NeMo CTC (single model)"
            else -> "Unknown"
        }
    }

    private fun locateModelFiles(dir: File): DetectedModelFiles? {
        val files = dir.listFiles()?.filter { it.isFile && it.length() > 0L }.orEmpty()
        val tokens = files.firstOrNull { it.name.equals("tokens.txt", ignoreCase = true) } ?: return null
        val encoder = files.firstOrNull {
            it.name.contains("encoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }
        val decoder = files.firstOrNull {
            it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }
        val joiner = files.firstOrNull {
            it.name.contains("joiner", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }
        val singleModel = files.firstOrNull {
            it.name.contains("model", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }
        if ((encoder == null || decoder == null || joiner == null) && singleModel == null) {
            return null
        }
        return DetectedModelFiles(
            tokens = tokens,
            encoder = encoder,
            decoder = decoder,
            joiner = joiner,
            singleModel = singleModel
        )
    }

    private fun createOnlineRecognizerViaReflection(files: DetectedModelFiles): Any {
        require(files.isTransducer) { "OnlineRecognizer requires encoder/decoder/joiner files." }
        val pkg = "com.k2fsa.sherpa.onnx"
        val recognizerClass = Class.forName("$pkg.OnlineRecognizer")
        val recognizerConfigClass = Class.forName("$pkg.OnlineRecognizerConfig")
        val modelConfigClass = Class.forName("$pkg.OnlineModelConfig")
        val featConfigClass = Class.forName("$pkg.FeatureConfig")
        val transducerClass = Class.forName("$pkg.OnlineTransducerModelConfig")

        val featConfig = featConfigClass.getDeclaredConstructor().newInstance()
        setFieldOrProp(featConfig, "sampleRate", AudioRecorderHelper.SAMPLE_RATE)
        setFieldOrProp(featConfig, "featureDim", 80)

        val transducer = transducerClass.getDeclaredConstructor().newInstance()
        setFieldOrProp(transducer, "encoder", files.encoder!!.absolutePath)
        setFieldOrProp(transducer, "decoder", files.decoder!!.absolutePath)
        setFieldOrProp(transducer, "joiner", files.joiner!!.absolutePath)

        val modelConfig = modelConfigClass.getDeclaredConstructor().newInstance()
        setFieldOrProp(modelConfig, "transducer", transducer)
        setFieldOrProp(modelConfig, "tokens", files.tokens.absolutePath)
        setFieldOrProp(modelConfig, "numThreads", 2)
        setFieldOrProp(modelConfig, "debug", false)
        setFieldOrProp(modelConfig, "provider", "cpu")
        setFieldOrPropIfSupported(modelConfig, "modelType", "zipformer")

        val recognizerConfig = recognizerConfigClass.getDeclaredConstructor().newInstance()
        setFieldOrProp(recognizerConfig, "featConfig", featConfig)
        setFieldOrProp(recognizerConfig, "modelConfig", modelConfig)
        setFieldOrProp(recognizerConfig, "enableEndpoint", false)
        setFieldOrProp(recognizerConfig, "decodingMethod", "greedy_search")
        setFieldOrPropIfSupported(recognizerConfig, "maxActivePaths", 4)

        val ctor = recognizerClass.getConstructor(AssetManager::class.java, recognizerConfigClass)
        return ctor.newInstance(null, recognizerConfig)
    }

    private fun createOfflineRecognizerViaReflection(files: DetectedModelFiles): Any {
        val pkg = "com.k2fsa.sherpa.onnx"
        val recognizerClass = Class.forName("$pkg.OfflineRecognizer")
        val recognizerConfigClass = Class.forName("$pkg.OfflineRecognizerConfig")
        val modelConfigClass = Class.forName("$pkg.OfflineModelConfig")
        val featConfigClass = Class.forName("$pkg.FeatureConfig")

        val featConfig = featConfigClass.getDeclaredConstructor().newInstance()
        setFieldOrProp(featConfig, "sampleRate", AudioRecorderHelper.SAMPLE_RATE)
        setFieldOrProp(featConfig, "featureDim", 80)

        val modelConfig = modelConfigClass.getDeclaredConstructor().newInstance()
        setFieldOrProp(modelConfig, "tokens", files.tokens.absolutePath)
        setFieldOrProp(modelConfig, "numThreads", 2)
        setFieldOrProp(modelConfig, "debug", false)
        setFieldOrProp(modelConfig, "provider", "cpu")

        if (files.isTransducer) {
            val transducerClass = Class.forName("$pkg.OfflineTransducerModelConfig")
            val transducer = transducerClass.getDeclaredConstructor().newInstance()
            setFieldOrProp(transducer, "encoder", files.encoder!!.absolutePath)
            setFieldOrProp(transducer, "decoder", files.decoder!!.absolutePath)
            setFieldOrProp(transducer, "joiner", files.joiner!!.absolutePath)
            setFieldOrProp(modelConfig, "transducer", transducer)
        } else if (files.singleModel != null) {
            val singleName = files.singleModel.name.lowercase()
            val subClassName = when {
                singleName.contains("paraformer") -> "OfflineParaformerModelConfig"
                singleName.contains("sense") -> "OfflineSenseVoiceModelConfig"
                else -> "OfflineNemoEncDecCtcModelConfig"
            }
            val subFieldName = when {
                singleName.contains("paraformer") -> "paraformer"
                singleName.contains("sense") -> "senseVoice"
                else -> "nemo"
            }
            val subConfig = Class.forName("$pkg.$subClassName").getDeclaredConstructor().newInstance()
            setFieldOrProp(subConfig, "model", files.singleModel.absolutePath)
            setFieldOrProp(modelConfig, subFieldName, subConfig)
        }

        val recognizerConfig = recognizerConfigClass.getDeclaredConstructor().newInstance()
        setFieldOrProp(recognizerConfig, "featConfig", featConfig)
        setFieldOrProp(recognizerConfig, "modelConfig", modelConfig)

        val ctor = recognizerClass.getConstructor(AssetManager::class.java, recognizerConfigClass)
        return ctor.newInstance(null, recognizerConfig)
    }

    private fun decodeWithReflection(recognizer: Any, pcm: ShortArray, durationMs: Long): TranscriptionResult {
        return try {
            val samples = FloatArray(pcm.size) { i -> pcm[i] / 32768.0f }
            val stream = if (useOnlineRecognizer) {
                recognizer.javaClass.getMethod("createStream", String::class.java)
                    .invoke(recognizer, "")
            } else {
                recognizer.javaClass.getMethod("createStream").invoke(recognizer)
            } ?: return TranscriptionResult("", false, "Sherpa-ONNX stream তৈরি হয়নি।", durationMs)

            try {
                val accept = stream.javaClass.getMethod(
                    "acceptWaveform",
                    FloatArray::class.java,
                    Int::class.javaPrimitiveType
                )
                if (useOnlineRecognizer) {
                    val isReady = recognizer.javaClass.getMethod("isReady", stream.javaClass)
                    val decode = recognizer.javaClass.getMethod("decode", stream.javaClass)

                    // Feed PCM in 100 ms chunks and decode as soon as enough frames are buffered.
                    var offset = 0
                    while (offset < samples.size) {
                        val count = minOf(ONLINE_CHUNK_SAMPLES, samples.size - offset)
                        val chunk = samples.copyOfRange(offset, offset + count)
                        accept.invoke(stream, chunk, AudioRecorderHelper.SAMPLE_RATE)
                        while (isReady.invoke(recognizer, stream) == true) {
                            decode.invoke(recognizer, stream)
                        }
                        offset += count
                    }

                    // A short tail of silence flushes the final Zipformer frames.
                    accept.invoke(stream, FloatArray(ONLINE_TAIL_SILENCE_SAMPLES), AudioRecorderHelper.SAMPLE_RATE)
                    runCatching { stream.javaClass.getMethod("inputFinished").invoke(stream) }
                    while (isReady.invoke(recognizer, stream) == true) {
                        decode.invoke(recognizer, stream)
                    }
                } else {
                    accept.invoke(stream, samples, AudioRecorderHelper.SAMPLE_RATE)
                    recognizer.javaClass.getMethod("decode", stream.javaClass).invoke(recognizer, stream)
                }

                val resultObj = recognizer.javaClass.getMethod("getResult", stream.javaClass)
                    .invoke(recognizer, stream)
                val rawText = runCatching {
                    resultObj?.javaClass?.getMethod("getText")?.invoke(resultObj) as? String
                }.getOrNull() ?: runCatching {
                    resultObj?.javaClass?.getField("text")?.get(resultObj) as? String
                }.getOrNull().orEmpty()

                val text = rawText.trim()
                if (text.isNotEmpty()) {
                    TranscriptionResult(
                        text = text,
                        success = true,
                        statusMessage = "অফলাইন শোনা গেছে: $text",
                        durationMs = durationMs
                    )
                } else {
                    TranscriptionResult(
                        text = "",
                        success = false,
                        statusMessage = "অফলাইন মডেলে বাংলা কথা শনাক্ত হয়নি — আরও স্পষ্ট করে বলুন।",
                        durationMs = durationMs
                    )
                }
            } finally {
                runCatching { stream.javaClass.getMethod("release").invoke(stream) }
            }
        } catch (t: Throwable) {
            TranscriptionResult(
                text = "",
                success = false,
                statusMessage = "অফলাইন ডিকোড এরর: ${t.message ?: t.javaClass.simpleName}",
                durationMs = durationMs
            )
        }
    }

    /** Sets a public property or field; throws when neither exists so config errors are visible. */
    private fun setFieldOrProp(target: Any, name: String, value: Any) {
        val setterName = "set" + name.replaceFirstChar { it.uppercaseChar() }
        val setter = target.javaClass.methods.firstOrNull {
            it.name == setterName && it.parameterCount == 1
        }
        if (setter != null) {
            setter.invoke(target, value)
            return
        }
        val field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        field.set(target, value)
    }

    /** Optional tuning knob: older/newer AAR revisions may not expose the property. */
    private fun setFieldOrPropIfSupported(target: Any, name: String, value: Any) {
        runCatching { setFieldOrProp(target, name, value) }
    }

    private fun isSherpaClassAvailable(): Boolean {
        return runCatching {
            Class.forName("com.k2fsa.sherpa.onnx.OnlineRecognizer")
            true
        }.getOrElse {
            runCatching {
                Class.forName("com.k2fsa.sherpa.onnx.OfflineRecognizer")
                true
            }.getOrDefault(false)
        }
    }

    companion object {
        private const val ONLINE_CHUNK_SAMPLES = 1_600 // 100 ms at 16 kHz
        private const val ONLINE_TAIL_SILENCE_SAMPLES = 6_400 // 400 ms at 16 kHz
    }
}
