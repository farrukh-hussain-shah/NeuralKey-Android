package com.neuralkey.aikeyboard.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.neuralkey.aikeyboard.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------- Splash ----------

/** Logo, name and tagline on the glow, with a progress bar while Remote Config loads (iOS SplashView). */
@Composable fun SplashScreen(load: suspend () -> Unit, onFinish: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        val minimum = 2_400L
        val start = System.currentTimeMillis()
        var loaded = false
        kotlinx.coroutines.coroutineScope {
            val loader = this.launch { runCatching { load() }; loaded = true }
            while (true) {
                val elapsed = System.currentTimeMillis() - start
                if (elapsed >= minimum && (loaded || elapsed >= 7_000)) break
                val t = (elapsed / minimum.toFloat()).coerceIn(0f, 1f)
                val shown = if (t < 0.2f) 0.5f * t / 0.2f else { val r = (t - 0.2f) / 0.8f; 0.5f + 0.5f * (1 - (1 - r) * (1 - r)) }
                progress.animateTo((shown.coerceAtMost(0.99f) * 20).toInt() / 20f, tween(120, easing = LinearEasing))
                delay(60)
            }
            loader.cancel()
        }
        progress.animateTo(1f, tween(250))
        delay(250)
        onFinish()
    }
    GlowBackground(AppColors.splashBackground) {
        Column(Modifier.fillMaxSize().navigationBarsPadding(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.fillMaxHeight(0.33f))
            AppLogo(120.s(), 28.s())
            VSpace(24.s())
            Text("Neural Key", style = textStyle(38f, FontWeight.Bold, tracking = -1.08f), color = Color.White)
            VSpace(6.s())
            Text("MAKE EVERY REPLY BETTER", style = textStyle(13f, FontWeight.SemiBold, tracking = 2f), color = AppColors.tagline)
            Spacer(Modifier.weight(1f))
            Column(Modifier.padding(horizontal = 32.s()).padding(bottom = 32.s())) {
                Row {
                    Text("Initializing Neural Network", style = textStyle(13f), color = AppColors.textSecondary, modifier = Modifier.weight(1f), maxLines = 1)
                    Text("${(progress.value * 100).toInt()}%", style = textStyle(13f, FontWeight.SemiBold), color = AppColors.primary)
                }
                VSpace(9.s())
                Box(Modifier.fillMaxWidth().height(6.s()).clip(CircleShape).background(AppColors.progressTrack)) {
                    Box(Modifier.fillMaxWidth(progress.value).fillMaxHeight().clip(CircleShape).background(AppColors.primaryBright))
                }
            }
        }
    }
}

// ---------- Choose the Language ----------

@Composable fun LanguageScreen(selected: AppLanguage, onSelect: (AppLanguage) -> Unit, onDone: () -> Unit) {
    val languages = remember { AppLanguage.ordered(selected) }
    GlowBackground(AppColors.onboardingBackground, centerY = 0.05f, alpha = 0.18f) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(Modifier.padding(start = 20.c(), end = 26.c(), top = 20.c())) {
                Row(verticalAlignment = Alignment.Top) {
                    Text("Choose the Language", style = textStyle(22f, FontWeight.Bold, 'c'), color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                    Spacer(Modifier.width(12.c()))
                    DonePill(onDone)
                }
                VSpace(12.c())
                Text("Choose the language that feels like you.", style = textStyle(12f, ref = 'c'), color = AppColors.optionSubtitle)
            }
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.c()).padding(top = 20.c(), bottom = 16.c()).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.c()),
            ) {
                languages.forEach { lang -> OptionRow(lang.flag, lang.title, if (lang == selected) "Selected" else lang.title, lang == selected) { onSelect(lang) } }
            }
        }
    }
}

/** One language row: flag tile, name, and a radio that turns blue when picked. */
@Composable fun OptionRow(flag: Int, title: String, subtitle: String, isSelected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.c())
    Row(
        Modifier.fillMaxWidth().height(66.c()).clip(shape)
            .background(if (isSelected) AppColors.optionSurfaceSelected else AppColors.optionSurface)
            .border(1.dp, if (isSelected) AppColors.royal else AppColors.optionBorder, shape)
            .pressable(onClick = onClick).padding(start = 12.c(), end = 16.c()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.c()).clip(RoundedCornerShape(10.c())).background(AppColors.optionTile), contentAlignment = Alignment.Center) {
            Image(painterResource(flag), null, Modifier.width(28.c()).height(24.c()))
        }
        Spacer(Modifier.width(12.c()))
        Column(Modifier.weight(1f)) {
            Text(title, style = textStyle(14f, FontWeight.Medium, 'c'), color = Color.White, maxLines = 1)
            VSpace(5.c())
            Text(subtitle, style = textStyle(10f, ref = 'c'), color = if (isSelected) AppColors.optionSubtitleSelected else AppColors.optionSubtitle, maxLines = 1)
        }
        Box(
            Modifier.size(20.c()).clip(CircleShape)
                .then(if (isSelected) Modifier.background(AppColors.royal) else Modifier.border(1.5.dp, AppColors.radioBorder, CircleShape)),
            contentAlignment = Alignment.Center,
        ) { if (isSelected) AppIcon(R.drawable.icon_check, 12.c(), Color.White) }
    }
}

