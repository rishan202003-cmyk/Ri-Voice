package com.example.stt

import android.content.Context
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Locale

data class BundledModelStatus(
    val directoryPath: String,
    val bundledAvailable: Boolean,
    val extracted: Boolean,
    val extractedNow: Boolean,
    val checksumVerified: Boolean,
    val ready: Boolean,
    val files: List<String>,
    val missingFiles: List<String>,
    val invalidFiles: List<String>,
    val statusMessage: String
)

/**
 * Owns the pre-bundled Bengali Sherpa-ONNX model that ships inside the APK
 * (`assets/models/bn-sherpa/`).
 *
 * On first launch (or when files are incomplete) the model is streamed once into
 * internal app storage (`filesDir/models/bn-sherpa/`), never into external storage,
 * and checked against the exact byte sizes and SHA-256 hashes of the pinned model.
 * No manual downloads, no `/sdcard/Download/ri-voice-model` folder, no runtime internet.
 */
object BundledModelExtractor {

    const val ASSET_MODEL_DIR = "models/bn-sherpa"
    const val INTERNAL_SUBDIR = "models/bn-sherpa"
    const val MODEL_ID = "sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09"
    const val MODEL_LANGUAGE = "bn-BD / bn-IN (Bengali)"
    const val MODEL_SOURCE =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-bn-vosk-2026-02-09.tar.bz2"

    /** Files the native engine cannot start without. */
    val REQUIRED_FILES = listOf("tokens.txt", "encoder.onnx", "decoder.onnx", "joiner.onnx")

    /** Exact sizes of the pinned official model files (bytes). */
    val EXPECTED_SIZES = mapOf(
        "tokens.txt" to 6_252L,
        "encoder.onnx" to 90_994_145L,
        "decoder.onnx" to 2_093_080L,
        "joiner.onnx" to 1_026_462L,
        "bpe.model" to 8_485L
    )

    /** SHA-256 of the pinned official model files, verified again after extraction. */
    val EXPECTED_SHA256 = mapOf(
        "tokens.txt" to "6f3a4d64d7da07e7dd7f3fd679e07607be3ec149d1b807726dbb8bbcc80a9fe1",
        "encoder.onnx" to "779f2412d6fa56f76be9fe71349cdf3edd10434ae9b1fc5e49834fb904320516",
        "decoder.onnx" to "fc03e8ca154593b95748198a56de115d4e6048d97c41692f93dfefb05f3693b4",
        "joiner.onnx" to "1df7319f4f9c36d7130cacaf629e1d52e904070e7a14bca9d4f209edeb162da6",
        "bpe.model" to "c0581bb51956c647018fc6c0d6b625e203ca7b6460ea054d76582dc8aee0c8ad"
    )

    fun getTargetDir(context: Context): File {
        return File(context.applicationContext.filesDir, INTERNAL_SUBDIR)
    }

    /** True only when every required model file is really packaged in the APK assets. */
    fun hasBundledAssets(context: Context): Boolean {
        val names = listAssetFiles(context)
        return REQUIRED_FILES.all { it in names }
    }

    /** Fast, synchronous status snapshot for UI rendering (no extraction or hashing). */
    fun peek(context: Context): BundledModelStatus {
        val appContext = context.applicationContext
        val targetDir = getTargetDir(appContext)
        val assetFiles = listAssetFiles(appContext)
        val bundled = REQUIRED_FILES.all { it in assetFiles }
        val missingAssets = REQUIRED_FILES.filterNot { it in assetFiles }
        val extracted = isExtractedAndValid(targetDir, verifyChecksums = false)
        val missingLocal = REQUIRED_FILES.filterNot { File(targetDir, it).isFile }
        val files = targetDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
        val message = when {
            !bundled && !extracted ->
                "APK-তে বাংলা মডেল পাওয়া যায়নি (missing assets: ${missingAssets.joinToString(", ")})।"
            !bundled && extracted ->
                "Extracted · Ready (এই APK-তে bundled asset নেই; আগে এক্সট্র্যাক্ট করা মডেল ব্যবহার হচ্ছে)।"
            !extracted ->
                "Bundled · Extract হচ্ছে… (${targetDir.absolutePath})"
            else ->
                "Bundled · Extracted · Ready"
        }
        return BundledModelStatus(
            directoryPath = targetDir.absolutePath,
            bundledAvailable = bundled,
            extracted = extracted,
            extractedNow = false,
            checksumVerified = false,
            ready = extracted,
            files = files,
            missingFiles = if (extracted) emptyList() else missingLocal,
            invalidFiles = emptyList(),
            statusMessage = message
        )
    }

