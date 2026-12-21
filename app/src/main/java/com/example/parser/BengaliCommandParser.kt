package com.example.parser

enum class ScrollDirection {
    UP,
    DOWN
}

enum class GlobalActionType {
    BACK,
    HOME
}

sealed interface VoiceIntent {
    data class OpenApp(val target: String) : VoiceIntent
    data class ClickTarget(val label: String) : VoiceIntent
    data class Scroll(val direction: ScrollDirection) : VoiceIntent
    data class GlobalAction(val type: GlobalActionType) : VoiceIntent
    data class DictateCopy(val text: String, val preferInject: Boolean = false) : VoiceIntent
}

object BengaliCommandParser {

    private val openAppRegex = Regex(
        pattern = """^(.+?)\s*(?:খোলো|খুলুন|খুলো|খোল|ওপেন\s*করো|ওপেন\s*করুন|ওপেন|চালু\s*করো|চালু\s*করুন|চালু\s*কর|open\s*koro|open)$""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val openAppPrefixRegex = Regex(
        pattern = """^(?:ওপেন\s*করো|ওপেন|খোলো|খুলুন|চালু\s*করো|open)\s+(.+)$""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val clickRegex = Regex(
        pattern = """^(.+?)\s*(?:ক্লিক\s*করো|ক্লিক\s*করুন|ক্লিক\s*কর|ক্লিক|চাপো|চাপুন|চাপ\s*দাও|ট্যাপ\s*করো|ট্যাপ\s*করুন|ট্যাপ|click\s*koro|tap)$""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val dictatePrefixRegex = Regex(
        pattern = """^(?:লিখো|লিখুন|লিখে\s*দাও|টাইপ\s*করো|টাইপ\s*করুন|লিখ)\s+(.+)$""",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val scrollDownPhrases = setOf(
        "নিচে নামো",
        "নিচে যাও",
        "নিচে স্ক্রোল করো",
        "নিচে স্ক্রল করো",
        "স্ক্রোল ডাউন",
        "স্ক্রল ডাউন",
        "স্ক্রোল নিচে",
        "নিচে",
        "scroll down",
        "niche namo"
    )

    private val scrollUpPhrases = setOf(
        "উপরে ওঠো",
        "উপরে উঠো",
        "উপরে যাও",
        "উপরে স্ক্রোল করো",
        "উপরে স্ক্রল করো",
        "স্ক্রোল আপ",
        "স্ক্রল আপ",
        "স্ক্রোল উপরে",
        "উপরে",
        "scroll up",
        "upore otho"
    )

    private val backPhrases = setOf(
        "পেছনে যাও",
        "পিছনে যাও",
        "ব্যাক করো",
        "ব্যাক যাও",
        "ব্যাক",
        "ফিরে যাও",
        "পেছনে",
        "পিছনে",
        "back",
        "go back"
    )

    private val homePhrases = setOf(
        "হোমে যাও",
        "হোম স্ক্রিনে যাও",
        "হোম স্ক্রিন",
        "হোম বাটন",
        "হোম",
        "home",
        "go home"
    )

    private val trailingPunctuationRegex = Regex("""[।!?,;:"'“”‘’.\-–—]+$""")
    private val leadingPunctuationRegex = Regex("""^[।!?,;:"'“”‘’.\-–—]+""")
    private val multiSpaceRegex = Regex("""\s+""")

    fun normalize(raw: String): String {
        return raw
            .replace('\u200C', ' ') // zero-width non-joiner cleanup
            .replace('\u200D', ' ') // zero-width joiner cleanup
            .replace('\u00A0', ' ')
            .replace("ওপেনকরো", "ওপেন করো")
            .replace("চালুকরো", "চালু করো")
            .replace("ক্লিককরো", "ক্লিক করো")
            .replace("ট্যাপকরো", "ট্যাপ করো")
            .replace("টাইপকরো", "টাইপ করো")
            .replace("স্ক্রল", "স্ক্রোল")
            .replace("পিছনে", "পেছনে")
            .replace("খুলো", "খোলো")
            .replace("উঠো", "ওঠো")
            .trim()
            .replace(leadingPunctuationRegex, "")
            .replace(trailingPunctuationRegex, "")
            .replace(multiSpaceRegex, " ")
            .trim()
    }

    fun parse(rawInput: String): VoiceIntent {
        val text = normalize(rawInput)
        if (text.isEmpty()) return VoiceIntent.DictateCopy("")

        val lower = text.lowercase()

        // 1. Explicit dictation prefix: "লিখো ..." or "টাইপ করো ..."
        dictatePrefixRegex.find(text)?.let { match ->
            val payload = normalize(match.groupValues[1])
            if (payload.isNotEmpty()) {
                return VoiceIntent.DictateCopy(text = payload, preferInject = true)
            }
        }

        // 2. Global actions (BACK / HOME)
        if (backPhrases.any { lower == it.lowercase() }) {
            return VoiceIntent.GlobalAction(GlobalActionType.BACK)
        }
        if (homePhrases.any { lower == it.lowercase() }) {
            return VoiceIntent.GlobalAction(GlobalActionType.HOME)
        }

        // 3. Scroll intents
        if (scrollDownPhrases.any { lower == it.lowercase() }) {
            return VoiceIntent.Scroll(ScrollDirection.DOWN)
        }
        if (scrollUpPhrases.any { lower == it.lowercase() }) {
            return VoiceIntent.Scroll(ScrollDirection.UP)
        }

        // 4. OpenApp intents
        openAppRegex.find(text)?.let { match ->
            val target = normalize(match.groupValues[1])
            if (target.isNotEmpty()) {
                return VoiceIntent.OpenApp(target)
            }
        }
        openAppPrefixRegex.find(text)?.let { match ->
            val target = normalize(match.groupValues[1])
            if (target.isNotEmpty()) {
                return VoiceIntent.OpenApp(target)
            }
        }

        // 5. ClickTarget intents
        clickRegex.find(text)?.let { match ->
            val label = normalize(match.groupValues[1])
            if (label.isNotEmpty()) {
                return VoiceIntent.ClickTarget(label)
            }
        }

        // 6. Default: DictateCopy mode for 1-tap copy & optional paste
        return VoiceIntent.DictateCopy(text = text, preferInject = false)
    }

    fun formatIntentLabel(intent: VoiceIntent): String = when (intent) {
        is VoiceIntent.OpenApp -> "OPEN_APP(${intent.target})"
        is VoiceIntent.ClickTarget -> "CLICK(${intent.label})"
        is VoiceIntent.Scroll -> "SCROLL_${intent.direction.name}"
        is VoiceIntent.GlobalAction -> "GLOBAL_${intent.type.name}"
        is VoiceIntent.DictateCopy -> if (intent.preferInject) "DICTATE_PASTE" else "DICTATE_COPY"
    }
}