// ---------- Onboarding ----------

enum class SetupStatus { COMPLETED, ACTIVE, PENDING }
data class SetupStep(val number: Int, val title: String, val detail: String, val status: SetupStatus, val toggle: String? = null, val note: String? = null)

/**
 * Welcome, then two setup pages adapted to Android: turn Neural Key on in the phone's keyboard
 * settings, then switch to it in the keyboard picker. No guide videos. Each page moves on by itself
 * once its step is done.
 */
@Composable fun OnboardingScreen(
    isEnabled: Boolean,
    isSelected: Boolean,
    termsUrl: String,
    privacyUrl: String,
    onOpenInputSettings: () -> Unit,
    onShowPicker: () -> Unit,
    onOpenUrl: (String) -> Unit,
    onFinished: () -> Unit,
) {
    var page by remember { mutableIntStateOf(0) }
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(isEnabled, isSelected, page, started) {
        if (page == 1 && isEnabled && started) page = 2
        if (page == 2 && isEnabled && isSelected) { delay(350); onFinished() }
    }
    val action = when (page) { 0 -> "Set Up Keyboard"; 1 -> "Open Settings"; else -> "Choose Neural Key" }
    val icon = if (page == 0) R.drawable.icon_arrow_right else R.drawable.icon_external_link
    GlowBackground(AppColors.onboardingBackground, centerY = 0.0f, alpha = 0.2f) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Box(Modifier.padding(horizontal = 24.s()).padding(top = 25.s())) { PageIndicator(3, page) }
            AnimatedContent(
                page, modifier = Modifier.weight(1f),
                transitionSpec = { (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 3 } + fadeOut()) },
                label = "onboarding",
            ) { p ->
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.s()).padding(top = 26.s(), bottom = 24.s())) {
                    when (p) {
                        0 -> WelcomePage()
                        1 -> SetupPage("SETUP · 1 OF 2", "Turn on", "Neural Key", listOf(
                            SetupStep(1, "Turn on the keyboard", "Tap Open Settings, find Neural Key in the list, then switch it on.", SetupStatus.ACTIVE, toggle = "Neural Key",
                                note = "Android may show a notice that keyboards can read what you type. Neural Key never saves passwords or card numbers."),
                            SetupStep(2, "Switch to Neural Key", "Pick it as the keyboard you type with", SetupStatus.PENDING),
                        ))
                        else -> SetupPage("SETUP · 2 OF 2", "Switch to", "Neural Key", listOf(
                            SetupStep(1, "Turn on the keyboard", "Neural Key is on", SetupStatus.COMPLETED),
                            SetupStep(2, "Switch to Neural Key", "Tap Choose Neural Key, then pick Neural Key in the list.", SetupStatus.ACTIVE, toggle = "Neural Key",
                                note = "You can switch keyboards any time with the keyboard icon at the bottom of the screen."),
                        ))
                    }
                }
            }
            Column(Modifier.padding(horizontal = 24.s()).padding(bottom = 16.s()), horizontalAlignment = Alignment.CenterHorizontally) {
                when (page) {
                    0 -> Footnote("Setup takes two short steps")
                    1 -> LegalFootnote(termsUrl, privacyUrl, onOpenUrl)
                    else -> Footnote("You can change your keyboard any time in Settings")
                }
                VSpace(13.s())
                PrimaryButton(action, trailingIcon = icon) {
                    when (page) {
                        0 -> page = if (isEnabled) 2 else 1
                        1 -> { started = true; onOpenInputSettings() }
                        else -> if (isSelected) onFinished() else onShowPicker()
                    }
                }
            }
        }
    }
}

