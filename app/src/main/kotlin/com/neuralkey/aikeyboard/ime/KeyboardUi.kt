package com.neuralkey.aikeyboard.ime

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neuralkey.aikeyboard.R
import com.neuralkey.aikeyboard.data.Emoji
import com.neuralkey.aikeyboard.data.EmojiCatalog
import com.neuralkey.aikeyboard.data.EmojiCategory
import com.neuralkey.aikeyboard.ui.AppLanguage
import com.neuralkey.aikeyboard.ui.toneIcon
import com.neuralkey.core.ai.RewriteLanguage
import com.neuralkey.core.ai.RewriteTone
import com.neuralkey.core.keyboard.KeyboardLanguage
import com.neuralkey.core.prediction.Suggestion
import com.neuralkey.core.rules.KeyboardBanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Design points to dp for the Compose parts; [factor] comes from [KeyboardMetrics], as for the keys. */
class KbScale(val factor: Float) {
    fun dp(v: Float): Dp = (v * factor).dp
    fun sp(v: Float): TextUnit = (v * factor).sp
}

val LocalKb = staticCompositionLocalOf { KbTheme.LIGHT }
val LocalKbScale = staticCompositionLocalOf { KbScale(1f) }

@Composable private fun k(v: Float): Dp = LocalKbScale.current.dp(v)
@Composable private fun ks(v: Float): TextUnit = LocalKbScale.current.sp(v)
@Composable private fun style(size: Float, weight: FontWeight = FontWeight.Normal) = TextStyle(fontFamily = keyFamily, fontSize = ks(size), fontWeight = weight, lineHeight = ks(size * 1.25f))

/** The same typeface as on the keys. */
private val keyFamily by lazy { androidx.compose.ui.text.font.FontFamily(KeyFonts.regular) }

/** What the Compose parts of the keyboard can ask for. */
interface ImeActions {
    fun improve()
    fun translate()
    fun voice()
    fun clipboard()
    fun settings()
    fun closePanel()
    fun pick(s: Suggestion)
    fun hideSuggestions()
    fun bannerAction()
    fun applyText(text: String)
    fun copy(text: String)
    fun insert(text: String)
    fun backspace()
    fun switchLanguage(l: KeyboardLanguage)
    fun addLanguages()
    fun addTone()
    fun getMoreRewrites()
    fun dismissRewritesEmpty()
    fun stopVoice(send: Boolean)
    fun haptic()
}

@Composable
fun KbTheming(theme: KbTheme, unitDp: Float, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    CompositionLocalProvider(
        LocalKb provides theme,
        LocalKbScale provides KbScale(unitDp),
        // The keyboard has a fixed height: the phone's large-font setting must not push its text out.
        androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(density.density, 1f),
        content = content,
    )
}

// ---------- Small parts ----------

@Composable
private fun Modifier.press(onClick: () -> Unit, onLongClick: (() -> Unit)? = null, label: String? = null): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    return this
        .alpha(if (pressed) 0.6f else 1f)
        .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier)
        .combinedClickable(interactionSource = source, indication = null, onLongClick = onLongClick, onClick = onClick)
}

