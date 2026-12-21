package com.neuralkey.aikeyboard.ime

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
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
import com.neuralkey.aikeyboard.ui.SpaceGrotesk
import com.neuralkey.aikeyboard.ui.toneIcon
import com.neuralkey.core.ai.RewriteLanguage
import com.neuralkey.core.ai.RewriteTone
import com.neuralkey.core.rules.ClipboardItem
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
    fun chooseLanguage(selected: RewriteLanguage, includeDetect: Boolean, onSelect: (RewriteLanguage) -> Unit)
    fun emoji()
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
    BoxWithConstraints(Modifier.fillMaxSize().background(t.panelC)) {
        val voice = ui.voice
        val showSuggestions = controller.isTyping && !ui.suggestionsHidden && controller.strip.slots.any { it != null }
        // Small phones: the buttons stand closer, and Improve gives its word's room to a notice.
        val tight = maxWidth < 360.dp || (ui.banner != null && maxWidth < 400.dp)
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            // Outside of what changes: always first at the left, where it shrinks to its icon while typing.
            if (voice == VoiceState.Idle) ImproveButton(withLabel = !showSuggestions && !(tight && ui.banner != null), actions::improve)
            AnimatedContent(
                targetState = when { voice != VoiceState.Idle -> 2; showSuggestions -> 1; else -> 0 },
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    // The toolbar leaves to and comes back from the left, the words from the right.
                    fun side(mode: Int) = if (mode == 0) -SLIDE_PX else SLIDE_PX
                    val into = targetState; val from = initialState
                    (slideInHorizontally(tween(STRIP_MS, easing = LinearOutSlowInEasing)) { side(into) } + fadeIn(tween(STRIP_MS))) togetherWith
                        (slideOutHorizontally(tween(STRIP_MS, easing = LinearOutSlowInEasing)) { side(from) } + fadeOut(tween(STRIP_MS))) using
                        SizeTransform(clip = true) { _, _ -> snap() }
                },
                label = "strip",
            ) { mode ->
                when (mode) {
                    2 -> VoiceBar(ui, actions)
                    1 -> SuggestionRow(controller, actions)
                    else -> Toolbar(ui, if (tight) 38.dp else 46.dp, actions)
                }
            }
        }
        ui.toast?.let { Toast(it, Modifier.align(Alignment.Center)) }
    }
}

// The first AI Keyboard's change between toolbar and words.
private const val STRIP_MS = 200
private const val SLIDE_PX = 50

@Composable
private fun ImproveButton(withLabel: Boolean, onClick: () -> Unit) {
    val t = LocalKb.current
    Row(
        Modifier.padding(start = 8.dp).height(32.dp).widthIn(min = 32.dp).clip(toolShape).background(t.accentC)
            .press(onClick, label = "Improve").padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
    ) {
        Icon(R.drawable.kb_t_improve, 14.dp, Color.White)
        AnimatedVisibility(withLabel, enter = expandHorizontally(tween(STRIP_MS), Alignment.Start) + fadeIn(tween(STRIP_MS)), exit = shrinkHorizontally(tween(STRIP_MS), Alignment.Start) + fadeOut(tween(120))) {
            Text("Improve", style = TextStyle(fontFamily = SpaceGrotesk, fontSize = 12.5.sp), color = Color.White, maxLines = 1, softWrap = false,
                modifier = Modifier.padding(start = 4.dp))
        }
    }
}

private val toolShape = RoundedCornerShape(8.dp)

/** A toolbar button of the first AI Keyboard: a rounded square, blue for the AI tools and outlined for the others. */
@Composable
private fun ToolButton(icon: Int, label: String, filled: Boolean, width: Dp, onClick: () -> Unit) {
    val t = LocalKb.current
    // The square is 32 dp; the area that takes the tap is larger.
    Box(Modifier.width(width).fillMaxHeight().press(onClick, label = label), contentAlignment = Alignment.Center) {
        Box(
            Modifier.size(32.dp).clip(toolShape).background(if (filled) t.accentC else t.toolFill)
                .then(if (filled) Modifier else Modifier.border(1.dp, t.toolStroke, toolShape)),
        ) { Icon(icon, 32.dp, if (filled) Color.White else t.toolbarIcon) }
    }
}

