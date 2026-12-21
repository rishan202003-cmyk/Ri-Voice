package com.example.stt

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import com.example.data.BubbleVisualState
import com.example.data.OperatorPreferences
import com.example.data.OperatorStateBus

/**
 * Lightweight translucent trampoline Activity that launches the system
 * `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` dialog directly.
 *
 * Used automatically as a bulletproof fallback when a phone's OEM restricts
 * background `SpeechRecognizer` calls from a floating Service, and also
 * available directly from the dashboard as "পপআপ মাইক".
 */
class VoicePromptActivity : ComponentActivity() {

    private var launched = false

    private val speechLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val controller = VoiceCaptureController(this)
        try {
            if (result.resultCode == Activity.RESULT_OK) {
                val spoken = result.data
                    ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                    ?.firstOrNull { it.isNotBlank() }
                    ?.trim()
                    .orEmpty()

                if (spoken.isNotEmpty()) {
                    val outcome = controller.executeTextCommand(spoken, source = "VOICE_POPUP")
                    Toast.makeText(this, outcome.message, Toast.LENGTH_SHORT).show()
                } else {
                    val msg = "কোনো বাংলা কথা পাওয়া যায়নি — আবার বলুন।"
                    OperatorStateBus.setStatusMessage(msg)
                    OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
                }
            } else {
                OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
                OperatorStateBus.setStatusMessage("ভয়েস পপআপ বন্ধ করা হয়েছে।")
            }
        } finally {
            controller.release()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OperatorStateBus.ensureInitialized(this)

        if (savedInstanceState != null || launched) return
        launched = true

        val prefs = OperatorPreferences(this)
        val localeTag = intent?.getStringExtra(EXTRA_LOCALE)?.takeIf { it.isNotBlank() }
            ?: prefs.getSpeechLocale()

        val recognizeIntent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "বাংলায় বলুন… (যেমন: ইউটিউব খোলো)")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        OperatorStateBus.setBubbleState(BubbleVisualState.LISTENING)
        OperatorStateBus.setStatusMessage("সিস্টেম মাইক চালু হয়েছে ($localeTag)…")

        runCatching {
            speechLauncher.launch(recognizeIntent)
        }.onFailure { error ->
            val msg = "এই ফোনে সিস্টেম ভয়েস ডায়ালগ পাওয়া যায়নি: ${error.message ?: "missing speech app"}"
            OperatorStateBus.setBubbleState(BubbleVisualState.IDLE)
            OperatorStateBus.setStatusMessage(msg)
            OperatorStateBus.appendLog("VOICE_POPUP", "", "UNAVAILABLE", msg, false)
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            finish()
        }
    }

    companion object {
        const val EXTRA_LOCALE = "extra_speech_locale"

        fun launch(context: Context, localeTag: String) {
            val intent = Intent(context, VoicePromptActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
                putExtra(EXTRA_LOCALE, localeTag)
            }
            context.startActivity(intent)
        }
    }
}
