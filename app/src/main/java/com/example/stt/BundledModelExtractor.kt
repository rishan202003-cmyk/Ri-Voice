package com.example.stt

import android.content.Context
import java.io.File
import java.io.FileOutputStream

data class BundledExtractionResult(
    val directoryPath: String,
    val bundledAvailable: Boolean,
    val extractedNow: Boolean,
    val ready: Boolean,
    val files: List<String>,
    val statusMessage: String
)

/**
 * Extracts the pre-bundled Bengali Sherpa-ONNX model from APK assets (`models/bn-sherpa`)
 * into internal app storage (`filesDir/models/bn-sherpa`) on first launch so the app works
 * 100% offline immediately without requiring manual downloads.
 */
object BundledModelExtractor {

    const val ASSET_MODEL_DIR = "models/bn-sherpa"
    const val INTERNAL_SUBDIR = "models/bn-sherpa"

    fun getTargetDir(context: Context): File {
        return File(context.applicationContext.filesDir, INTERNAL_SUBDIR)
    }

    fun hasBundledAssets(context: Context): Boolean {
        val list = runCatching { context.assets.list(ASSET_MODEL_DIR) }.getOrNull().orEmpty()
        val hasTokens = list.any { it.equals("tokens.txt", ignoreCase = true) }
        val hasOnnx = list.any { it.endsWith(".onnx", ignoreCase = true) }
        return hasTokens && hasOnnx
    }

    fun isExtractedAndValid(dir: File): Boolean {
        if (!dir.exists() || !dir.isDirectory) return false
        val files = dir.listFiles()?.filter { it.isFile && it.length() > 0L }.orEmpty()
        val hasTokens = files.any { it.name.equals("tokens.txt", ignoreCase = true) }
        val hasEncoder = files.any { it.name.contains("encoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val hasDecoder = files.any { it.name.contains("decoder", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val hasJoiner = files.any { it.name.contains("joiner", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        val hasSingle = files.any { it.name.contains("model", ignoreCase = true) && it.name.endsWith(".onnx", ignoreCase = true) }
        return hasTokens && ((hasEncoder && hasDecoder && hasJoiner) || hasSingle)
    }

    @Synchronized
    fun ensureExtracted(context: Context, force: Boolean = false): BundledExtractionResult {
        val appContext = context.applicationContext
        val targetDir = getTargetDir(appContext)
        val assetFiles = runCatching { appContext.assets.list(ASSET_MODEL_DIR) }
            .getOrNull()
            ?.filter { it.isNotBlank() }
            .orEmpty()
        val bundled = assetFiles.any { it.equals("tokens.txt", ignoreCase = true) } &&
            assetFiles.any { it.endsWith(".onnx", ignoreCase = true) }

        if (!force && isExtractedAndValid(targetDir)) {
            val existing = targetDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
            return BundledExtractionResult(
                directoryPath = targetDir.absolutePath,
                bundledAvailable = bundled,
                extractedNow = false,
                ready = true,
                files = existing,
                statusMessage = if (bundled) {
                    "Bundled · Extracted · Ready (${existing.size} ফাইল)"
                } else {
                    "Extracted · Ready (${existing.size} ফাইল)"
                }
            )
        }

        if (!bundled) {
            return BundledExtractionResult(
                directoryPath = targetDir.absolutePath,
                bundledAvailable = false,
                extractedNow = false,
                ready = false,
                files = emptyList(),
                statusMessage = "APK-তে বাংলা মডেল বান্ডেল করা নেই (assets/$ASSET_MODEL_DIR)।"
            )
        }

        if (!targetDir.exists() && !targetDir.mkdirs()) {
            return BundledExtractionResult(
                directoryPath = targetDir.absolutePath,
                bundledAvailable = true,
                extractedNow = false,
                ready = false,
                files = emptyList(),
                statusMessage = "মডেল ফোল্ডার তৈরি করা যায়নি: ${targetDir.absolutePath}"
            )
        }

        return try {
            for (name in assetFiles) {
                val outFile = File(targetDir, name)
                val tmpFile = File(targetDir, "$name.tmp")
                appContext.assets.open("$ASSET_MODEL_DIR/$name").use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        input.copyTo(output, bufferSize = 32 * 1024)
                        output.fd.sync()
                    }
                }
                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
            }

            val valid = isExtractedAndValid(targetDir)
            val extractedNames = targetDir.listFiles()?.filter { it.isFile }?.map { it.name }?.sorted().orEmpty()
            BundledExtractionResult(
                directoryPath = targetDir.absolutePath,
                bundledAvailable = true,
                extractedNow = true,
                ready = valid,
                files = extractedNames,
                statusMessage = if (valid) {
                    "Bundled · Extracted · Ready (${extractedNames.size} ফাইল)"
                } else {
                    "এক্সট্র্যাক্ট হয়েছে, তবে মডেল ফাইল অসম্পূর্ণ: ${extractedNames.joinToString(", ")}"
                }
            )
        } catch (t: Throwable) {
            BundledExtractionResult(
                directoryPath = targetDir.absolutePath,
                bundledAvailable = true,
                extractedNow = false,
                ready = false,
                files = emptyList(),
                statusMessage = "মডেল এক্সট্র্যাক্ট এরর: ${t.message ?: t.javaClass.simpleName}"
            )
        }
    }
}
