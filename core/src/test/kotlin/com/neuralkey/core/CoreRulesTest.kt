package com.neuralkey.core

import com.neuralkey.core.ai.AiException
import com.neuralkey.core.ai.AiService
import com.neuralkey.core.ai.AiSettings
import com.neuralkey.core.ai.AiTone
import com.neuralkey.core.ai.GeminiClient
import com.neuralkey.core.ai.HttpTransport
import com.neuralkey.core.ai.Prompts
import com.neuralkey.core.ai.RewriteLanguage
import com.neuralkey.core.ai.RewriteTone
import com.neuralkey.core.keyboard.KeyboardLanguage
import com.neuralkey.core.rules.ClipboardHistory
import com.neuralkey.core.rules.KeyboardBanner
import com.neuralkey.core.rules.NumberPadCalculator
import com.neuralkey.core.rules.RemoteSettings
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CoreRulesTest {
    // iOS test60NumberPadCalculator
    @Test fun calculator() {
        assertEquals("68", NumberPadCalculator.result("12+56"))
        assertEquals("14", NumberPadCalculator.result("2+3×4"))
        assertEquals("2.5", NumberPadCalculator.result("5÷2"))
        assertEquals("-3", NumberPadCalculator.result("2−5"))
        assertEquals("0.3333333333", NumberPadCalculator.result("1/3"))
        assertNull(NumberPadCalculator.result("5/0"))
        assertNull(NumberPadCalculator.result("42"))
        assertEquals("10", NumberPadCalculator.result("total 4+6"))
    }

    // iOS test23ClipboardFlow / test24
    @Test fun clipboard() {
        var now = 1_000_000L
        val h = ClipboardHistory(emptyList()) { now }
        assertTrue(h.add("hello"))
        assertFalse(h.add("   "))
        h.add("world")
        assertEquals(listOf("world", "hello"), h.items.map { it.text })
        h.add("hello")
        assertEquals(listOf("hello", "world"), h.items.map { it.text })
        h.togglePin(h.items.last().id)
        now += ClipboardHistory.LIFETIME_MILLIS + 1
        h.removeExpired()
        assertEquals(listOf("world"), h.items.map { it.text })
        repeat(50) { h.add("item $it") }
        assertEquals(ClipboardHistory.MAX_UNPINNED, h.items.count { !it.isPinned })
        assertTrue(h.items.any { it.isPinned })
        h.add("x".repeat(6000))
        assertEquals(ClipboardHistory.MAX_LENGTH, h.items.first().text.length)
        h.clearUnpinned()
        assertEquals(1, h.items.size)
    }

    // iOS test31UpdateAndLowRewrites / test34ForceUpdateFirst
    @Test fun banner() {
        assertEquals(KeyboardBanner.Update, KeyboardBanner.resolve(30, true, 20, 21, 5, false))
        assertEquals(KeyboardBanner.LowRewrites(5), KeyboardBanner.resolve(30, false, 20, 21, 5, false))
        assertEquals(KeyboardBanner.Update, KeyboardBanner.resolve(30, false, 20, 21, 50, false))
        assertNull(KeyboardBanner.resolve(20, false, 20, 21, 5, true))
    }

    @Test fun remoteSettings() {
        val d = RemoteSettings()
        assertEquals("gemini-3.1-flash-lite", d.aiModelName)
        assertEquals(listOf("gemini-3.1-flash-lite", "gemini-2.5-flash-lite", "gemini-2.5-flash"), d.aiModels)
        assertEquals(200, d.initialFreeWords)
        assertNull(d.aiApiKey)
        val r = RemoteSettings(mapOf("ai_api_key" to "\"abc\"", "latest_version_code" to "30", "is_force_update" to "true",
            "native_ad" to "old-id", "prediction_versions" to "{\"en\": 2, \"ur\": \"3\"}"))
        assertEquals("abc", r.aiApiKey)
        assertEquals(true to true, r.update(21))
        assertEquals(false to false, r.update(30))
        assertEquals("old-id", r.nativeAdId)
        assertEquals(mapOf("en" to 2, "ur" to 3), r.predictionVersions)
    }

    // iOS test05SettingsAndAITones / test20 / test32HomeTones
    @Test fun tones() {
        assertEquals(33, AiTone.entries.size)
        assertEquals(10, AiTone.DEFAULT_SELECTION.size)
        val available = RewriteTone.available(AiTone.DEFAULT_SELECTION, AiTone.initialUsage())
        assertTrue(available.first() is RewriteTone.Improve)
        assertTrue(RewriteTone.Improve.instruction.isNotBlank())
        assertEquals(18, RewriteLanguage.ALL.size)
    }

    @Test fun prompts() {
        val p = Prompts.rewriteInstruction(RewriteTone.Improve, RewriteLanguage.DETECT)
        assertTrue(p.contains("3") || p.contains("three"))
        assertEquals(listOf("a", "b", "c"), Prompts.parseOptions("{\"options\":[\"a\",\"b\",\"c\"]}"))
        assertNull(Prompts.parseOptions("nope"))
        assertEquals("Hola", Prompts.parseField("{\"translation\":\"Hola\"}", "translation"))
    }

    private class FakeSettings(override val apiKey: String?) : AiSettings {
        override val models = listOf("gemini-3.1-flash-lite", "gemini-2.5-flash-lite")
        override val packageName = "com.neuralkey.aikeyboard"
    }

    private fun answer(text: String) =
        """{"candidates":[{"content":{"parts":[{"text":${kotlinx.serialization.json.JsonPrimitive(text)}}]},"finishReason":"STOP"}]}"""

    @Test fun geminiFallsBackAndSendsKeyInHeader() = runTest {
        val calls = mutableListOf<Pair<String, Map<String, String>>>()
        val transport = HttpTransport { url, headers, body, timeout ->
            calls += url to headers
            assertEquals(GeminiClient.TIMEOUT_MILLIS, timeout)
            assertTrue(body.contains("\"temperature\":0.9"))
            if (url.contains("3.1")) 503 to "{}" else 200 to answer("{\"options\":[\"One\",\"Two\",\"Three\"]}")
        }
        val service = AiService(GeminiClient(transport, FakeSettings("secret")))
        val result = service.rewrite("x".repeat(5000), RewriteTone.Improve, RewriteLanguage.DETECT)
        assertEquals(listOf("One", "Two", "Three"), result.options)
        assertEquals(2, calls.size)
        assertFalse(calls.any { it.first.contains("secret") })
        assertEquals("secret", calls[0].second["x-goog-api-key"])
        assertEquals("gemini-2.5-flash-lite", result.model)
    }

    @Test fun geminiStopsOnBadRequestAndNeedsKey() = runTest {
        var count = 0
        val transport = HttpTransport { _, _, _, _ -> count++; 400 to "{\"error\":{\"message\":\"bad\"}}" }
        try {
            AiService(GeminiClient(transport, FakeSettings("k"))).translate("hi", RewriteLanguage.ENGLISH_US)
            fail()
        } catch (e: AiException.BadStatus) { assertEquals(1, count) }
        try {
            AiService(GeminiClient(transport, FakeSettings(null))).translate("hi", RewriteLanguage.ENGLISH_US)
            fail()
        } catch (_: AiException.MissingKey) {}
    }

    // iOS test37NativeLanguageKeyboards / test42EveryLayoutLightDark
    @Test fun keyboardLanguages() {
        assertEquals(9, KeyboardLanguage.entries.size)
        for (l in KeyboardLanguage.entries) {
            assertEquals(3, l.letterRows.size)
            assertEquals(10, l.digits.size)
            l.letterRows.flatten().forEach { assertTrue(it.isNotEmpty()) }
        }
        assertEquals("Q", KeyboardLanguage.ENGLISH.shifted("q"))
        assertEquals("آ", KeyboardLanguage.URDU.shifted("ا"))
        assertEquals("औ", KeyboardLanguage.HINDI.shifted("ौ"))
        assertTrue(KeyboardLanguage.ARABIC.isRightToLeft)
        assertFalse(KeyboardLanguage.ARABIC.hasShiftKey)
        assertEquals(KeyboardLanguage.URDU, KeyboardLanguage.fromCode("ur-PK"))
        assertNull(KeyboardLanguage.GERMAN.packLocale)
    }
}