    fun isExtractedAndValid(dir: File, verifyChecksums: Boolean = false): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        for (name in REQUIRED_FILES) {
            val file = File(dir, name)
            if (!file.isFile) return false
            val expectedSize = EXPECTED_SIZES[name]
            if (expectedSize != null && file.length() != expectedSize) return false
            if (file.length() <= 0L) return false
        }
        if (verifyChecksums) {
            for (name in REQUIRED_FILES) {
                val expectedHash = EXPECTED_SHA256[name] ?: continue
                if (sha256(File(dir, name)) != expectedHash) return false
            }
        }
        return true
    }

    /**
     * Ensures the bundled model exists in internal storage.
     *
     * @param force re-copy every bundled file even if valid files already exist.
     * @param verifyChecksums recompute SHA-256 for existing files instead of trusting sizes only.
     */
    @Synchronized
    fun ensureExtracted(
        context: Context,
        force: Boolean = false,
        verifyChecksums: Boolean = false
    ): BundledModelStatus {
        val appContext = context.applicationContext
        val targetDir = getTargetDir(appContext)
        val assetFiles = listAssetFiles(appContext)
        val missingAssets = REQUIRED_FILES.filterNot { it in assetFiles }
        val bundled = missingAssets.isEmpty()

        if (!bundled) {
            val extracted = isExtractedAndValid(targetDir, verifyChecksums = verifyChecksums)
            val files = targetDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
            return BundledModelStatus(
                directoryPath = targetDir.absolutePath,
                bundledAvailable = false,
                extracted = extracted,
                extractedNow = false,
                checksumVerified = extracted && verifyChecksums,
                ready = extracted,
                files = files,
                missingFiles = missingAssets,
                invalidFiles = emptyList(),
                statusMessage = if (extracted) {
                    "Extracted · Ready ( bundled asset নেই, তাই আগের মডেলই ব্যবহার হচ্ছে )"
                } else {
                    "APK-তে বাংলা মডেল বান্ডেল করা নেই — missing assets: ${missingAssets.joinToString(", ")}"
                }
            )
        }

        if (!force && isExtractedAndValid(targetDir, verifyChecksums = verifyChecksums)) {
            val existing = targetDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
            return BundledModelStatus(
                directoryPath = targetDir.absolutePath,
                bundledAvailable = true,
                extracted = true,
                extractedNow = false,
                checksumVerified = verifyChecksums,
                ready = true,
                files = existing,
                missingFiles = emptyList(),
                invalidFiles = emptyList(),
                statusMessage = if (verifyChecksums) {
                    "Bundled · Extracted · Ready · Verified (SHA-256 মিলেছে)"
                } else {
                    "Bundled · Extracted · Ready"
                }
            )
        }

        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return failureStatus(
                targetDir, bundled = true, extractedNow = false,
                message = "মডেল ফোল্ডার তৈরি করা যায়নি: ${targetDir.absolutePath}"
            )
        }

        val copied = mutableListOf<String>()
        return try {
            for (name in assetFiles) {
                if (name.isBlank() || name.contains('/')) continue
                // Sub-directories (if any) are not part of the model.
                val nested = runCatching { appContext.assets.list("$ASSET_MODEL_DIR/$name") }.getOrNull()
                if (!nested.isNullOrEmpty()) continue

                val outFile = File(targetDir, name)
                val tmpFile = File(targetDir, "$name.ripart")
                if (tmpFile.exists()) tmpFile.delete()
                appContext.assets.open("$ASSET_MODEL_DIR/$name").use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        input.copyTo(output, DEFAULT_BUFFER_SIZE * 2)
                        output.fd.sync()
                    }
                }
                if (outFile.exists() && !outFile.delete()) {
                    throw IllegalStateException("Could not replace ${outFile.absolutePath}")
                }
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
                copied += name
            }

            // Remove stale files from an older bundled model so diagnostics stay truthful.
            val allowed = assetFiles.toSet()
            targetDir.listFiles()?.forEach { file ->
                if (file.isFile && file.name !in allowed && !file.name.endsWith(".ripart")) {
                    file.delete()
                }
            }

            val valid = isExtractedAndValid(targetDir, verifyChecksums = true)
            val names = targetDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
            val missingLocal = REQUIRED_FILES.filterNot { it in names }
            val invalid = if (valid) emptyList() else names.filter { name ->
                val expected = EXPECTED_SIZES[name]
                expected != null && File(targetDir, name).length() != expected
            }
            BundledModelStatus(
                directoryPath = targetDir.absolutePath,
                bundledAvailable = true,
                extracted = valid,
                extractedNow = true,
                checksumVerified = valid,
                ready = valid,
                files = names,
                missingFiles = missingLocal,
                invalidFiles = invalid,
                statusMessage = if (valid) {
                    "Bundled · Extracted${if (force || verifyChecksums) " (re-extracted)" else ""} · Ready · Verified (${copied.size}টি ফাইল, SHA-256 মিলেছে)"
                } else {
                    "এক্সট্র্যাক্ট হয়েছে, তবে মডেল যাচাই ব্যর্থ: missing=${missingLocal.joinToString(", ")} invalid=${invalid.joinToString(", ")}"
                }
            )
        } catch (t: Throwable) {
            targetDir.listFiles()?.filter { it.name.endsWith(".ripart") }?.forEach { it.delete() }
            failureStatus(
                targetDir, bundled = true, extractedNow = copied.isNotEmpty(),
                message = "মডেল এক্সট্র্যাক্ট এরর: ${t.message ?: t.javaClass.simpleName}"
            )
        }
    }

    private fun failureStatus(
        targetDir: File,
        bundled: Boolean,
        extractedNow: Boolean,
        message: String
    ): BundledModelStatus {
        val files = targetDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
        val missingLocal = REQUIRED_FILES.filterNot { File(targetDir, it).isFile }
        val invalid = REQUIRED_FILES.filter { name ->
            val f = File(targetDir, name)
            f.isFile && EXPECTED_SIZES[name]?.let { it != f.length() } == true
        }
        return BundledModelStatus(
            directoryPath = targetDir.absolutePath,
            bundledAvailable = bundled,
            extracted = false,
            extractedNow = extractedNow,
            checksumVerified = false,
            ready = false,
            files = files,
            missingFiles = missingLocal,
            invalidFiles = invalid,
            statusMessage = message
        )
    }

    private fun listAssetFiles(context: Context): List<String> {
        return runCatching { context.applicationContext.assets.list(ASSET_MODEL_DIR) }
            .getOrNull()
            ?.filter { it.isNotBlank() }
            ?.sorted()
            .orEmpty()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 2)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { String.format(Locale.US, "%02x", it) }
    }
}