@Composable private fun Footnote(text: String) {
    Text(text, style = textStyle(13f), color = AppColors.textSecondary, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
}

@Suppress("DEPRECATION")
@Composable private fun LegalFootnote(termsUrl: String, privacyUrl: String, onOpen: (String) -> Unit) {
    val text = buildAnnotatedString {
        withStyle(SpanStyle(color = AppColors.textSecondary)) { append("By enabling, you agree to our ") }
        pushStringAnnotation("url", termsUrl)
        withStyle(SpanStyle(color = AppColors.pale, textDecoration = TextDecoration.Underline)) { append("Terms") }
        pop()
        withStyle(SpanStyle(color = AppColors.pale)) { append(" & ") }
        pushStringAnnotation("url", privacyUrl)
        withStyle(SpanStyle(color = AppColors.pale, textDecoration = TextDecoration.Underline)) { append("Privacy Policy") }
        pop()
    }
    ClickableText(text, style = textStyle(13f).copy(textAlign = TextAlign.Center), modifier = Modifier.fillMaxWidth()) { offset ->
        text.getStringAnnotations("url", offset, offset).firstOrNull()?.let { onOpen(it.item) }
    }
}

@Composable private fun WelcomePage() {
    TwoToneHeadline("Better replies,", "one tap away.")
    VSpace(13.s())
    Text("Neural Key is an AI keyboard for Android. It works inside the apps you already chat in.", style = textStyle(16f, lineHeight = 24f), color = AppColors.textSecondary)
    VSpace(28.s())
    Column(verticalArrangement = Arrangement.spacedBy(12.s())) {
        FeatureCard(R.drawable.icon_fix_grammar, "Fix Grammar", "Typos and punctuation, cleaned up")
        FeatureCard(R.drawable.icon_change_tone, "Change Tone", "Friendly, formal, persuasive and more")
        FeatureCard(R.drawable.icon_translate, "Translate", "Reply in another language")
    }
}

@Composable private fun FeatureCard(icon: Int, title: String, subtitle: String) {
    val shape = RoundedCornerShape(16.s())
    Row(
        Modifier.fillMaxWidth().heightIn(min = 72.s()).clip(shape).background(AppColors.cardSurface).border(1.dp, AppColors.cardBorder, shape).padding(horizontal = 17.s()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon, 40.s(), 20.s())
        Spacer(Modifier.width(14.s()))
        Column {
            Text(title, style = textStyle(17f, FontWeight.Medium), color = Color.White, maxLines = 1)
            VSpace(2.s())
            Text(subtitle, style = textStyle(13f), color = AppColors.textSecondary, maxLines = 1)
        }
    }
}

@Composable private fun SetupPage(eyebrow: String, primary: String, accent: String, steps: List<SetupStep>) {
    Text(eyebrow, style = textStyle(13f, FontWeight.SemiBold, tracking = 1f), color = AppColors.soft)
    VSpace(8.s())
    TwoToneHeadline(primary, accent)
    VSpace(32.s())
    steps.forEachIndexed { i, step -> SetupStepRow(step, isLast = i == steps.lastIndex) }
}

@Composable private fun SetupStepRow(step: SetupStep, isLast: Boolean) {
    val active = step.status == SetupStatus.ACTIVE
    Row(Modifier.height(IntrinsicSize.Min)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            StepMarker(step.number, step.status)
            if (!isLast) {
                VSpace(6.s())
                Box(Modifier.width(2.s()).weight(1f).clip(CircleShape).background(if (step.status == SetupStatus.COMPLETED) AppColors.stepConnectorCompleted else AppColors.stepConnector))
            }
        }
        Spacer(Modifier.width(14.s()))
        Column(Modifier.weight(1f).padding(bottom = if (isLast) 0.dp else 26.s())) {
            Box(Modifier.heightIn(min = 32.s()), contentAlignment = Alignment.CenterStart) {
                Text(step.title, style = textStyle(if (active) 18f else 17f, FontWeight.Medium), color = if (active) Color.White else AppColors.textMuted)
            }
            Text(step.detail, style = if (active) textStyle(14f, lineHeight = 21f) else textStyle(13f), color = if (active) AppColors.textSecondary else AppColors.textTertiary)
            if (active && step.toggle != null) {
                VSpace(16.s())
                val shape = RoundedCornerShape(16.s())
                Row(
                    Modifier.fillMaxWidth().height(56.s()).clip(shape).background(AppColors.selectedSurface).border(1.dp, AppColors.primary, shape).padding(horizontal = 17.s()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(step.toggle, style = textStyle(16f, FontWeight.SemiBold), color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                    AppSwitch(true, {})
                }
            }
            if (active && step.note != null) {
                VSpace(13.s())
                Row {
                    AppIcon(R.drawable.icon_lock, 14.s(), AppColors.soft, Modifier.padding(top = 2.s()))
                    Spacer(Modifier.width(8.s()))
                    Text(step.note, style = textStyle(13f, lineHeight = 18f), color = AppColors.textSecondary)
                }
            }
        }
    }
}

@Composable private fun StepMarker(number: Int, status: SetupStatus) {
    val m = Modifier.size(32.s()).clip(CircleShape)
    Box(
        when (status) {
            SetupStatus.COMPLETED -> m.background(AppColors.stepCompleted)
            SetupStatus.ACTIVE -> m.background(AppColors.primary)
            SetupStatus.PENDING -> m.border(1.dp, AppColors.stepPendingBorder, CircleShape)
        },
        contentAlignment = Alignment.Center,
    ) {
        if (status == SetupStatus.COMPLETED) AppIcon(R.drawable.icon_check, 14.s(), AppColors.pale)
        else Text("$number", style = textStyle(14f, FontWeight.SemiBold), color = if (status == SetupStatus.ACTIVE) Color.White else AppColors.textSecondary)
    }
}
