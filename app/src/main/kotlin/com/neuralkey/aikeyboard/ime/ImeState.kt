package com.neuralkey.aikeyboard.ime

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.neuralkey.aikeyboard.Graph
import com.neuralkey.core.ai.AiException
import com.neuralkey.core.ai.AiTone
import com.neuralkey.core.ai.GeminiClient
import com.neuralkey.core.ai.RewriteLanguage
import com.neuralkey.core.ai.RewriteTone
import com.neuralkey.core.rules.ClipboardHistory
import com.neuralkey.core.rules.ClipboardItem
import com.neuralkey.core.rules.KeyboardBanner
import com.neuralkey.core.rules.RewriteCost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.add
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put

enum class Panel { NONE, IMPROVE, TRANSLATE, CLIPBOARD, EMOJI, LANGUAGES }

sealed interface Phase {
    object Loading : Phase
    data class Loaded(val options: List<String>) : Phase
    data class Failed(val message: String, val canRetry: Boolean = true) : Phase
}

sealed interface VoiceState {
    object Idle : VoiceState
    data class Recording(val startedAt: Long) : VoiceState
    object Transcribing : VoiceState
}

private fun messageOf(e: Throwable): String = when (e) {
    is AiException.MissingKey -> "AI is getting ready. Open Neural Key once while online, then try again."
    is AiException -> e.message ?: "Something went wrong. Please try again."
    else -> "Something went wrong. Please try again."
}

/** Improve: the field's text rewritten three ways in the chosen tone (iOS ImproveSession). */
class ImproveSession(private val graph: Graph, private val scope: CoroutineScope, private val onEmpty: () -> Unit) {
    var tones by mutableStateOf(listOf<RewriteTone>())
        private set
    var tone by mutableStateOf<RewriteTone>(RewriteTone.Improve)
        private set
    var language by mutableStateOf(graph.prefs.improveLanguage)
        private set
    var phase by mutableStateOf<Phase>(Phase.Loading)
        private set
    var choosingLanguage by mutableStateOf(false)
    private var source = ""
    private var job: Job? = null

    fun start(text: String, initialTone: RewriteTone = RewriteTone.Improve) {
        tones = RewriteTone.available(graph.prefs.selectedTones, graph.prefs.toneUsage)
        tone = tones.firstOrNull { it.id == initialTone.id } ?: RewriteTone.Improve
        language = graph.prefs.improveLanguage
        choosingLanguage = false
        source = text.take(GeminiClient.MAX_INPUT_LENGTH)
        run()
    }

    fun select(t: RewriteTone) { if (t != tone) { tone = t; run() } }

    fun selectLanguage(l: RewriteLanguage) {
        choosingLanguage = false
        if (l == language) return
        language = l
        graph.prefs.improveLanguage = l
        run()
    }

    fun retry() = run()

    private fun run() {
        job?.cancel()
        if (source.isBlank()) { phase = Phase.Failed("Type some text first, then tap Improve.", canRetry = false); return }
        if (!graph.balance.canSpend(RewriteCost.IMPROVE)) { phase = Phase.Failed("No rewrites left.", canRetry = false); onEmpty(); return }
        phase = Phase.Loading
        val requestTone = tone
        val requestLanguage = language
        job = scope.launch {
            try {
                val result = graph.ai.rewrite(source, requestTone, requestLanguage)
                if (result.options.isEmpty()) throw AiException.Empty()
                graph.balance.spend(RewriteCost.IMPROVE)
                if (requestTone is RewriteTone.Tone) graph.prefs.recordToneUse(requestTone.tone.id)
                graph.analytics.log("ai_improve", "tone" to requestTone.id)
                phase = Phase.Loaded(result.options.take(3))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                phase = Phase.Failed(messageOf(e))
            }
        }
    }

    fun cancel() { job?.cancel(); job = null }
}

/** Translate: the field's text in the chosen language, with swap and replace (iOS TranslateSession). */
class TranslateSession(private val graph: Graph, private val scope: CoroutineScope, private val onEmpty: () -> Unit) {
    var original by mutableStateOf("")
        private set
    var translation by mutableStateOf<String?>(null)
        private set
    var language by mutableStateOf(graph.prefs.translateLanguage)
        private set
    var failure by mutableStateOf<Phase.Failed?>(null)
        private set
    var choosingLanguage by mutableStateOf(false)
    private var job: Job? = null

