package com.example.stt

import java.io.File

/**
 * Offline Bengali STT engine adapter for `sherpa-onnx` (100% local, zero Google, zero internet).
 *
 * No large ML binaries or native AARs are committed to git. Drop `sherpa-onnx.aar` into
 * `app/libs/` and place a Bengali ONNX model folder (containing `tokens.txt` plus either
 * `encoder*.onnx` / `decoder*.onnx` / `joiner*.onnx` OR a single `model*.onnx`) into the
 * configured model directory (default `/sdcard/Download/ri-voice-model/` or app files dir).
 *
 * When both the AAR and model files are present, this class uses reflection to initialize
 * `com.k2fsa.sherpa.onnx.OnlineRecognizer` / `OfflineRecognizer` and decode 16kHz mono PCM offline.
 */
class SherpaOnnxEngine : SpeechEngine {

    override val engineName: String = "Sherpa-ONNX (100% Offline)"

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
    private var isOnlineRecognizer: Boolean = false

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
                summary = "মডেল ফোল্ডার পাওয়া যায়নি। অফলাইন বাংলা মডেল ফাইল এই ফোল্ডারে রাখুন।"
            )
        }

        val fileObjects = dir.listFiles()
            ?.filter { it.isFile }
            ?.sortedBy { it.name.lowercase() }
            .orEmpty()
        val files = fileObjects.map { it.name }

        val tokens = fileObjects.firstOrNull { it.name.equals("tokens.txt", ignoreCase = true) }
        val encoder = fileObjects.firstOrNull { it.name.contains("encoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val decoder = fileObjects.firstOrNull { it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val joiner = fileObjects.firstOrNull { it.name.contains("joiner", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val singleModel = fileObjects.firstOrNull {
            it.name.contains("model", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true)
        }

        val hasValidGraph = (encoder != null && decoder != null && joiner != null) || singleModel != null

        if (tokens == null || !hasValidGraph) {
            val missing = buildList {
                if (tokens == null) add("tokens.txt")
                if (!hasValidGraph) {
                    if (encoder == null) add("encoder*.onnx")
                    if (decoder == null) add("decoder*.onnx")
                    if (joiner == null) add("joiner*.onnx")
                    add("(অথবা একক model*.onnx)")
                }
            }
            return ModelInspection(
                directoryPath = modelDir,
                readiness = EngineReadiness.MISSING_MODEL_FILES,
                foundFiles = files,
                missingFiles = missing,
                summary = "মডেল ফাইল কম আছে: ${missing.joinToString(", ")}"
            )
        }

        val hasSherpaLibrary = isSherpaClassAvailable()
        return if (hasSherpaLibrary) {
            ModelInspection(
                directoryPath = modelDir,
                readiness = EngineReadiness.READY,
                foundFiles = files,
                missingFiles = emptyList(),
                summary = "অফলাইন বাংলা মডেল ও Sherpa-ONNX ইঞ্জিন প্রস্তুত।"
            )
        } else {
            ModelInspection(
                directoryPath = modelDir,
                readiness = EngineReadiness.AWAITING_SHERPA_AAR,
                foundFiles = files,
                missingFiles = listOf("sherpa-onnx.aar (app/libs/)"),
                summary = "মডেল ফাইল পাওয়া গেছে (${files.size}টি), কিন্তু APK-তে sherpa-onnx.aar যোগ করা হয়নি (app/libs/)।"
            )
        }
    }

    override fun initialize(modelDir: String): Boolean {
        val inspection = inspectModelDir(modelDir)
        initializedModelDir = modelDir
        lastStatus = inspection.summary

        if (inspection.readiness != EngineReadiness.READY) {
            isReady = false
            return false
        }

        val detected = locateModelFiles(File(modelDir))
        if (detected == null) {
            isReady = false
            lastStatus = "মডেল ফাইল শনাক্ত করা যায়নি: $modelDir"
            return false
        }
        detectedModelFiles = detected

        if (recognizerInstance != null) {
            isReady = true
            return true
        }

        return try {
            val preferOnline = detected.isTransducer &&
                detected.encoder?.name?.contains("streaming", ignoreCase = true) == true
            val instance = if (preferOnline) {
                createOnlineRecognizerViaReflection(detected)?.also { isOnlineRecognizer = true }
                    ?: createOfflineRecognizerViaReflection(detected)?.also { isOnlineRecognizer = false }
            } else {
                createOfflineRecognizerViaReflection(detected)?.also { isOnlineRecognizer = false }
                    ?: createOnlineRecognizerViaReflection(detected)?.also { isOnlineRecognizer = true }
            }
            if (instance != null) {
                recognizerInstance = instance
                isReady = true
                lastStatus = if (isOnlineRecognizer) {
                    "Sherpa-ONNX Streaming অফলাইন বাংলা ইঞ্জিন চালু আছে।"
                } else {
                    "Sherpa-ONNX অফলাইন বাংলা ইঞ্জিন চালু আছে।"
                }
                true
            } else {
                isReady = false
                lastStatus = "Sherpa-ONNX AAR ক্লাস স্ট্রাকচার মেলেনি — অফিসিয়াল v2.0.4+ AAR ব্যবহার করুন।"
                false
            }
        } catch (t: Throwable) {
            isReady = false
            lastStatus = "Sherpa-ONNX চালু করা যায়নি: ${t.message ?: t.javaClass.simpleName}"
            false
        }
    }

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
                statusMessage = "অফলাইন মডেল ফোল্ডার সেট করা নেই।",
                durationMs = durationMs
            )
        }

        val inspection = inspectModelDir(dirPath)
        lastStatus = inspection.summary

        return when (inspection.readiness) {
            EngineReadiness.MISSING_DIRECTORY -> TranscriptionResult(
                text = "",
                success = false,
                statusMessage = "অফলাইন মডেল ফোল্ডার নেই ($dirPath)। ইন্টারনেট ছাড়াই চালাতে বাংলা ONNX মডেল রাখুন অথবা ফোনে Offline Bengali pack ডাউনলোড করুন।",
                durationMs = durationMs
            )

            EngineReadiness.MISSING_MODEL_FILES -> TranscriptionResult(
                text = "",
                success = false,
                statusMessage = "মডেল ফাইল নেই (${inspection.missingFiles.joinToString(", ")})। $dirPath ফোল্ডারে বাংলা মডেল কপি করুন।",
                durationMs = durationMs
            )

            EngineReadiness.AWAITING_SHERPA_AAR -> TranscriptionResult(
                text = "",
                success = false,
                statusMessage = "মডেল ফাইল আছে, কিন্তু sherpa-onnx.aar app/libs/-এ রেখে APK রিবিল্ড করতে হবে।",
                durationMs = durationMs
            )

            EngineReadiness.INIT_ERROR -> TranscriptionResult(
                text = "",
                success = false,
                statusMessage = "STT ইঞ্জিন এরর: $lastStatus",
                durationMs = durationMs
            )

            EngineReadiness.READY -> {
                val recognizer = recognizerInstance ?: run {
                    if (!initialize(dirPath)) {
                        return TranscriptionResult(
                            text = "",
                            success = false,
                            statusMessage = lastStatus,
                            durationMs = durationMs
                        )
                    }
                    recognizerInstance
                } ?: return TranscriptionResult(
                    text = "",
                    success = false,
                    statusMessage = lastStatus,
                    durationMs = durationMs
                )

                decodeWithReflection(recognizer, pcm, durationMs)
            }
        }
    }

    override fun release() {
        val instance = recognizerInstance
        recognizerInstance = null
        isOnlineRecognizer = false
        isReady = false
        detectedModelFiles = null
        initializedModelDir = null
        if (instance != null) {
            runCatching {
                instance.javaClass.getMethod("release").invoke(instance)
            }
        }
        lastStatus = "Released"
    }

    private fun locateModelFiles(dir: File): DetectedModelFiles? {
        val files = dir.listFiles()?.filter { it.isFile }.orEmpty()
        val tokens = files.firstOrNull { it.name.equals("tokens.txt", ignoreCase = true) } ?: return null
        val encoder = files.firstOrNull { it.name.contains("encoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val decoder = files.firstOrNull { it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val joiner = files.firstOrNull { it.name.contains("joiner", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val singleModel = files.firstOrNull { it.name.contains("model", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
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

    private fun createOnlineRecognizerViaReflection(files: DetectedModelFiles): Any? {
        if (!files.isTransducer) return null
        return runCatching {
            val pkg = "com.k2fsa.sherpa.onnx"
            val recognizerClass = Class.forName("$pkg.OnlineRecognizer")
            val recognizerConfigClass = Class.forName("$pkg.OnlineRecognizerConfig")
            val modelConfigClass = Class.forName("$pkg.OnlineModelConfig")
            val featConfigClass = Class.forName("$pkg.FeatureConfig")
            val transducerClass = Class.forName("$pkg.OnlineTransducerModelConfig")

            val featConfig = featConfigClass.getDeclaredConstructor().newInstance()
            setIntFieldOrProp(featConfig, "sampleRate", AudioRecorderHelper.SAMPLE_RATE)
            setIntFieldOrProp(featConfig, "featureDim", 80)

            val transducer = transducerClass.getDeclaredConstructor().newInstance()
            setStringFieldOrProp(transducer, "encoder", files.encoder!!.absolutePath)
            setStringFieldOrProp(transducer, "decoder", files.decoder!!.absolutePath)
            setStringFieldOrProp(transducer, "joiner", files.joiner!!.absolutePath)

            val modelConfig = modelConfigClass.getDeclaredConstructor().newInstance()
            setStringFieldOrProp(modelConfig, "tokens", files.tokens.absolutePath)
            setIntFieldOrProp(modelConfig, "numThreads", 2)
            setBooleanFieldOrProp(modelConfig, "debug", false)
            setFieldOrProp(modelConfig, "transducer", transducer)

            val recognizerConfig = recognizerConfigClass.getDeclaredConstructor().newInstance()
            setFieldOrProp(recognizerConfig, "featConfig", featConfig)
            setFieldOrProp(recognizerConfig, "modelConfig", modelConfig)
            setBooleanFieldOrProp(recognizerConfig, "enableEndpoint", false)

            val ctor = recognizerClass.getConstructor(
                android.content.res.AssetManager::class.java,
                recognizerConfigClass
            )
            ctor.newInstance(null, recognizerConfig)
        }.getOrNull()
    }

    private fun createOfflineRecognizerViaReflection(files: DetectedModelFiles): Any? {
        val pkg = "com.k2fsa.sherpa.onnx"
        val recognizerClass = Class.forName("$pkg.OfflineRecognizer")
        val recognizerConfigClass = Class.forName("$pkg.OfflineRecognizerConfig")
        val modelConfigClass = Class.forName("$pkg.OfflineModelConfig")
        val featConfigClass = Class.forName("$pkg.FeatureConfig")

        val featConfig = featConfigClass.getDeclaredConstructor().newInstance()
        setIntFieldOrProp(featConfig, "sampleRate", AudioRecorderHelper.SAMPLE_RATE)
        setIntFieldOrProp(featConfig, "featureDim", 80)

        val modelConfig = modelConfigClass.getDeclaredConstructor().newInstance()
        setStringFieldOrProp(modelConfig, "tokens", files.tokens.absolutePath)
        setIntFieldOrProp(modelConfig, "numThreads", 2)
        setBooleanFieldOrProp(modelConfig, "debug", false)

        if (files.isTransducer) {
            val transducerClass = Class.forName("$pkg.OfflineTransducerModelConfig")
            val transducer = transducerClass.getDeclaredConstructor().newInstance()
            setStringFieldOrProp(transducer, "encoder", files.encoder!!.absolutePath)
            setStringFieldOrProp(transducer, "decoder", files.decoder!!.absolutePath)
            setStringFieldOrProp(transducer, "joiner", files.joiner!!.absolutePath)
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
            setStringFieldOrProp(subConfig, "model", files.singleModel.absolutePath)
            setFieldOrProp(modelConfig, subFieldName, subConfig)
        }

        val recognizerConfig = recognizerConfigClass.getDeclaredConstructor().newInstance()
        setFieldOrProp(recognizerConfig, "featConfig", featConfig)
        setFieldOrProp(recognizerConfig, "modelConfig", modelConfig)

        val ctor = recognizerClass.getConstructor(
            android.content.res.AssetManager::class.java,
            recognizerConfigClass
        )
        return ctor.newInstance(null, recognizerConfig)
    }

    private fun decodeWithReflection(recognizer: Any, pcm: ShortArray, durationMs: Long): TranscriptionResult {
        return try {
            val floatSamples = FloatArray(pcm.size) { i -> pcm[i] / 32768.0f }
            val stream = if (isOnlineRecognizer) {
                recognizer.javaClass.getMethod("createStream", String::class.java).invoke(recognizer, "")
            } else {
                recognizer.javaClass.getMethod("createStream").invoke(recognizer)
            } ?: return TranscriptionResult("", false, "Sherpa-ONNX stream তৈরি হয়নি।", durationMs)

            try {
                stream.javaClass
                    .getMethod("acceptWaveform", FloatArray::class.java, Int::class.javaPrimitiveType)
                    .invoke(stream, floatSamples, AudioRecorderHelper.SAMPLE_RATE)
                if (isOnlineRecognizer) {
                    stream.javaClass
                        .getMethod("acceptWaveform", FloatArray::class.java, Int::class.javaPrimitiveType)
                        .invoke(stream, FloatArray(8000), AudioRecorderHelper.SAMPLE_RATE)
                    stream.javaClass.getMethod("inputFinished").invoke(stream)
                    val isReadyMethod = recognizer.javaClass.getMethod("isReady", stream.javaClass)
                    val decodeMethod = recognizer.javaClass.getMethod("decode", stream.javaClass)
                    while (isReadyMethod.invoke(recognizer, stream) as? Boolean == true) {
                        decodeMethod.invoke(recognizer, stream)
                    }
                } else {
                    recognizer.javaClass.getMethod("decode", stream.javaClass).invoke(recognizer, stream)
                }
                val resultObj = recognizer.javaClass.getMethod("getResult", stream.javaClass).invoke(recognizer, stream)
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

    private fun setStringFieldOrProp(target: Any, name: String, value: String) =
        setFieldOrProp(target, name, value)

    private fun setIntFieldOrProp(target: Any, name: String, value: Int) =
        setFieldOrProp(target, name, value)

    private fun setBooleanFieldOrProp(target: Any, name: String, value: Boolean) =
        setFieldOrProp(target, name, value)

    private fun setFieldOrProp(target: Any, name: String, value: Any) {
        val setterName = "set" + name.replaceFirstChar { it.uppercaseChar() }
        val setter = target.javaClass.methods.firstOrNull {
            it.name == setterName && it.parameterCount == 1
        }
        if (setter != null) {
            runCatching { setter.invoke(target, value) }
            return
        }
        runCatching {
            val field = target.javaClass.getDeclaredField(name)
            field.isAccessible = true
            field.set(target, value)
        }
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
}
