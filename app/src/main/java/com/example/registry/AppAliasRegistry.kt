package com.example.registry

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.example.data.OperatorPreferences
import com.example.parser.BengaliCommandParser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)

data class AliasEntry(
    val alias: String,
    val packageName: String,
    val isCustom: Boolean
)

class AppAliasRegistry(private val context: Context) {

    private val prefs = OperatorPreferences(context)
    private val defaultAliases: Map<String, String> = linkedMapOf(
        "হোয়াটসঅ্যাপ" to "com.whatsapp",
        "হোয়াটস অ্যাপ" to "com.whatsapp",
        "হোয়াটসএপ" to "com.whatsapp",
        "whatsapp" to "com.whatsapp",
        "ইউটিউব" to "com.google.android.youtube",
        "ইউটিউভ" to "com.google.android.youtube",
        "youtube" to "com.google.android.youtube",
        "ক্রোম" to "com.android.chrome",
        "ক্রম" to "com.android.chrome",
        "ব্রাউজার" to "com.android.chrome",
        "chrome" to "com.android.chrome",
        "ক্যামেরা" to "com.android.camera",
        "কেমেরা" to "com.android.camera",
        "camera" to "com.android.camera",
        "সেটিংস" to "com.android.settings",
        "সেটিং" to "com.android.settings",
        "settings" to "com.android.settings",
        "ফাইলস" to "com.google.android.apps.nbu.files",
        "ফাইল" to "com.android.documentsui",
        "files" to "com.google.android.apps.nbu.files",
        "ফোন" to "com.google.android.dialer",
        "ডায়ালার" to "com.google.android.dialer",
        "phone" to "com.google.android.dialer",
        "মেসেজ" to "com.google.android.apps.messaging",
        "এসএমএস" to "com.google.android.apps.messaging",
        "messages" to "com.google.android.apps.messaging",
        "ম্যাপস" to "com.google.android.apps.maps",
        "ম্যাপ" to "com.google.android.apps.maps",
        "maps" to "com.google.android.apps.maps",
        "ক্যালকুলেটর" to "com.google.android.calculator",
        "calculator" to "com.google.android.calculator",
        "ঘড়ি" to "com.google.android.deskclock",
        "অ্যালার্ম" to "com.google.android.deskclock",
        "clock" to "com.google.android.deskclock",
        "ফেসবুক" to "com.facebook.katana",
        "facebook" to "com.facebook.katana",
        "টেলিগ্রাম" to "org.telegram.messenger",
        "telegram" to "org.telegram.messenger",
        "গ্যালারি" to "com.google.android.apps.photos",
        "ফটো" to "com.google.android.apps.photos",
        "gallery" to "com.google.android.apps.photos",
        "প্লে স্টোর" to "com.android.vending",
        "play store" to "com.android.vending",
        "ক্যালেন্ডার" to "com.google.android.calendar",
        "calendar" to "com.google.android.calendar"
    )

    private val _aliases = MutableStateFlow<List<AliasEntry>>(emptyList())
    val aliases: StateFlow<List<AliasEntry>> = _aliases.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    init {
        refresh()
    }

    fun refresh() {
        val custom = prefs.loadCustomAliases()
        val combined = mutableListOf<AliasEntry>()

        custom.forEach { (alias, pkg) ->
            combined.add(AliasEntry(alias = alias, packageName = pkg, isCustom = true))
        }
        defaultAliases.forEach { (alias, pkg) ->
            if (custom.keys.none { normalizeKey(it) == normalizeKey(alias) }) {
                combined.add(AliasEntry(alias = alias, packageName = pkg, isCustom = false))
            }
        }
        _aliases.value = combined
        _installedApps.value = scanInstalledLauncherApps()
    }

    fun saveCustomAlias(alias: String, packageName: String) {
        val cleanAlias = BengaliCommandParser.normalize(alias)
        val cleanPkg = packageName.trim()
        if (cleanAlias.isEmpty() || cleanPkg.isEmpty()) return

        val updated = prefs.loadCustomAliases().toMutableMap()
        updated[cleanAlias] = cleanPkg
        prefs.saveCustomAliases(updated)
        refresh()
    }

    fun removeCustomAlias(alias: String) {
        val updated = prefs.loadCustomAliases().toMutableMap()
        val matchingKey = updated.keys.firstOrNull { normalizeKey(it) == normalizeKey(alias) }
        if (matchingKey != null) {
            updated.remove(matchingKey)
            prefs.saveCustomAliases(updated)
            refresh()
        }
    }