    fun start(text: String) {
        original = text.take(GeminiClient.MAX_INPUT_LENGTH)
        language = graph.prefs.translateLanguage
        choosingLanguage = false
        run()
    }

    fun selectLanguage(l: RewriteLanguage) {
        choosingLanguage = false
        if (l == language) return
        language = l
        graph.prefs.translateLanguage = l
        run()
    }

    /** The translation becomes the text to translate (and the other way round). */
    fun swap() {
        val t = translation ?: return
        translation = original
        original = t
    }

    fun retry() = run()

    private fun run() {
        job?.cancel()
        translation = null
        failure = null
        if (original.isBlank()) { failure = Phase.Failed("Type some text first, then tap Translate.", canRetry = false); return }
        if (!graph.balance.canSpend(RewriteCost.TRANSLATE)) { failure = Phase.Failed("No rewrites left.", canRetry = false); onEmpty(); return }
        val target = language
        val text = original
        job = scope.launch {
            try {
                val result = graph.ai.translate(text, target)
                if (result.isBlank()) throw AiException.Empty()
                graph.balance.spend(RewriteCost.TRANSLATE)
                graph.analytics.log("ai_translate", "language" to target.id)
                translation = result
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                failure = Phase.Failed(messageOf(e))
            }
        }
    }

    fun cancel() { job?.cancel(); job = null }
}

/** Texts copied in other apps, kept for the clipboard panel (never from password or incognito fields). */
class ClipboardStore(private val graph: Graph) {
    private val history = ClipboardHistory(load())
    var items by mutableStateOf(history.visibleItems)
        private set
    var selecting by mutableStateOf(false)
    var selected by mutableStateOf(setOf<String>())
    var confirmClear by mutableStateOf(false)

    private fun load(): List<ClipboardItem> = runCatching {
        Json.parseToJsonElement(graph.prefs.clipboardJson ?: return emptyList()).jsonArray.map {
            val o = it.jsonObject
            ClipboardItem(o["id"]!!.jsonPrimitive.content, o["text"]!!.jsonPrimitive.content, o["at"]!!.jsonPrimitive.long, o["pin"]?.jsonPrimitive?.boolean ?: false)
        }
    }.getOrDefault(emptyList())

    private fun save() {
        items = history.visibleItems
        graph.prefs.clipboardJson = buildJsonArray {
            history.items.forEach { i -> addJsonObject { put("id", i.id); put("text", i.text); put("at", i.copiedAt); put("pin", i.isPinned) } }
        }.toString()
    }

    fun refresh() { if (history.removeExpired()) save() else items = history.visibleItems }
    fun add(text: String) { if (history.add(text)) save() }
    fun togglePin(id: String) { history.togglePin(id); save() }
    fun delete(id: String) { history.delete(id); save() }
    fun clearUnpinned() { history.clearUnpinned(); confirmClear = false; save() }
    fun startSelecting() { selected = items.filter { it.isPinned }.map { it.id }.toSet(); selecting = true }
    fun finishSelecting() { history.setPinned(selected); selecting = false; save() }
    val hasUnpinned get() = history.hasUnpinned

    @Suppress("unused") private fun unused() = buildJsonArray { add("") }
}

/** Everything the keyboard's Compose parts show. */
class ImeUiState {
    var panel by mutableStateOf(Panel.NONE)
    var showRewritesEmpty by mutableStateOf(false)
    var voice by mutableStateOf<VoiceState>(VoiceState.Idle)
    var voiceElapsed by mutableLongStateOf(0L)
    var banner by mutableStateOf<KeyboardBanner?>(null)
    var toast by mutableStateOf<String?>(null)
    var suggestionsHidden by mutableStateOf(false)
    var theme by mutableStateOf(KbTheme.LIGHT)
    var emojiCategory by mutableStateOf(0)
    var selectedTones by mutableStateOf(setOf<AiTone>())
    var languages by mutableStateOf(listOf<com.neuralkey.core.keyboard.KeyboardLanguage>())
}