@Composable
private fun Glass(shape: Shape, modifier: Modifier = Modifier, fill: Color? = null, content: @Composable () -> Unit) {
    val t = LocalKb.current
    Box(
        modifier.clip(shape).background(fill ?: t.glass),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun Icon(res: Int, size: Dp, tint: Color, modifier: Modifier = Modifier) {
    Image(painterResource(res), null, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

@Composable
private fun CircleButton(icon: Int, label: String, iconSize: Float = 18f, diameter: Float = 36f, accent: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    val t = LocalKb.current
    Glass(CircleShape, Modifier.size(k(diameter)).press(onClick, onLongClick, label), fill = if (accent) t.accentC else null) {
        Icon(icon, k(iconSize), if (accent) Color.White else t.toolbarIcon)
    }
}

// ---------- Top strip: toolbar, suggestions, voice bar ----------

@Composable
fun TopStrip(controller: KeyboardController, ui: ImeUiState, actions: ImeActions) {
    val t = LocalKb.current
    Box(Modifier.fillMaxSize().background(t.panelC)) {
        val voice = ui.voice
        val showSuggestions = controller.isTyping && !ui.suggestionsHidden && controller.strip.slots.any { it != null }
        AnimatedContent(
            targetState = when { voice != VoiceState.Idle -> 2; showSuggestions -> 1; else -> 0 },
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(120)) },
            label = "strip",
        ) { mode ->
            when (mode) {
                2 -> VoiceBar(ui, actions)
                1 -> SuggestionRow(controller, actions)
                else -> Toolbar(ui, actions)
            }
        }
        ui.toast?.let { Toast(it, Modifier.align(Alignment.Center)) }
    }
}

/** One of Gboard's toolbar chips. */
@Composable
private fun ToolChip(icon: Int, label: String, modifier: Modifier, onClick: () -> Unit) {
    val t = LocalKb.current
    Box(modifier.height(32.dp).clip(RoundedCornerShape(12.dp)).background(t.chip).press(onClick, label = label), contentAlignment = Alignment.Center) {
        Icon(icon, 22.dp, t.toolbarIcon)
    }
}

/** Gboard's toolbar: chips of one height with 6 dp between them, and a bare microphone at the end. */
@Composable
private fun Toolbar(ui: ImeUiState, actions: ImeActions) {
    val t = LocalKb.current
    Row(Modifier.fillMaxSize().padding(start = 5.dp, end = 3.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            Modifier.height(32.dp).clip(RoundedCornerShape(12.dp)).background(t.accentC).press(actions::improve, label = "Improve").padding(horizontal = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(R.drawable.kb_improve, 18.dp, Color.White)
            Spacer(Modifier.width(6.dp))
            Text("Improve", style = TextStyle(fontFamily = keyFamily, fontSize = 15.sp, fontWeight = FontWeight.Medium), color = Color.White, maxLines = 1)
        }
        ToolChip(R.drawable.kb_g_translate, "Translate", Modifier.weight(1f), actions::translate)
        ToolChip(R.drawable.kb_g_clipboard, "Clipboard", Modifier.weight(1f), actions::clipboard)
        ToolChip(R.drawable.kb_g_settings, "Settings", Modifier.weight(1f), actions::settings)
        AnimatedVisibility(ui.banner != null, enter = scaleIn(initialScale = 0.85f) + fadeIn(), exit = scaleOut(targetScale = 0.85f) + fadeOut()) {
            ui.banner?.let { NoticeChip(it, actions::bannerAction) }
        }
        Box(Modifier.width(40.dp).fillMaxHeight().press(actions::voice, label = "Voice typing"), contentAlignment = Alignment.Center) {
            Icon(R.drawable.kb_g_mic, 24.dp, Color(t.label))
        }
    }
}

@Composable
private fun NoticeChip(banner: KeyboardBanner, onClick: () -> Unit) {
    val t = LocalKb.current
    val (tint, fill, title) = when (banner) {
        KeyboardBanner.Update -> Triple(t.update, t.accentC, "Update")
        is KeyboardBanner.LowRewrites -> Triple(t.refill, t.refill, "Refill")
    }
    val label = when (banner) {
        KeyboardBanner.Update -> "New update available. Update"
        is KeyboardBanner.LowRewrites -> if (banner.left <= 0) "No more rewrites left. Refill" else "You have ${banner.left} rewrites left. Refill"
    }
    Glass(CircleShape, Modifier.height(k(36f)).press(onClick, label = label)) {
        Row(Modifier.padding(start = k(9f), end = k(5f)), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (banner is KeyboardBanner.Update) R.drawable.icon_arrow_right else R.drawable.kb_bolt, k(14f), tint)
            if (banner is KeyboardBanner.LowRewrites) {
                Spacer(Modifier.width(k(5f)))
                Text("${banner.left}", style = style(14f, FontWeight.SemiBold), color = t.glassText)
            }
            Spacer(Modifier.width(k(5f)))
            Box(Modifier.height(k(26f)).clip(CircleShape).background(fill).padding(horizontal = k(8f)), contentAlignment = Alignment.Center) {
                Text(title, style = style(12f, FontWeight.SemiBold), color = Color.White, maxLines = 1)
            }
        }
    }
}

/** Gboard's suggestions: the round toolbar button, three words with thin lines between them, and Improve at the end. */
@Composable
private fun SuggestionRow(controller: KeyboardController, actions: ImeActions) {
    val t = LocalKb.current
    Row(Modifier.fillMaxSize().padding(horizontal = 5.7.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(t.chip).press(actions::hideSuggestions, label = "Show toolbar"), contentAlignment = Alignment.Center) {
            Icon(R.drawable.kb_g_apps, 22.dp, t.toolbarIcon)
        }
        Row(Modifier.weight(1f).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            controller.strip.slots.forEachIndexed { i, s ->
                if (i > 0) Box(Modifier.width(1.dp).height(23.dp).background(t.divider))
                val source = remember { MutableInteractionSource() }
                val pressed by source.collectIsPressedAsState()
                Box(
                    Modifier.weight(1f).fillMaxHeight().padding(vertical = 5.dp, horizontal = 3.dp).clip(RoundedCornerShape(12.dp))
                        .background(if (pressed && s != null) t.suggestionPressed else Color.Transparent)
                        .then(if (s != null) Modifier.semantics { contentDescription = "suggestion ${s.text}" } else Modifier)
                        .clickable(source, null, enabled = s != null) { s?.let(actions::pick) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (s != null) {
                        // Only a word that space is about to put in stands out.
                        val replaces = s.kind == Suggestion.Kind.CORRECTION && controller.strip.autocorrection == s.text
                        Text(
                            s.displayText, style = TextStyle(fontFamily = keyFamily, fontSize = 18.sp, fontWeight = if (replaces) FontWeight.SemiBold else FontWeight.Normal),
                            color = t.glassText, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        Box(Modifier.size(34.dp).clip(CircleShape).background(t.accentC).press(actions::improve, label = "Improve"), contentAlignment = Alignment.Center) {
            Icon(R.drawable.kb_improve, 18.dp, Color.White)
        }
    }
}

@Composable
private fun VoiceBar(ui: ImeUiState, actions: ImeActions) {
    val t = LocalKb.current
    val pulse = rememberInfiniteTransition(label = "pulse")
    val a by pulse.animateFloat(0.35f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "a")
    Row(Modifier.fillMaxSize().padding(horizontal = k(8f)), verticalAlignment = Alignment.CenterVertically) {
        CircleButton(R.drawable.kb_close, "Cancel voice typing", 14f, onClick = { actions.stopVoice(false) })
        Glass(CircleShape, Modifier.weight(1f).height(k(36f)).padding(horizontal = k(8f))) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (ui.voice is VoiceState.Recording) {
                    Box(Modifier.size(k(9f)).alpha(a).clip(CircleShape).background(t.danger))
                    Spacer(Modifier.width(k(8f)))
                    val s = ui.voiceElapsed / 1000
                    Text("Listening…  %d:%02d".format(s / 60, s % 60), style = style(14f, FontWeight.Medium), color = t.glassText)
                } else {
                    Text("Transcribing…", style = style(14f, FontWeight.Medium), color = t.glassText.copy(alpha = a))
                }
            }
        }
        CircleButton(R.drawable.kb_checkmark, "Done", 16f, accent = true, onClick = { actions.stopVoice(true) })
    }
}

@Composable
private fun Toast(text: String, modifier: Modifier) {
    val t = LocalKb.current
    Box(modifier.clip(CircleShape).background(t.menu).padding(horizontal = k(14f), vertical = k(7f))) {
        Text(text, style = style(13f, FontWeight.Medium), color = t.glassText)
    }
}

// ---------- Panels ----------

@Composable
fun PanelHost(controller: KeyboardController, ui: ImeUiState, improve: ImproveSession, translate: TranslateSession, clipboard: ClipboardStore, prefsLanguages: List<KeyboardLanguage>, actions: ImeActions) {
    val t = LocalKb.current
    Box(Modifier.fillMaxSize()) {
        if (ui.panel != Panel.NONE) {
            Box(Modifier.fillMaxSize().background(t.panelC).clickable(remember { MutableInteractionSource() }, null) {}) {
                when (ui.panel) {
                    Panel.IMPROVE -> ImprovePanel(improve, actions)
                    Panel.TRANSLATE -> TranslatePanel(translate, actions)
                    Panel.CLIPBOARD -> ClipboardPanel(clipboard, actions)
                    Panel.EMOJI -> EmojiPanel(ui, controller, actions)
                    Panel.LANGUAGES -> KeyboardLanguagesPanel(prefsLanguages, controller.language, actions)
                    Panel.NONE -> {}
                }
                ui.toast?.let { Toast(it, Modifier.align(Alignment.TopCenter).padding(top = k(8f))) }
            }
        }
        if (ui.showRewritesEmpty) RewritesEmptyDialog(actions)
    }
}

@Composable
private fun PanelHeader(title: String, languageName: String?, onBack: () -> Unit, onLanguage: (() -> Unit)?) {
    val t = LocalKb.current
    Row(Modifier.fillMaxWidth().padding(start = k(6f), end = k(10f), top = k(8f)), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(k(36f)).press(onBack, label = "Back"), contentAlignment = Alignment.Center) { Icon(R.drawable.kb_back, k(19f), t.glassText) }
        Spacer(Modifier.width(k(4f)))
        Text(title, style = style(17f, FontWeight.SemiBold), color = t.glassText, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (languageName != null && onLanguage != null) {
            Glass(CircleShape, Modifier.height(k(34f)).press(onLanguage, label = "Language $languageName")) {
                Row(Modifier.padding(horizontal = k(11f)), verticalAlignment = Alignment.CenterVertically) {
                    Icon(R.drawable.kb_language, k(17f), t.glassMutedIcon)
                    Spacer(Modifier.width(k(6f)))
                    Text(languageName, style = style(14f, FontWeight.Medium), color = t.glassText, maxLines = 1)
                    Spacer(Modifier.width(k(4f)))
                    Icon(R.drawable.kb_up_down, k(14f), t.glassMutedIcon)
                }
            }
        }
    }
}

private val cardShape @Composable get() = RoundedCornerShape(k(14f))

@Composable
private fun Shimmer(height: Float) {
    val t = LocalKb.current
    val transition = rememberInfiniteTransition(label = "shimmer")
    val x by transition.animateFloat(-1f, 2f, infiniteRepeatable(tween(1200, easing = LinearEasing)), label = "x")
    Box(
        Modifier.fillMaxWidth().height(k(height)).clip(cardShape).background(t.glass).drawWithContent {
            drawContent()
            val w = size.width
            drawRect(Brush.linearGradient(listOf(Color.Transparent, t.shimmer, Color.Transparent), Offset(w * x - w * 0.4f, 0f), Offset(w * x, size.height)))
        },
    )
}

@Composable
private fun MessageCard(message: String, canRetry: Boolean, onRetry: () -> Unit) {
    val t = LocalKb.current
    Glass(cardShape, Modifier.fillMaxWidth()) {
        Column(Modifier.padding(k(14f)), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, style = style(14f), color = t.glassText, textAlign = TextAlign.Center)
            if (canRetry) {
                Spacer(Modifier.height(k(10f)))
                Box(Modifier.height(k(32f)).clip(CircleShape).background(t.accentC).press(onRetry, label = "Try Again").padding(horizontal = k(16f)), contentAlignment = Alignment.Center) {
                    Text("Try Again", style = style(14f, FontWeight.SemiBold), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun LanguageList(selected: RewriteLanguage, includeDetect: Boolean, onSelect: (RewriteLanguage) -> Unit) {
    val t = LocalKb.current
    val list = RewriteLanguage.ALL.filter { includeDetect || !it.isDetect }
    val state = rememberLazyListState(list.indexOf(selected).coerceAtLeast(0))
    LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(horizontal = k(8f), vertical = k(6f))) {
        items(list, key = { it.id }) { l ->
            Row(
                Modifier.fillMaxWidth().height(k(44f)).clip(RoundedCornerShape(k(10f)))
                    .background(if (l == selected) t.accentSoft else Color.Transparent).press({ onSelect(l) }, label = l.name).padding(horizontal = k(12f)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(l.name, style = style(15f, if (l == selected) FontWeight.SemiBold else FontWeight.Normal), color = t.glassText, modifier = Modifier.weight(1f))
                if (l == selected) Icon(R.drawable.kb_checkmark, k(16f), t.accentC)
            }
        }
    }
}

@Composable
private fun ImprovePanel(s: ImproveSession, actions: ImeActions) {
    val t = LocalKb.current
    Column(Modifier.fillMaxSize()) {
        PanelHeader(if (s.choosingLanguage) "Language" else s.tone.title, s.language.shortName, onBack = { if (s.choosingLanguage) s.choosingLanguage = false else actions.closePanel() }) {
            s.choosingLanguage = !s.choosingLanguage
        }
        if (s.choosingLanguage) { LanguageList(s.language, includeDetect = true, onSelect = s::selectLanguage); return@Column }
        val rowState = rememberLazyListState()
        LaunchedEffect(s.tone) { val i = s.tones.indexOf(s.tone); if (i >= 0) rowState.animateScrollToItem(maxOf(0, i - 1)) }
        LazyRow(Modifier.fillMaxWidth().padding(top = k(12f)).height(k(34f)), state = rowState, contentPadding = PaddingValues(horizontal = k(8f)),
            horizontalArrangement = Arrangement.spacedBy(k(8f))) {
            items(s.tones, key = { it.id }) { tone -> ToneChip(tone, tone == s.tone) { s.select(tone) } }
            item(key = "add") { AddToneChip(actions::addTone) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = k(8f)).padding(top = k(10f), bottom = k(6f)),
            verticalArrangement = Arrangement.spacedBy(k(6f))) {
            when (val p = s.phase) {
                Phase.Loading -> repeat(3) { Shimmer(54f) }
                is Phase.Loaded -> p.options.forEachIndexed { i, option -> OptionCard(i + 1, option, { actions.applyText(option) }, { actions.copy(option) }) }
                is Phase.Failed -> MessageCard(p.message, p.canRetry, s::retry)
            }
        }
        @Suppress("UNUSED_EXPRESSION") t
    }
}

@Composable
private fun ToneChip(tone: RewriteTone, selected: Boolean, onClick: () -> Unit) {
    val t = LocalKb.current
    val icon = when (tone) {
        RewriteTone.Improve -> R.drawable.kb_improve
        RewriteTone.Rephrase -> R.drawable.kb_sparkle
        is RewriteTone.Tone -> toneIcon(tone.tone.id)
    }
    Glass(CircleShape, Modifier.height(k(34f)).press(onClick, label = tone.title), fill = if (selected) t.accentC else null) {
        Row(Modifier.padding(horizontal = k(11f)), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, k(16f), if (selected) Color.White else t.glassMutedIcon)
            Spacer(Modifier.width(k(6f)))
            Text(tone.title, style = style(14f, FontWeight.Medium), color = if (selected) Color.White else t.glassText, maxLines = 1)
        }
    }
}

@Composable
private fun AddToneChip(onClick: () -> Unit) {
    val t = LocalKb.current
    Glass(CircleShape, Modifier.height(k(34f)).press(onClick, label = "Add Tone")) {
        Row(Modifier.padding(horizontal = k(11f)), verticalAlignment = Alignment.CenterVertically) {
            Icon(R.drawable.kb_plus, k(16f), t.glassMutedIcon)
            Spacer(Modifier.width(k(6f)))
            Text("Add Tone", style = style(14f, FontWeight.Medium), color = t.glassText, maxLines = 1)
        }
    }
}

@Composable
private fun OptionCard(number: Int, text: String, onApply: () -> Unit, onCopy: () -> Unit) {
    val t = LocalKb.current
    Glass(cardShape, Modifier.fillMaxWidth().heightIn(min = k(54f))) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).press(onApply, label = "Option $number: $text").padding(start = k(14f), top = k(10f), bottom = k(8f), end = k(6f))) {
                Text("Option $number", style = style(12f, FontWeight.Medium), color = t.glassSecondary)
                Spacer(Modifier.height(k(2f)))
                Text(text, style = style(15f), color = t.glassText, maxLines = 4, overflow = TextOverflow.Ellipsis)
            }
            Box(Modifier.size(k(40f)).press(onCopy, label = "Copy option $number"), contentAlignment = Alignment.Center) { Icon(R.drawable.kb_copy, k(18f), t.glassMutedIcon) }
        }
    }
}

@Composable
private fun TranslatePanel(s: TranslateSession, actions: ImeActions) {
    val t = LocalKb.current
    Column(Modifier.fillMaxSize()) {
        PanelHeader(if (s.choosingLanguage) "Translate to" else "Translate", s.language.shortName, onBack = { if (s.choosingLanguage) s.choosingLanguage = false else actions.closePanel() }) {
            s.choosingLanguage = !s.choosingLanguage
        }
        if (s.choosingLanguage) { LanguageList(s.language, includeDetect = false, onSelect = s::selectLanguage); return@Column }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = k(8f)).padding(top = k(14f), bottom = k(6f))) {
            val failure = s.failure
            if (failure != null) { MessageCard(failure.message, failure.canRetry, s::retry); return@Column }
            Box {
                Column(verticalArrangement = Arrangement.spacedBy(k(6f))) {
                    TranslateCard("Original", s.original)
                    val tr = s.translation
                    if (tr != null) TranslateCard("Translated", tr) else Shimmer(68f)
                }
                Box(Modifier.align(Alignment.CenterEnd).padding(end = k(16f))) {
                    Glass(CircleShape, Modifier.size(k(32f)).alpha(if (s.translation == null) 0.5f else 1f).press({ s.swap() }, label = "Swap"), fill = t.menu) {
                        Icon(R.drawable.kb_swap, k(16f), t.toolbarIcon)
                    }
                }
            }
            Spacer(Modifier.height(k(10f)))
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.alpha(if (s.translation == null) 0.5f else 1f)) {
                CircleButton(R.drawable.kb_copy, "Copy", 18f) { s.translation?.let(actions::copy) }
                Spacer(Modifier.weight(1f))
                Box(Modifier.height(k(36f)).widthIn(min = k(110f)).clip(CircleShape).background(t.replace).press({ s.translation?.let(actions::applyText) }, label = "Replace"),
                    contentAlignment = Alignment.Center) {
                    Text("Replace", style = style(15f, FontWeight.SemiBold), color = if (t.isDark) Color(0xFF8FB3FF) else t.accentC, modifier = Modifier.padding(horizontal = k(18f)))
                }
            }
        }
    }
}

@Composable
private fun TranslateCard(label: String, text: String) {
    val t = LocalKb.current
    Glass(cardShape, Modifier.fillMaxWidth().heightIn(min = k(68f))) {
        Column(Modifier.fillMaxWidth().padding(horizontal = k(14f), vertical = k(12f))) {
            Text(label, style = style(12f, FontWeight.Medium), color = t.glassSecondary)
            Spacer(Modifier.height(k(8f)))
            Text(text, style = style(15f), color = t.glassText, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(end = k(36f)))
        }
    }
}

@Composable
private fun ClipboardPanel(store: ClipboardStore, actions: ImeActions) {
    val t = LocalKb.current
    LaunchedEffect(Unit) { store.refresh() }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(start = k(6f), end = k(10f), top = k(8f)), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(k(36f)).press(actions::closePanel, label = "Back"), contentAlignment = Alignment.Center) { Icon(R.drawable.kb_back, k(19f), t.glassText) }
            Spacer(Modifier.width(k(4f)))
            Text(if (store.selecting) "Select to Pin" else "Clipboard", style = style(17f, FontWeight.SemiBold), color = t.glassText, modifier = Modifier.weight(1f))
            if (store.items.isNotEmpty()) {
                if (store.selecting) {
                    PillButton("Done", accent = true) { store.finishSelecting() }
                } else {
                    Box(Modifier.size(k(36f)).press({ store.startSelecting() }, label = "Select to Pin"), contentAlignment = Alignment.Center) { Icon(R.drawable.kb_pin, k(18f), t.glassMutedIcon) }
                    if (store.hasUnpinned) PillButton("Clear all") { store.confirmClear = true }
                }
            }
        }
        if (store.items.isEmpty()) {
            Column(Modifier.fillMaxSize().padding(k(24f)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(R.drawable.kb_clipboard, k(30f), t.glassMutedIcon)
                Spacer(Modifier.height(k(10f)))
                Text("Nothing copied yet", style = style(16f, FontWeight.SemiBold), color = t.glassText)
                Spacer(Modifier.height(k(4f)))
                Text("Texts you copy stay here for 30 minutes. Pin the ones you want to keep.", style = style(13f), color = t.glassSecondary, textAlign = TextAlign.Center)
            }
            return@Column
        }
        Box(Modifier.weight(1f)) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(k(8f)), verticalArrangement = Arrangement.spacedBy(k(6f))) {
                items(store.items, key = { it.id }) { item ->
                    val isSelected = item.id in store.selected
                    Glass(cardShape, Modifier.fillMaxWidth().animateItem(), fill = if (store.selecting && isSelected) t.accentSoft else null) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                item.text, style = style(15f), color = t.glassText, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).press({
                                    if (store.selecting) store.selected = if (isSelected) store.selected - item.id else store.selected + item.id
                                    else actions.insert(item.text)
                                }, label = "Paste ${item.text.take(40)}").padding(start = k(14f), top = k(12f), bottom = k(12f), end = k(6f)),
                            )
                            if (store.selecting) {
                                Box(Modifier.padding(end = k(14f)).size(k(22f)).clip(CircleShape).background(if (isSelected) t.accentC else Color.Transparent)
                                    .border(1.5.dp, if (isSelected) t.accentC else t.glassMutedIcon, CircleShape), contentAlignment = Alignment.Center) {
                                    if (isSelected) Icon(R.drawable.kb_checkmark, k(12f), Color.White)
                                }
                            } else {
                                Box(Modifier.size(k(38f)).press({ store.togglePin(item.id) }, label = if (item.isPinned) "Unpin" else "Pin"), contentAlignment = Alignment.Center) {
                                    Icon(if (item.isPinned) R.drawable.kb_pin_filled else R.drawable.kb_pin, k(17f), if (item.isPinned) t.accentC else t.glassMutedIcon)
                                }
                                Box(Modifier.size(k(38f)).padding(end = k(4f)).press({ store.delete(item.id) }, label = "Delete"), contentAlignment = Alignment.Center) {
                                    Icon(R.drawable.kb_trash, k(17f), t.glassMutedIcon)
                                }
                            }
                        }
                    }
                }
            }
            if (store.confirmClear) ConfirmCard(
                "Clear all texts?", "Every copied text will be removed. Pinned texts stay.", "Clear all",
                onConfirm = { store.clearUnpinned() }, onCancel = { store.confirmClear = false },
            )
        }
    }
}