    fun resolvePackage(targetRaw: String): String? {
        val key = normalizeKey(targetRaw)
        if (key.isEmpty()) return null

        val pm = context.packageManager
        val custom = prefs.loadCustomAliases()
        val apps = _installedApps.value.ifEmpty { scanInstalledLauncherApps() }

        fun isLaunchable(pkg: String): Boolean = pm.getLaunchIntentForPackage(pkg) != null

        // 1. Exact custom alias
        custom.entries.firstOrNull { normalizeKey(it.key) == key && isLaunchable(it.value) }?.let { return it.value }
        // 2. Exact default alias (only if actually installed on this phone!)
        defaultAliases.entries.firstOrNull { normalizeKey(it.key) == key && isLaunchable(it.value) }?.let { return it.value }
        // 3. Exact installed app label
        apps.firstOrNull { normalizeKey(it.label) == key }?.let { return it.packageName }
        // 4. Partial match in custom/default aliases
        custom.entries.firstOrNull {
            val k = normalizeKey(it.key)
            (k.contains(key) || key.contains(k)) && isLaunchable(it.value)
        }?.let { return it.value }
        defaultAliases.entries.firstOrNull {
            val k = normalizeKey(it.key)
            (k.contains(key) || key.contains(k)) && isLaunchable(it.value)
        }?.let { return it.value }
        // 5. Partial match in installed launcher app labels or package names
        apps.firstOrNull {
            val labelKey = normalizeKey(it.label)
            labelKey.contains(key) || key.contains(labelKey) || it.packageName.lowercase().contains(key)
        }?.let { return it.packageName }

        // 6. OEM package keyword fallbacks (Samsung/Xiaomi/Pixel/OnePlus)
        val keywordFallback: List<String> = when {
            key.contains("ক্যামেরা") || key.contains("কেমেরা") || key.contains("camera") -> listOf("camera")
            key.contains("গ্যালারি") || key.contains("ফটো") || key.contains("gallery") -> listOf("gallery", "photos")
            key.contains("ফাইল") || key.contains("file") -> listOf("files", "documentsui", "myfiles")
            key.contains("ফোন") || key.contains("ডায়ালার") || key.contains("phone") -> listOf("dialer", "telecom", "incallui")
            key.contains("মেসেজ") || key.contains("এসএমএস") || key.contains("message") -> listOf("messaging", "mms")
            key.contains("ঘড়ি") || key.contains("অ্যালার্ম") || key.contains("clock") -> listOf("deskclock", "clock")
            key.contains("ক্যালকুলেটর") || key.contains("calc") -> listOf("calculator")
            key.contains("ক্যালেন্ডার") || key.contains("calendar") -> listOf("calendar")
            else -> emptyList()
        }
        keywordFallback.forEach { kw ->
            apps.firstOrNull {
                it.packageName.contains(kw, ignoreCase = true) ||
                    it.label.contains(kw, ignoreCase = true)
            }?.let { return it.packageName }
        }

        // Return unlaunchable custom/default alias only as diagnostic fallback
        custom.entries.firstOrNull { normalizeKey(it.key) == key }?.let { return it.value }
        defaultAliases.entries.firstOrNull { normalizeKey(it.key) == key }?.let { return it.value }

        return null
    }

    fun launchApp(target: String): Pair<Boolean, String> {
        val pkg = resolvePackage(target)
            ?: return false to "'$target' অ্যাপটি খুঁজে পাওয়া যায়নি। Aliases ট্যাবে যোগ করুন।"

        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(pkg)
            ?: return false to "অ্যাপটি ফোনে ইনস্টল করা নেই ($pkg)।"

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            true to "খুলেছি: $target ($pkg)"
        } catch (t: Throwable) {
            false to "চালু করা যায়নি ($pkg): ${t.message ?: "unknown error"}"
        }
    }

    private fun scanInstalledLauncherApps(): List<InstalledAppInfo> {
        return runCatching {
            val pm = context.packageManager
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            resolved
                .map { info ->
                    InstalledAppInfo(
                        label = info.loadLabel(pm)?.toString()?.trim().orEmpty(),
                        packageName = info.activityInfo.packageName
                    )
                }
                .filter { it.label.isNotBlank() && it.packageName != context.packageName }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase() }
        }.getOrDefault(emptyList())
    }

    private fun normalizeKey(raw: String): String =
        BengaliCommandParser.normalize(raw).lowercase()
}
