package com.example.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class SttEngineMode {
    /** Default: bundled Sherpa-ONNX Bengali model, 100% offline. */
    SHERPA_LOCAL,

    /** Optional, explicitly enabled fallback to Android/Google speech. */
    SYSTEM_BN
}

data class OperatorLogEntry(
    val id: Long,
    val timestampMs: Long,
    val source: String,
    val rawText: String,
    val intentLabel: String,
    val resultMessage: String,
    val success: Boolean
)

class OperatorPreferences(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val defaultModelDir: String = File(
        context.applicationContext.filesDir,
        "models/bn-sherpa"
    ).absolutePath

    fun getBubbleX(defaultValue: Int): Int = prefs.getInt(KEY_BUBBLE_X, defaultValue)
    fun getBubbleY(defaultValue: Int): Int = prefs.getInt(KEY_BUBBLE_Y, defaultValue)

    fun saveBubblePosition(x: Int, y: Int) {
        prefs.edit()
            .putInt(KEY_BUBBLE_X, x)
            .putInt(KEY_BUBBLE_Y, y)
            .apply()
    }

    /**
     * The model always lives in internal app storage. Older builds stored an external
     * `/sdcard/...` path here, so that stale value is migrated back to filesDir once.
     */
    fun getModelDir(): String {
        val saved = prefs.getString(KEY_MODEL_DIR, null)?.trim()
        if (!saved.isNullOrEmpty() && saved != defaultModelDir) {
            prefs.edit().putString(KEY_MODEL_DIR, defaultModelDir).apply()
        } else if (saved.isNullOrEmpty()) {
            prefs.edit().putString(KEY_MODEL_DIR, defaultModelDir).apply()
        }
        return defaultModelDir
    }

    fun getDefaultModelDir(): String = defaultModelDir

    @Suppress("UNUSED_PARAMETER")
    fun setModelDir(path: String) {
        prefs.edit().putString(KEY_MODEL_DIR, defaultModelDir).apply()
    }

    fun isAutoInjectDictation(): Boolean = prefs.getBoolean(KEY_AUTO_INJECT, false)

    fun setAutoInjectDictation(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_AUTO_INJECT, enabled).apply()
    }

    fun getEngineMode(): SttEngineMode {
        val raw = prefs.getString(KEY_ENGINE_MODE, SttEngineMode.SHERPA_LOCAL.name)
        // Old installs may have "AUTO" saved; only an explicit SYSTEM_BN enables fallback.
        val mode = SttEngineMode.entries.firstOrNull { it.name == raw } ?: SttEngineMode.SHERPA_LOCAL
        if (mode.name != raw) {
            prefs.edit().putString(KEY_ENGINE_MODE, mode.name).apply()
        }
        return mode
    }

    fun setEngineMode(mode: SttEngineMode) {
        prefs.edit().putString(KEY_ENGINE_MODE, mode.name).apply()
    }

    fun getSpeechLocale(): String {
        return prefs.getString(KEY_SPEECH_LOCALE, "bn-BD")?.takeIf { it.isNotBlank() } ?: "bn-BD"
    }

    fun setSpeechLocale(localeTag: String) {
        prefs.edit().putString(KEY_SPEECH_LOCALE, localeTag.ifBlank { "bn-BD" }).apply()
    }

    fun loadCustomAliases(): Map<String, String> {
        val raw = prefs.getString(KEY_CUSTOM_ALIASES, null) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = linkedMapOf<String, String>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key).trim()
                if (key.isNotBlank() && value.isNotBlank()) {
                    result[key] = value
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    fun saveCustomAliases(aliases: Map<String, String>) {
        val obj = JSONObject()
        aliases.forEach { (alias, pkg) ->
            if (alias.isNotBlank() && pkg.isNotBlank()) {
                obj.put(alias.trim(), pkg.trim())
            }
        }
        prefs.edit().putString(KEY_CUSTOM_ALIASES, obj.toString()).apply()
    }

    fun loadLogs(): List<OperatorLogEntry> {
        val raw = prefs.getString(KEY_LOGS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    add(
                        OperatorLogEntry(
                            id = item.optLong("id", i.toLong()),
                            timestampMs = item.optLong("ts", 0L),
                            source = item.optString("src", "UI"),
                            rawText = item.optString("raw", ""),
                            intentLabel = item.optString("intent", ""),
                            resultMessage = item.optString("msg", ""),
                            success = item.optBoolean("ok", true)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveLogs(entries: List<OperatorLogEntry>) {
        val array = JSONArray()
        entries.take(MAX_LOGS).forEach { entry ->
            array.put(
                JSONObject().apply {
                    put("id", entry.id)
                    put("ts", entry.timestampMs)
                    put("src", entry.source)
                    put("raw", entry.rawText)
                    put("intent", entry.intentLabel)
                    put("msg", entry.resultMessage)
                    put("ok", entry.success)
                }
            )
        }
        prefs.edit().putString(KEY_LOGS, array.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "ri_voice_operator_prefs"
        private const val KEY_BUBBLE_X = "bubble_x"
        private const val KEY_BUBBLE_Y = "bubble_y"
        private const val KEY_MODEL_DIR = "model_dir"
        private const val KEY_AUTO_INJECT = "auto_inject_dictation"
        private const val KEY_ENGINE_MODE = "stt_engine_mode"
        private const val KEY_SPEECH_LOCALE = "stt_speech_locale"
        private const val KEY_CUSTOM_ALIASES = "custom_aliases_json"
        private const val KEY_LOGS = "operator_logs_json"
        const val MAX_LOGS = 60
    }
}