@Composable
private fun PillButton(title: String, accent: Boolean = false, onClick: () -> Unit) {
    val t = LocalKb.current
    Glass(CircleShape, Modifier.height(k(32f)).press(onClick, label = title), fill = if (accent) t.accentC else null) {
        Text(title, style = style(14f, FontWeight.Medium), color = if (accent) Color.White else t.glassText, modifier = Modifier.padding(horizontal = k(12f)))
    }
}

@Composable
private fun ConfirmCard(title: String, message: String, confirm: String, onConfirm: () -> Unit, onCancel: () -> Unit) {
    val t = LocalKb.current
    Box(Modifier.fillMaxSize().background(t.scrim).clickable(remember { MutableInteractionSource() }, null, onClick = onCancel), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(horizontal = k(30f)).clip(RoundedCornerShape(k(18f))).background(t.menu).clickable(remember { MutableInteractionSource() }, null) {}
            .padding(k(18f)), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(title, style = style(16f, FontWeight.SemiBold), color = t.glassText)
            Spacer(Modifier.height(k(6f)))
            Text(message, style = style(13f), color = t.glassSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(k(14f)))
            Row(horizontalArrangement = Arrangement.spacedBy(k(10f))) {
                PillButton("Cancel", onClick = onCancel)
                Box(Modifier.height(k(32f)).clip(CircleShape).background(t.danger).press(onConfirm, label = confirm).padding(horizontal = k(14f)), contentAlignment = Alignment.Center) {
                    Text(confirm, style = style(14f, FontWeight.SemiBold), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun RewritesEmptyDialog(actions: ImeActions) {
    val t = LocalKb.current
    val words = remember { com.neuralkey.aikeyboard.App.graph.remote.current.rewardedAdWords }
    Box(Modifier.fillMaxSize().background(t.scrim).clickable(remember { MutableInteractionSource() }, null, onClick = actions::dismissRewritesEmpty), contentAlignment = Alignment.Center) {
        Column(Modifier.padding(horizontal = k(28f)).clip(RoundedCornerShape(k(20f))).background(t.menu).clickable(remember { MutableInteractionSource() }, null) {}
            .padding(k(18f)), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(k(44f)).clip(CircleShape).background(t.accentC), contentAlignment = Alignment.Center) { Icon(R.drawable.kb_bolt, k(22f), Color.White) }
            Spacer(Modifier.height(k(10f)))
            Text("No rewrites left", style = style(17f, FontWeight.SemiBold), color = t.glassText)
            Spacer(Modifier.height(k(6f)))
            Text("Watch a short ad in Neural Key to get $words more rewrites.", style = style(14f), color = t.glassSecondary, textAlign = TextAlign.Center)
            Spacer(Modifier.height(k(16f)))
            Row(horizontalArrangement = Arrangement.spacedBy(k(10f))) {
                PillButton("Not Now", onClick = actions::dismissRewritesEmpty)
                PillButton("Get More", accent = true, onClick = actions::getMoreRewrites)
            }
        }
    }
}

@Composable
private fun KeyboardLanguagesPanel(languages: List<KeyboardLanguage>, current: KeyboardLanguage, actions: ImeActions) {
    val t = LocalKb.current
    Column(Modifier.fillMaxSize()) {
        PanelHeader("Keyboard Languages", null, actions::closePanel, null)
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(horizontal = k(8f), vertical = k(8f)), verticalArrangement = Arrangement.spacedBy(k(6f))) {
            items(languages, key = { it.code }) { l ->
                val isCurrent = l == current
                Glass(cardShape, Modifier.fillMaxWidth().height(k(52f)).press({ actions.switchLanguage(l) }, label = l.nativeName), fill = if (isCurrent) t.accentSoft else null) {
                    Row(Modifier.fillMaxSize().padding(horizontal = k(12f)), verticalAlignment = Alignment.CenterVertically) {
                        Image(painterResource(AppLanguage.flagFor(l)), null, Modifier.width(k(28f)).height(k(22f)).clip(RoundedCornerShape(k(4f))))
                        Spacer(Modifier.width(k(12f)))
                        Column(Modifier.weight(1f)) {
                            Text(l.nativeName, style = style(15f, FontWeight.Medium), color = t.glassText, maxLines = 1)
                            if (l.englishName != l.nativeName) Text(l.englishName, style = style(12f), color = t.glassSecondary, maxLines = 1)
                        }
                        if (isCurrent) Icon(R.drawable.kb_check_circle, k(20f), t.accentC)
                    }
                }
            }
            item(key = "add") {
                Glass(cardShape, Modifier.fillMaxWidth().height(k(52f)).press(actions::addLanguages, label = "Add Languages")) {
                    Row(Modifier.fillMaxSize().padding(horizontal = k(12f)), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(k(28f)), contentAlignment = Alignment.Center) { Icon(R.drawable.kb_plus, k(18f), t.accentC) }
                        Spacer(Modifier.width(k(12f)))
                        Text("Add Languages", style = style(15f, FontWeight.Medium), color = t.accentC)
                    }
                }
            }
        }
    }
}

@Composable
private fun EmojiPanel(ui: ImeUiState, controller: KeyboardController, actions: ImeActions) {
    val t = LocalKb.current
    val context = LocalContext.current
    val prefs = remember { com.neuralkey.aikeyboard.App.graph.prefs }
    val catalog by androidx.compose.runtime.produceState<Map<EmojiCategory, List<Emoji>>?>(null) {
        value = withContext(Dispatchers.Default) { EmojiCatalog.categories(context) }
    }
    val recents = remember(ui.panel) { prefs.recentEmojis }
    val sections: List<Pair<EmojiCategory, List<String>>> = remember(catalog, recents) {
        val c = catalog ?: return@remember emptyList()
        // Nothing used yet: start with the smileys, not with an empty column.
        (if (recents.isEmpty()) emptyList() else listOf(EmojiCategory.RECENT to recents)) + c.filterKeys { it != EmojiCategory.RECENT }.map { (cat, list) -> cat to list.map { it.value } }
    }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    // Section start positions in the grid (each section has a heading).
    val starts = remember(sections) {
        var n = 0
        sections.map { (_, list) -> n.also { n += 1 + list.size } }
    }
    val currentSection by remember(starts) {
        androidx.compose.runtime.derivedStateOf { starts.indexOfLast { it <= gridState.firstVisibleItemIndex }.coerceAtLeast(0) }
    }
    Column(Modifier.fillMaxSize().background(t.emojiArea)) {
        // Gboard's categories: one icon each, the current one underlined.
        Row(Modifier.fillMaxWidth().height(k(42f)).padding(horizontal = k(4f)), verticalAlignment = Alignment.CenterVertically) {
            sections.forEachIndexed { i, (cat, _) ->
                val current = i == currentSection
                Box(Modifier.weight(1f).fillMaxHeight().press({ scope.launchScroll(gridState, starts.getOrElse(i) { 0 }) }, label = cat.title), contentAlignment = Alignment.Center) {
                    Icon(categoryIcon(cat), k(21f), if (current) t.emojiTab else t.glassMutedIcon.copy(alpha = 0.75f))
                    if (current) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = k(3f)).width(k(24f)).height(2.dp).background(t.emojiTab))
                }
            }
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            if (catalog == null) return@BoxWithConstraints
            val columns = maxOf(9, (maxWidth / k(52f)).toInt())
            val cell = (maxWidth - k(8f)) / columns
            LazyVerticalGrid(GridCells.Fixed(columns), Modifier.fillMaxSize(), state = gridState, contentPadding = PaddingValues(horizontal = k(4f))) {
                sections.forEach { (cat, list) ->
                    item(key = "h_${cat.id}", span = { GridItemSpan(maxLineSpan) }) {
                        Text(cat.title.uppercase(), style = style(12f, FontWeight.Medium).copy(letterSpacing = 1.2.sp), color = t.glassSecondary,
                            modifier = Modifier.padding(start = k(8f), top = k(6f), bottom = k(4f)))
                    }
                    items(list, key = { "${cat.id}_$it" }) { e ->
                        Box(Modifier.height(minOf(cell, k(46f))).press({ actions.insert(e); prefs.addRecentEmoji(e) }, label = e), contentAlignment = Alignment.Center) {
                            Text(e, fontSize = ks(27f))
                        }
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(k(50f)).background(t.emojiBar)) {
            Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(k(66f)).press(actions::closePanel, label = "ABC"), contentAlignment = Alignment.Center) {
                Text(controller.language.lettersLabel, style = style(17f, FontWeight.Medium), color = t.glassText)
            }
            Box(Modifier.align(Alignment.Center).size(k(37f)).clip(CircleShape).background(t.actionC), contentAlignment = Alignment.Center) {
                Icon(R.drawable.kb_g_smiley, k(23f), t.onActionC)
            }
            Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().width(k(60f)).press(actions::backspace, label = "delete"), contentAlignment = Alignment.Center) {
                Icon(R.drawable.kb_g_backspace, k(24f), t.glassText)
            }
        }
    }
}

private fun categoryIcon(c: EmojiCategory): Int = when (c) {
    EmojiCategory.RECENT -> R.drawable.kb_cat_recent
    EmojiCategory.SMILEYS -> R.drawable.kb_cat_smileys
    EmojiCategory.ANIMALS -> R.drawable.kb_cat_animals
    EmojiCategory.FOOD -> R.drawable.kb_cat_food
    EmojiCategory.ACTIVITY -> R.drawable.kb_cat_activity
    EmojiCategory.TRAVEL -> R.drawable.kb_cat_travel
    EmojiCategory.OBJECTS -> R.drawable.kb_cat_objects
    EmojiCategory.SYMBOLS -> R.drawable.kb_cat_symbols
    EmojiCategory.FLAGS -> R.drawable.kb_cat_flags
}

private fun kotlinx.coroutines.CoroutineScope.launchScroll(state: androidx.compose.foundation.lazy.grid.LazyGridState, index: Int) {
    launch { state.scrollToItem(index) }
}

/** Shows a toast for a moment. */
suspend fun showToast(ui: ImeUiState, text: String) {
    ui.toast = text
    delay(1600)
    if (ui.toast == text) ui.toast = null
}