/** After Improve: Translate, voice, clipboard and emoji, with settings at the right end. */
@Composable
private fun Toolbar(ui: ImeUiState, slot: Dp, actions: ImeActions) {
    Row(Modifier.fillMaxSize().padding(start = if (slot < 46.dp) 2.dp else 5.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        ToolButton(R.drawable.kb_t_translate, "Translate", filled = true, slot, actions::translate)
        ToolButton(R.drawable.kb_t_mic, "Voice typing", filled = true, slot, actions::voice)
        ToolButton(R.drawable.kb_t_clipboard, "Clipboard", filled = false, slot, actions::clipboard)
        ToolButton(R.drawable.kb_t_emoji, "Emoji panel", filled = false, slot, actions::emoji)
        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
            androidx.compose.animation.AnimatedVisibility(ui.banner != null, enter = scaleIn(initialScale = 0.85f) + fadeIn(), exit = scaleOut(targetScale = 0.85f) + fadeOut()) {
                ui.banner?.let { NoticeChip(it, actions::bannerAction) }
            }
        }
        ToolButton(R.drawable.kb_t_settings, "Settings", filled = false, slot, actions::settings)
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

/** Three words with thin lines between them, and the round cross that brings the toolbar back. */
@Composable
private fun SuggestionRow(controller: KeyboardController, actions: ImeActions) {
    val t = LocalKb.current
    Row(Modifier.fillMaxSize().padding(start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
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
        Box(Modifier.width(40.dp).fillMaxHeight().press(actions::hideSuggestions, label = "Show toolbar"), contentAlignment = Alignment.Center) {
            Icon(R.drawable.kb_t_close, 26.dp, t.toolbarIcon)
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
private fun PanelHeader(title: String, languageName: String? = null, onBack: () -> Unit, onLanguage: (() -> Unit)? = null, trailing: @Composable () -> Unit = {}) {
    val t = LocalKb.current
    Row(Modifier.fillMaxWidth().padding(end = k(6.5f), top = k(5f)).height(k(40f)), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.fillMaxHeight().press(onBack, label = "Back").padding(start = k(8f), end = k(12f)), verticalAlignment = Alignment.CenterVertically) {
            Icon(R.drawable.kb_t_back, k(20f), t.glassText)
            Spacer(Modifier.width(k(9f)))
            Text(title, style = panelStyle(18f, FontWeight.Medium), color = t.glassText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.weight(1f))
        if (languageName != null && onLanguage != null) {
            Row(Modifier.fillMaxHeight().press(onLanguage, label = "Language $languageName"), verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.kb_t_language, k(20f), t.glassText)
                Spacer(Modifier.width(k(6f)))
                Row(Modifier.height(k(32f)).clip(cardShape).border(1.dp, t.accentC, cardShape).padding(horizontal = k(12f)), verticalAlignment = Alignment.CenterVertically) {
                    Text(languageName, style = panelStyle(14f, FontWeight.Medium), color = t.glassText, maxLines = 1)
                    Spacer(Modifier.width(k(8f)))
                    Icon(R.drawable.kb_t_down, k(10f), t.glassText)
                }
            }
        }
        trailing()
    }
}

private val cardShape @Composable get() = RoundedCornerShape(k(10f))

/** The Improve and Translate screens use the first AI Keyboard's typeface. */
@Composable private fun panelStyle(size: Float, weight: FontWeight = FontWeight.Normal) = style(size, weight).copy(fontFamily = SpaceGrotesk)

/** An answer's card: a thin outline and small round corners. */
@Composable
private fun AiCard(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = LocalKb.current
    Box(modifier.fillMaxWidth().clip(cardShape).background(t.card).border(1.dp, t.cardStroke, cardShape)) { content() }
}

/** The first AI Keyboard's waiting cards: faint, with one slanted band of full color passing over all of them. */
@Composable
private fun ShimmerCards(count: Int, height: Float) {
    val t = LocalKb.current
    val progress = rememberInfiniteTransition(label = "shimmer").animateFloat(0f, 1f, infiniteRepeatable(tween(1000, easing = LinearEasing)), label = "x")
    Column(
        Modifier.fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            val tan = 0.364f // 20 degrees
            val cos = 0.94f
            val sin = 0.342f
            val travel = size.width + tan * size.height
            val dx = travel * (2 * progress.value - 1)
            fun turned(x: Float): Offset {
                val rx = x - size.width / 2
                val ry = -size.height / 2
                return Offset(size.width / 2 + rx * cos - ry * sin, size.height / 2 + rx * sin + ry * cos)
            }
            val faint = Color.Black.copy(alpha = 0.3f)
            drawRect(
                Brush.linearGradient(0.25f to faint, 0.5f to Color.Black, 0.75f to faint, start = turned(dx), end = turned(dx + size.width)),
                blendMode = BlendMode.DstIn,
            )
        },
        verticalArrangement = Arrangement.spacedBy(k(8f)),
    ) {
        repeat(count) { Box(Modifier.fillMaxWidth().height(k(height)).clip(cardShape).background(t.waitingCard)) }
    }
}

@Composable
private fun MessageCard(message: String, canRetry: Boolean, onRetry: () -> Unit) {
    val t = LocalKb.current
    AiCard {
        Column(Modifier.fillMaxWidth().padding(k(14f)), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message, style = panelStyle(14f), color = t.glassText, textAlign = TextAlign.Center)
            if (canRetry) {
                Spacer(Modifier.height(k(10f)))
                Box(Modifier.height(k(34f)).clip(cardShape).background(t.accentC).press(onRetry, label = "Try Again").padding(horizontal = k(16f)), contentAlignment = Alignment.Center) {
                    Text("Try Again", style = panelStyle(14f, FontWeight.SemiBold), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ImprovePanel(s: ImproveSession, actions: ImeActions) {
    Column(Modifier.fillMaxSize()) {
        PanelHeader(s.tone.title, s.language.shortName, onBack = actions::closePanel, onLanguage = { actions.chooseLanguage(s.language, includeDetect = true, s::selectLanguage) })
        val rowState = rememberLazyListState()
        LaunchedEffect(s.tone) { val i = s.tones.indexOf(s.tone); if (i >= 0) rowState.animateScrollToItem(maxOf(0, i - 1)) }
        LazyRow(Modifier.fillMaxWidth().padding(vertical = k(6.5f)).height(k(34f)), state = rowState, contentPadding = PaddingValues(horizontal = k(6.5f)),
            horizontalArrangement = Arrangement.spacedBy(k(6.5f))) {
            items(s.tones, key = { it.id }) { tone -> ToneChip(tone, tone == s.tone) { s.select(tone) } }
            item(key = "add") { AddToneChip(actions::addTone) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = k(6.5f)).padding(top = k(4f), bottom = k(6f)),
            verticalArrangement = Arrangement.spacedBy(k(8f))) {
            when (val p = s.phase) {
                Phase.Loading -> ShimmerCards(3, 56f)
                is Phase.Loaded -> p.options.forEachIndexed { i, option -> OptionCard(i + 1, option, { actions.applyText(option) }, { actions.copy(option) }) }
                is Phase.Failed -> MessageCard(p.message, p.canRetry, s::retry)
            }
        }
    }
}

@Composable
private fun ToneChip(tone: RewriteTone, selected: Boolean, onClick: () -> Unit) {
    val icon = when (tone) {
        RewriteTone.Improve -> R.drawable.kb_t_ai
        RewriteTone.Rephrase -> R.drawable.kb_t_rephrase
        is RewriteTone.Tone -> toneIcon(tone.tone.id)
    }
    AiChip(icon, tone.title, selected, onClick)
}

@Composable
private fun AddToneChip(onClick: () -> Unit) = AiChip(R.drawable.kb_plus, "Add Tone", false, onClick)

/** A blue outline; the chosen one has a blue wash and a tick, whose room is kept so that no chip changes size. */
@Composable
private fun AiChip(icon: Int, title: String, selected: Boolean, onClick: () -> Unit) {
    val t = LocalKb.current
    val wash = if (selected) Brush.linearGradient(listOf(t.chipWashStart, t.chipWashEnd)) else SolidColor(t.chipIdle)
    Row(
        Modifier.height(k(34f)).clip(cardShape).background(wash).border(1.dp, if (selected) t.chipStroke else t.chipStroke.copy(alpha = 0.2f), cardShape)
            .press(onClick, label = title).padding(start = k(13f), end = k(9f)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, k(15f), if (selected) Color(0xFF60A5FA) else t.glassText.copy(alpha = 0.6f))
        Text(title, style = panelStyle(13f, FontWeight.SemiBold), color = t.glassText.copy(alpha = 0.9f), maxLines = 1, modifier = Modifier.padding(horizontal = k(6.5f)))
        Icon(R.drawable.kb_t_tick, k(15f), t.chipStroke, Modifier.alpha(if (selected) 1f else 0f))
    }
}

@Composable
private fun OptionCard(number: Int, text: String, onApply: () -> Unit, onCopy: () -> Unit) {
    val t = LocalKb.current
    AiCard {
        Column(Modifier.fillMaxWidth().press(onApply, label = "Option $number: $text").padding(start = k(10.5f), top = k(9f), bottom = k(9f), end = k(38f))) {
            Text("Option $number", style = panelStyle(12f), color = t.glassText.copy(alpha = 0.5f))
            Spacer(Modifier.height(k(4f)))
            Text(text, style = panelStyle(15.5f), color = t.glassText, maxLines = 4, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.align(Alignment.BottomEnd).size(k(38f)).press(onCopy, label = "Copy option $number"), contentAlignment = Alignment.Center) { Icon(R.drawable.kb_t_copy, k(24f), t.glassText.copy(alpha = 0.6f)) }
    }
}

/** Original above, the translation below, and a round button between them that swaps the two. */
@Composable
private fun TranslatePanel(s: TranslateSession, actions: ImeActions) {
    val t = LocalKb.current
    Column(Modifier.fillMaxSize()) {
        PanelHeader("Translate", s.language.shortName, onBack = actions::closePanel, onLanguage = { actions.chooseLanguage(s.language, includeDetect = false, s::selectLanguage) })
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = k(6.5f)).padding(top = k(6f), bottom = k(8f)), horizontalAlignment = Alignment.CenterHorizontally) {
            val failure = s.failure
            if (failure != null) { MessageCard(failure.message, failure.canRetry, s::retry); return@Column }
            val translation = s.translation
            TranslateCard("Original", s.original)
            Box(Modifier.padding(vertical = k(4f)).size(k(32f)).clip(CircleShape).background(t.swap).border(1.dp, t.glassText.copy(alpha = 0.07f), CircleShape)
                .alpha(if (translation == null) 0.5f else 1f).press({ s.swap() }, label = "Swap"), contentAlignment = Alignment.Center) {
                Icon(R.drawable.kb_t_swap, k(32f), t.glassText.copy(alpha = 0.52f))
            }
            if (translation == null) { ShimmerCards(1, 62f); return@Column }
            TranslateCard("Translated", translation)
            Row(Modifier.fillMaxWidth().padding(top = k(8f)).clip(cardShape).background(t.actionBar).padding(horizontal = k(8f), vertical = k(5f)), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(k(36f)).press({ actions.copy(translation) }, label = "Copy"), contentAlignment = Alignment.Center) { Icon(R.drawable.kb_t_copy, k(26f), t.glassText.copy(alpha = 0.5f)) }
                Spacer(Modifier.weight(1f))
                Box(Modifier.height(k(32f)).clip(RoundedCornerShape(k(7f))).background(t.accentC).press({ actions.applyText(translation) }, label = "Replace").padding(horizontal = k(16f)), contentAlignment = Alignment.Center) {
                    Text("Replace", style = style(13f, FontWeight.Medium), color = Color.White)
                }
            }
        }
    }
}

@Composable
private fun TranslateCard(label: String, text: String) {
    val t = LocalKb.current
    AiCard {
        Column(Modifier.fillMaxWidth().padding(vertical = k(6f))) {
            Text(label, style = panelStyle(11f), color = t.glassText.copy(alpha = 0.5f), modifier = Modifier.padding(horizontal = k(8f)))
            Box(Modifier.padding(vertical = k(5f)).fillMaxWidth().height(1.dp).background(t.glassText.copy(alpha = 0.1f)))
            Text(text, style = panelStyle(14.5f), color = t.glassText, maxLines = 10, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = k(8f)))
        }
    }
}

/** The copied texts in two staggered columns, as in the first AI Keyboard. Holding one offers Pin and Delete. */
@Composable
private fun ClipboardPanel(store: ClipboardStore, actions: ImeActions) {
    val t = LocalKb.current
    LaunchedEffect(Unit) { store.refresh() }
    var held by remember { mutableStateOf<Pair<String, Rect>?>(null) }
    var area by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Box(Modifier.fillMaxSize().onGloballyPositioned { area = it }) {
        if (store.items.isEmpty()) {
            Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                Icon(R.drawable.kb_t_copy, k(24f), t.glassText.copy(alpha = 0.4f))
                Text("No Clipboard history found", style = panelStyle(12f, FontWeight.Medium), color = t.glassText.copy(alpha = 0.5f), modifier = Modifier.padding(start = k(4f)))
            }
        }
        Column(Modifier.fillMaxSize()) {
            PanelHeader("Clipboard", onBack = actions::closePanel) {
                if (store.items.isNotEmpty()) Box(Modifier.size(k(40f)).press({ store.pinning = !store.pinning }, label = if (store.pinning) "Stop pinning" else "Pin texts"), contentAlignment = Alignment.Center) {
                    Icon(if (store.pinning) R.drawable.kb_t_pinned else R.drawable.kb_t_pin, k(20f), if (store.pinning) t.accentC else t.glassText)
                }
            }
            if (store.items.isEmpty()) return@Column
            Row(Modifier.fillMaxWidth().height(k(28f)), verticalAlignment = Alignment.CenterVertically) {
                Text(if (store.pinning) "Tap a text to pin it" else "Recent", style = panelStyle(12f, FontWeight.Medium), color = t.glassText.copy(alpha = 0.5f), modifier = Modifier.padding(start = k(10f)).weight(1f))
                if (store.hasUnpinned) Box(Modifier.fillMaxHeight().press({ store.confirmClear = true }, label = "Clear all").padding(horizontal = k(10f)), contentAlignment = Alignment.Center) {
                    Text("Clear all", style = panelStyle(12f, FontWeight.Medium), color = t.glassText.copy(alpha = 0.5f))
                }
            }
            LazyVerticalStaggeredGrid(
                StaggeredGridCells.Fixed(2), Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = k(8f), end = k(8f), top = k(2f), bottom = k(13f)), verticalItemSpacing = k(8f), horizontalArrangement = Arrangement.spacedBy(k(8f)),
            ) {
                items(store.items, key = { it.id }) { item ->
                    var place by remember { mutableStateOf<LayoutCoordinates?>(null) }
                    ClipCard(
                        item, store.pinning, Modifier.animateItem().onGloballyPositioned { place = it },
                        onClick = { if (store.pinning) store.togglePin(item.id) else { actions.insert(item.text); actions.closePanel() } },
                        onHold = {
                            val from = area; val card = place
                            if (from != null && card != null && from.isAttached && card.isAttached) { actions.haptic(); held = item.id to from.localBoundingBoxOf(card) }
                        },
                    )
                }
            }
        }
        held?.let { (id, card) ->
            val item = store.items.firstOrNull { it.id == id }
            if (item == null) held = null
            else ClipMenu(card, item.isPinned, onClose = { held = null }, onPin = { held = null; store.togglePin(id) }, onDelete = { held = null; store.delete(id) })
        }
        if (store.confirmClear) ConfirmCard("Are you sure you want to clear all?", "Pinned texts stay.", "Clear", onConfirm = { store.clearUnpinned() }, onCancel = { store.confirmClear = false })
    }
}

@Composable
private fun ClipCard(item: ClipboardItem, pinning: Boolean, modifier: Modifier, onClick: () -> Unit, onHold: () -> Unit) {
    val t = LocalKb.current
    val shape = RoundedCornerShape(k(8f))
    Box(modifier.fillMaxWidth().clip(shape).background(t.card).border(1.dp, t.cardStroke, shape).press(onClick, onHold, label = "Paste ${item.text.take(40)}")) {
        val marked = pinning || item.isPinned
        Text(item.text, style = panelStyle(13f), color = t.glassText, maxLines = 4, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(k(9f)).padding(end = if (marked) k(12f) else 0.dp))
        if (marked) Icon(if (item.isPinned) R.drawable.kb_t_pinned else R.drawable.kb_t_pin, k(13f), if (item.isPinned) t.accentC else t.glassText, Modifier.align(Alignment.TopEnd).padding(top = k(5f), end = k(5f)))
    }
}

/** Pin and Delete, above the held text or, without room there, over it. */
@Composable
private fun ClipMenu(card: Rect, isPinned: Boolean, onClose: () -> Unit, onPin: () -> Unit, onDelete: () -> Unit) {
    val t = LocalKb.current
    val gap = k(6f)
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onClose)) {
        val shape = RoundedCornerShape(k(14f))
        Column(
            Modifier.layout { measurable, constraints ->
                val menu = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val x = (card.center.x - menu.width / 2f).toInt().coerceIn(0, maxOf(0, constraints.maxWidth - menu.width))
                    val y = (card.top - menu.height - gap.toPx()).toInt().coerceIn(0, maxOf(0, constraints.maxHeight - menu.height))
                    menu.place(x, y)
                }
            }.width(k(150f)).shadow(8.dp, shape).background(t.menu, shape).padding(vertical = k(4f)),
        ) {
            ClipMenuRow(if (isPinned) R.drawable.kb_t_pinned else R.drawable.kb_t_pin, if (isPinned) "Unpin" else "Pin", t.glassText, onPin)
            Box(Modifier.padding(horizontal = k(10f)).fillMaxWidth().height(0.5.dp).background(t.glassText.copy(alpha = 0.12f)))
            ClipMenuRow(R.drawable.kb_t_bin, "Delete", Color(0xFFE53935), onDelete)
        }
    }
}

@Composable
private fun ClipMenuRow(icon: Int, title: String, tint: Color, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(k(44f)).press(onClick, label = title).padding(start = k(34f)), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, k(19f), tint)
        Text(title, style = style(13.5f), color = tint, modifier = Modifier.padding(start = k(11f)))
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
        PanelHeader("Keyboard Languages", onBack = actions::closePanel)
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
