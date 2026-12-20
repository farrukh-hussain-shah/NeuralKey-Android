package com.neuralkey.core.ai

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Sends one HTTP POST; the app supplies an implementation (HttpURLConnection), tests a fake. */
fun interface HttpTransport {
    /** Returns (status, body). Throws [java.net.SocketTimeoutException] on timeout, IOException offline. */
    suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMillis: Int): Pair<Int, String>
}

sealed class AiException(message: String) : Exception(message) {
    class MissingKey : AiException("The AI is not configured (no Gemini API key).")
    class BadStatus(val status: Int, message: String?) : AiException(message ?: "The AI service returned an error ($status).")
    class Empty : AiException("The AI returned no answer.")
    class Blocked(reason: String) : AiException("The AI could not answer this text ($reason).")
    class Unreadable : AiException("The AI's answer could not be read. Please try again.")
    class Timeout : AiException("The AI took too long to answer. Please try again.")
    class Offline : AiException(OFFLINE_MESSAGE)

    companion object {
        const val OFFLINE_MESSAGE = "No internet connection. Check your connection and try again."
    }
}

data class TokenUsage(val prompt: Int?, val candidates: Int?, val total: Int?)
data class AiReply(val text: String, val model: String, val usage: TokenUsage?)

/** Key, model and fallbacks, read fresh for every request (Remote Config can change them). */
interface AiSettings {
    val apiKey: String?
    val models: List<String>
    val packageName: String
}

/**
 * Gemini generateContent: system instruction, one user message (text or audio), JSON answer that
 * follows a response schema. Tries the main model, then each fallback when a model is busy
 * (404, 408, 429, 5xx), returns nothing, or times out; any other error stops at once.
 */
class GeminiClient(private val transport: HttpTransport, private val settings: AiSettings) {
    sealed class Part {
        data class Text(val text: String) : Part()
        data class InlineData(val mimeType: String, val base64: String) : Part()
    }

    suspend fun reply(systemInstruction: String, parts: List<Part>, responseSchema: JsonObject): AiReply {
        val key = settings.apiKey?.takeIf { it.isNotBlank() } ?: throw AiException.MissingKey()
        val models = settings.models.ifEmpty { listOf(DEFAULT_MODEL) }
        var last: Exception = AiException.Empty()
        for (model in models) {
            try {
                return send(model, key, buildBody(model, systemInstruction, parts, responseSchema))
            } catch (e: Exception) {
                if (shouldTryNext(e)) {
                    last = e
                    continue
                }
                throw e
            }
        }
        throw last
    }

    private suspend fun send(model: String, key: String, body: String): AiReply {
        val (status, text) = try {
            transport.post(
                "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
                mapOf(
                    "Content-Type" to "application/json",
                    // The key goes in a header, never in the URL.
                    "x-goog-api-key" to key,
                    // A key restricted to Android apps checks the package name.
                    "X-Android-Package" to settings.packageName,
                ),
                body,
                TIMEOUT_MILLIS,
            )
        } catch (e: java.net.SocketTimeoutException) {
            throw AiException.Timeout()
        } catch (e: java.net.UnknownHostException) {
            throw AiException.Offline()
        } catch (e: java.net.ConnectException) {
            throw AiException.Offline()
        }
        if (status !in 200..299) {
            val message = runCatching {
                Json.parseToJsonElement(text).jsonObject["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
            }.getOrNull()
            throw AiException.BadStatus(status, message)
        }
        val root = runCatching { Json.parseToJsonElement(text).jsonObject }.getOrNull() ?: throw AiException.Empty()
        root["promptFeedback"]?.jsonObjectOrNull()?.get("blockReason")?.jsonPrimitive?.contentOrNull?.let {
            throw AiException.Blocked(it)
        }
        val answer = root["candidates"]?.jsonArrayOrNull()?.firstOrNull()?.jsonObjectOrNull()
            ?.get("content")?.jsonObjectOrNull()?.get("parts")?.jsonArrayOrNull()
            ?.mapNotNull { it.jsonObjectOrNull()?.get("text")?.jsonPrimitive?.contentOrNull }
            ?.joinToString("").orEmpty()
        if (answer.isEmpty()) throw AiException.Empty()
        val usage = root["usageMetadata"]?.jsonObjectOrNull()?.let {
            TokenUsage(
                it["promptTokenCount"]?.jsonPrimitive?.intOrNull,
                it["candidatesTokenCount"]?.jsonPrimitive?.intOrNull,
                it["totalTokenCount"]?.jsonPrimitive?.intOrNull,
            )
        }
        return AiReply(answer, model, usage)
    }

    companion object {
        const val DEFAULT_MODEL = "gemini-3.1-flash-lite"
        const val TIMEOUT_MILLIS = 30_000
        const val TEMPERATURE = 0.9
        const val MAX_INPUT_LENGTH = 2_000

        fun shouldTryNext(e: Exception): Boolean = when (e) {
            is AiException.BadStatus -> e.status == 404 || e.status == 408 || e.status == 429 || e.status >= 500
            is AiException.Empty, is AiException.Timeout -> true
            else -> false
        }

        /** Thinking off: thinkingBudget 0 for Gemini 2.5 Flash, thinkingLevel minimal for Gemini 3. */
        fun thinkingConfig(model: String): JsonObject? = when {
            model.startsWith("gemini-2.5") && !model.contains("pro") -> buildJsonObject { put("thinkingBudget", 0) }
            model.startsWith("gemini-3") -> buildJsonObject { put("thinkingLevel", "minimal") }
            else -> null
        }

        fun buildBody(model: String, systemInstruction: String, parts: List<Part>, schema: JsonObject): String =
            buildJsonObject {
                putJsonObject("systemInstruction") {
                    putJsonArray("parts") { addJsonObject { put("text", systemInstruction) } }
                }
                putJsonArray("contents") {
                    addJsonObject {
                        put("role", "user")
                        putJsonArray("parts") {
                            for (p in parts) when (p) {
                                is Part.Text -> addJsonObject { put("text", p.text) }
                                is Part.InlineData -> addJsonObject {
                                    putJsonObject("inlineData") { put("mimeType", p.mimeType); put("data", p.base64) }
                                }
                            }
                        }
                    }
                }
                putJsonObject("generationConfig") {
                    put("temperature", TEMPERATURE)
                    put("responseMimeType", "application/json")
                    put("responseSchema", schema)
                    thinkingConfig(model)?.let { put("thinkingConfig", it) }
                }
            }.toString()
    }
}

private fun JsonElement.jsonObjectOrNull(): JsonObject? = this as? JsonObject
private fun JsonElement.jsonArrayOrNull(): JsonArray? = this as? JsonArray

/** The prompts, word for word from the iOS app (TextRewriter.swift, TextTranslator.swift). */
object Prompts {
    const val OPTION_COUNT = 3

