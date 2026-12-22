package com.example

import com.example.parser.BengaliCommandParser
import com.example.parser.GlobalActionType
import com.example.parser.ScrollDirection
import com.example.parser.VoiceIntent
import com.example.stt.EngineReadiness
import com.example.stt.SherpaOnnxEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

class BengaliCommandParserTest {

    @Test
    fun `parses open app commands in Bengali and English`() {
        assertEquals(VoiceIntent.OpenApp("ইউটিউব"), BengaliCommandParser.parse("ইউটিউব খোলো।"))
        assertEquals(VoiceIntent.OpenApp("হোয়াটসঅ্যাপ"), BengaliCommandParser.parse("হোয়াটসঅ্যাপ ওপেনকরো"))
        assertEquals(VoiceIntent.OpenApp("ক্রোম"), BengaliCommandParser.parse("ক্রোম চালু করো"))
        assertEquals(VoiceIntent.OpenApp("camera"), BengaliCommandParser.parse("open camera"))
    }

    @Test
    fun `parses click scroll and global actions`() {
        assertEquals(VoiceIntent.ClickTarget("সাবমিট"), BengaliCommandParser.parse("সাবমিট ক্লিক করো"))
        assertEquals(VoiceIntent.ClickTarget("সেভ"), BengaliCommandParser.parse("সেভ ট্যাপ করো"))
        assertEquals(VoiceIntent.Scroll(ScrollDirection.DOWN), BengaliCommandParser.parse("নিচে নামো"))
        assertEquals(VoiceIntent.Scroll(ScrollDirection.UP), BengaliCommandParser.parse("স্ক্রল আপ"))
        assertEquals(VoiceIntent.GlobalAction(GlobalActionType.BACK), BengaliCommandParser.parse("পিছনে যাও"))
        assertEquals(VoiceIntent.GlobalAction(GlobalActionType.HOME), BengaliCommandParser.parse("হোমে যাও"))
    }

    @Test
    fun `parses dictation copy and explicit write prefix`() {
        val defaultDictation = BengaliCommandParser.parse("আজকের মিটিং বিকাল চারটায়")
        assertEquals(VoiceIntent.DictateCopy("আজকের মিটিং বিকাল চারটায়", preferInject = false), defaultDictation)

        val injectDictation = BengaliCommandParser.parse("লিখো আমি এখন বাসায় যাচ্ছি")
        assertEquals(VoiceIntent.DictateCopy("আমি এখন বাসায় যাচ্ছি", preferInject = true), injectDictation)
    }

    @Test
    fun `sherpa engine reports missing files honestly and detects bundled streaming metadata`() {
        val tempDir = createTempDirectory("ri_model_test").toFile()
        try {
            val engine = SherpaOnnxEngine()
            val missingInspection = engine.inspectModelDir(tempDir.absolutePath)
            assertEquals(EngineReadiness.MISSING_MODEL_FILES, missingInspection.readiness)
            assertFalse(engine.initialize(tempDir.absolutePath))

            val pcm = ShortArray(1600) { 120 }
            val result = engine.transcribePcm(pcm)
            assertFalse(result.success)
            assertTrue(result.text.isEmpty())

            // Zero-byte placeholders must never be reported as a valid model.
            File(tempDir, "tokens.txt").writeText("")
            File(tempDir, "model.int8.onnx").writeBytes(byteArrayOf())
            assertEquals(
                EngineReadiness.MISSING_MODEL_FILES,
                engine.inspectModelDir(tempDir.absolutePath).readiness
            )

            File(tempDir, "tokens.txt").writeText("a 0\n")
            File(tempDir, "encoder.onnx").writeBytes(byteArrayOf(1, 2, 3))
            File(tempDir, "decoder.onnx").writeBytes(byteArrayOf(1, 2, 3))
            File(tempDir, "joiner.onnx").writeBytes(byteArrayOf(1, 2, 3))
            File(tempDir, "model.json").writeText("{\"architecture\":\"streaming_transducer\"}")
            val inspection = engine.inspectModelDir(tempDir.absolutePath)
            assertTrue(inspection.architecture.startsWith("Streaming"))
            assertTrue(inspection.tokensPath?.endsWith("tokens.txt") == true)
            if (inspection.nativeLibraryAvailable) {
                assertEquals(EngineReadiness.READY, inspection.readiness)
            } else {
                assertEquals(EngineReadiness.AWAITING_SHERPA_AAR, inspection.readiness)
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