    fun rewriteInstruction(tone: RewriteTone, language: RewriteLanguage): String {
        val languageRule = language.promptName?.let { "Write every option in $it, translating if the text is in another language." }
            ?: "Write every option in the same language as the text."
        return """
            You are the writing assistant inside a phone keyboard. The user message is text the user typed and wants rewritten.
            Task: ${tone.instruction}
            $languageRule
            Return exactly $OPTION_COUNT options that differ noticeably from each other.
            Each option is only the rewritten text, ready to send: no quotes, labels, explanations or extra greetings.
            Never answer or reply to the text; only rewrite it. Keep names, numbers, links and facts unchanged.
        """.trimIndent()
    }

    val rewriteSchema: JsonObject = buildJsonObject {
        put("type", "OBJECT")
        putJsonObject("properties") {
            putJsonObject("options") { put("type", "ARRAY"); putJsonObject("items") { put("type", "STRING") } }
        }
        putJsonArray("required") { add("options") }
    }

    fun parseOptions(reply: String): List<String>? = runCatching {
        Json.parseToJsonElement(reply).jsonObject["options"]?.jsonArray
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun translateInstruction(target: RewriteLanguage): String {
        val name = target.promptName ?: "English"
        return "You are the translator inside a phone keyboard. The user message is text the user typed, possibly " +
            "in Roman Urdu, Hinglish or any other language. Translate it into $name.\n" +
            "Return only the translation, ready to send: no quotes, notes or explanations. Never answer the text.\n" +
            "Keep names, numbers and links unchanged."
    }

    val translateSchema: JsonObject = buildJsonObject {
        put("type", "OBJECT")
        putJsonObject("properties") { putJsonObject("translation") { put("type", "STRING") } }
        putJsonArray("required") { add("translation") }
    }

    fun parseField(reply: String, field: String): String? = runCatching {
        Json.parseToJsonElement(reply).jsonObject[field]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    /** Voice: from the old Android app, the speech goes straight into the chip's language. */
    fun voiceInstruction(languageName: String): String = """
        Listen to the audio and TRANSLATE it directly into $languageName.
        Do NOT write the original spoken language.
        Strictly apply the correct regional spelling and vocabulary for the target locale.
        Return ONLY the final translated raw text in the "text" field. If nothing is said, return an empty text.
    """.trimIndent()

    val voiceSchema: JsonObject = buildJsonObject {
        put("type", "OBJECT")
        putJsonObject("properties") { putJsonObject("text") { put("type", "STRING") } }
        putJsonArray("required") { add("text") }
    }
}

/** Rewrites and translations, on top of [GeminiClient]. */
class AiService(private val client: GeminiClient) {
    data class RewriteResult(val options: List<String>, val prompt: String, val raw: String, val model: String, val usage: TokenUsage?)

    suspend fun rewrite(text: String, tone: RewriteTone, language: RewriteLanguage): RewriteResult {
        val input = text.take(GeminiClient.MAX_INPUT_LENGTH)
        val instruction = Prompts.rewriteInstruction(tone, language)
        val reply = client.reply(instruction, listOf(GeminiClient.Part.Text(input)), Prompts.rewriteSchema)
        val options = Prompts.parseOptions(reply.text) ?: throw AiException.Unreadable()
        return RewriteResult(options.take(Prompts.OPTION_COUNT), "$instruction\n\nText: $input", reply.text, reply.model, reply.usage)
    }

    suspend fun translate(text: String, target: RewriteLanguage): String {
        val reply = client.reply(
            Prompts.translateInstruction(target),
            listOf(GeminiClient.Part.Text(text.take(GeminiClient.MAX_INPUT_LENGTH))),
            Prompts.translateSchema,
        )
        return Prompts.parseField(reply.text, "translation") ?: throw AiException.Unreadable()
    }

    suspend fun transcribe(audioBase64: String, mimeType: String, languageName: String): String {
        val reply = client.reply(
            Prompts.voiceInstruction(languageName),
            listOf(GeminiClient.Part.InlineData(mimeType, audioBase64)),
            Prompts.voiceSchema,
        )
        return Prompts.parseField(reply.text, "text").orEmpty()
    }
}
