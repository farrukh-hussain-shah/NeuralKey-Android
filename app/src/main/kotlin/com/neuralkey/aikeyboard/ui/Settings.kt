package com.neuralkey.aikeyboard.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neuralkey.aikeyboard.R
import com.neuralkey.aikeyboard.data.KeyboardAppearance
import com.neuralkey.core.ai.AiTone
import com.neuralkey.core.ai.AiToneCategory
import com.neuralkey.core.keyboard.KeyboardLanguage

/** The side menu, laid out like the first app's: upgrade card, General, Support & Legal, Keyboard Appearance. */
@Composable fun MenuScreen(
    primaryTone: String?,
    haptics: Boolean,
    keyboardLanguages: String,
    language: String,
    appearance: KeyboardAppearance,
    isPremium: Boolean,
    onUpgrade: () -> Unit,
    onTones: () -> Unit,
    onHaptics: (Boolean) -> Unit,
    onKeyboards: () -> Unit,
    onLanguage: () -> Unit,
    onRate: () -> Unit,
    onShare: () -> Unit,
    onPrivacy: () -> Unit,
    onSupport: () -> Unit,
    onAppearance: (KeyboardAppearance) -> Unit,
) {
    val top = maxOf(20.old(), WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 2.dp)
    Column(Modifier.fillMaxSize().background(AppColors.homeBackground).verticalScroll(rememberScrollState())
        .padding(start = 10.old(), end = 10.old(), top = top, bottom = 10.old()).navigationBarsPadding()) {
        Text("Settings", style = oldTextStyle(20, FontWeight.Bold), color = Color.White)
        if (!isPremium) { VSpace(12.old()); UpgradeCard(onUpgrade) }
        SectionLabel("General")
        Group {
            NavRow(R.drawable.menu_tone, "AI Tone Adjustment", primaryTone, onClick = onTones)
            GroupDivider()
            MenuRow(R.drawable.menu_haptic, "Haptic Feedback") { AppSwitch(haptics, onHaptics, width = 44.dp, height = 24.dp) }
            GroupDivider()
            NavRow(R.drawable.icon_keyboard, "Keyboard Languages", keyboardLanguages, AppColors.royal, onKeyboards)
            GroupDivider()
            NavRow(R.drawable.icon_globe, "Change Language", language, AppColors.royal, onLanguage)
        }
        SectionLabel("Support & Legal")
        Group {
            NavRow(R.drawable.menu_star, "Rate Us", onClick = onRate)
            GroupDivider()
            NavRow(R.drawable.menu_share, "Share App", onClick = onShare)
            GroupDivider()
            NavRow(R.drawable.menu_shield, "Privacy Policy", onClick = onPrivacy)
            GroupDivider()
            NavRow(R.drawable.menu_support, "Help & Support", onClick = onSupport)
        }
        SectionLabel("Keyboard Appearance")
        AppearancePicker(appearance, onAppearance)
    }
}

@Composable fun BackButton(onClick: () -> Unit) {
    Box(Modifier.size(33.5f.n()).clip(CircleShape).background(Color.White.copy(alpha = 0.05f)).border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape).pressable(onClick = onClick),
        contentAlignment = Alignment.Center) { AppIcon(R.drawable.icon_arrow_left, 21.n(), Color.White.copy(alpha = 0.7f)) }
}

@Composable private fun SectionLabel(title: String) {
    Text(title, style = oldTextStyle(10, FontWeight.Bold), color = AppColors.settingsSectionLabel, modifier = Modifier.padding(start = 7.old(), top = 15.old(), bottom = 10.old()))
}

@Composable private fun Group(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.old())
    Column(Modifier.fillMaxWidth().clip(shape).background(AppColors.oldCard).border(1.dp, AppColors.oldCard, shape)) { content() }
}

@Composable private fun GroupDivider() { Box(Modifier.fillMaxWidth().padding(horizontal = 1.dp).height(1.dp).background(AppColors.oldCard)) }

@Composable private fun MenuRow(icon: Int, title: String, modifier: Modifier = Modifier, tint: Color? = null, end: @Composable RowScope.() -> Unit) {
    Row(modifier.fillMaxWidth().padding(horizontal = 12.old(), vertical = 14.old()), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(icon), null, Modifier.size(20.dp), colorFilter = tint?.let { ColorFilter.tint(it) })
        Text(title, style = oldTextStyle(12, FontWeight.Medium, tight = true), color = Color.White, maxLines = 1, modifier = Modifier.padding(horizontal = 10.old()))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically, content = end)
    }
}

@Composable private fun NavRow(icon: Int, title: String, value: String? = null, tint: Color? = null, onClick: () -> Unit) {
    MenuRow(icon, title, Modifier.pressable(onClick = onClick), tint) {
        if (value != null) {
            Text(value, style = oldTextStyle(11).copy(fontFamily = FontFamily.Default), color = AppColors.settingsValue, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(7.old()))
            Image(painterResource(R.drawable.menu_next), null, Modifier.size(6.dp, 10.dp))
        } else Image(painterResource(R.drawable.menu_next), null, Modifier.size(10.dp))
    }
}

@Composable private fun UpgradeCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.old())
    Row(
        Modifier.fillMaxWidth().height(76.dp).clip(shape).background(AppColors.oldCard).border(1.dp, Color(0x1AFFFFFF), shape).pressable(onClick = onClick).padding(horizontal = 12.old()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(painterResource(R.drawable.home_premium), null, Modifier.size(36.dp))
        Column(Modifier.weight(1f).height(36.dp).padding(start = 10.old())) {
            Text("Unlock Full Access", style = oldTextStyle(12, FontWeight.Bold, tight = true), color = Color.White, maxLines = 1)
            VSpace(1.old())
            Text("Unlimited AI Rewrite & Ad Free", style = oldTextStyle(9, FontWeight.Medium, tight = true), color = AppColors.settingsSecondary, maxLines = 1, softWrap = false, overflow = TextOverflow.Visible)
        }
        Image(painterResource(R.drawable.menu_upgrade), "Upgrade", Modifier.size(94.dp, 28.dp))
    }
}

@Composable private fun AppearancePicker(selection: KeyboardAppearance, onSelect: (KeyboardAppearance) -> Unit) {
    // The label's own gap and this one together are the first app's 16 dp.
    Row(Modifier.padding(start = 10.dp, end = 10.dp, top = (16.dp - 10.old()).coerceAtLeast(0.dp), bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        KeyboardAppearance.entries.forEach { a ->
            val selected = a == selection
            Column(Modifier.weight(1f).pressable { onSelect(a) }, horizontalAlignment = Alignment.CenterHorizontally) {
                val shape = RoundedCornerShape(20.dp)
                Box(
                    Modifier.fillMaxWidth().height(100.dp).clip(shape)
                        .background(when (a) {
                            KeyboardAppearance.SYSTEM -> Brush.linearGradient(listOf(Color(0x26FFFFFF), Color(0x1AFFFFFF), Color(0x0DFFFFFF)))
                            KeyboardAppearance.DARK -> SolidColor(Color(0xFF1C1C1E))
                            KeyboardAppearance.LIGHT -> SolidColor(Color(0xFFE5E5EA))
                        })
                        .then(if (selected) Modifier.border(1.dp, AppColors.royal, shape) else Modifier),
                    contentAlignment = Alignment.Center,
                ) {
                    when (a) {
                        KeyboardAppearance.SYSTEM -> Image(painterResource(R.drawable.menu_system), null, Modifier.size(50.dp))
                        KeyboardAppearance.DARK -> Image(painterResource(R.drawable.menu_moon), null, Modifier.size(24.dp))
                        KeyboardAppearance.LIGHT -> Image(painterResource(R.drawable.menu_sun), null, Modifier.size(24.dp))
                    }
                }
                VSpace(8.dp)
                Text(a.title, style = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Medium, fontSize = 14.sp, platformStyle = PlatformTextStyle(includeFontPadding = true)),
                    color = if (selected) AppColors.royal else Color(0xFFAAAAAA))
            }
        }
    }
}

// ---------- AI Tones ----------

/** Select your AI Tones (iOS AIToneSelectionView): at least 5, Update saves them. */
@OptIn(ExperimentalLayoutApi::class)
@Composable fun TonesScreen(selected: Set<AiTone>, onBack: () -> Unit, onUpdate: (Set<AiTone>) -> Unit) {
    var draft by remember { mutableStateOf(selected) }
    var appeared by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { appeared = true }
    val canUpdate = draft != selected && draft.size >= AiTone.MINIMUM_SELECTION
    Box(Modifier.fillMaxSize().background(AppColors.tonesBackground).drawBehind {
        val scale = size.width / 390f
        drawCircle(Brush.radialGradient(listOf(Color(0xFF007FFF).copy(alpha = 0.12f), Color.Transparent), Offset(179 * scale, 52 * scale), 300 * scale), 300 * scale, Offset(179 * scale, 52 * scale))
        drawCircle(Brush.radialGradient(listOf(Color(0xFF2563EB).copy(alpha = 0.06f), Color.Transparent), Offset(122 * scale, size.height - 68 * scale), 260 * scale), 260 * scale, Offset(122 * scale, size.height - 68 * scale))
    }) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.n()).padding(top = 8.n(), bottom = 24.n())) {
                BackButton(onBack)
                VSpace(15.5f.n())
                Text("Select your", style = textStyle(23f, FontWeight.Bold, 'n'), color = Color.White)
                Text("AI Tones", style = textStyle(23f, FontWeight.Bold, 'n'), color = AppColors.primary)
                VSpace(7.6f.n())
                Text("Build your cloud. Select at least 5 tones.", style = textStyle(14f, ref = 'n'), color = AppColors.tonesSubtitle)
                VSpace(20.n())
                AiToneCategory.entries.forEach { category ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(3.n()).clip(CircleShape).background(AppColors.toneAccent))
                        Spacer(Modifier.width(6.n()))
                        Text(category.title.uppercase(), style = textStyle(10f, FontWeight.SemiBold, 'n'), color = AppColors.toneAccent.copy(alpha = 0.8f))
                    }
                    VSpace(6.6f.n())
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.5f.n()), verticalArrangement = Arrangement.spacedBy(5.5f.n())) {
                        category.tones.forEach { tone ->
                            val index = AiTone.entries.indexOf(tone)
                            val a by animateFloatAsState(if (appeared) 1f else 0f, tween(300, delayMillis = index * 15), label = "tone")
                            ToneChip(tone, tone in draft, Modifier.graphicsLayer { alpha = a; translationY = (1 - a) * 18f }) {
                                draft = if (tone in draft) draft - tone else draft + tone
                            }
                        }
                    }
                    VSpace(13.2f.n())
                }
            }
            Box(Modifier.padding(horizontal = 14.n()).padding(bottom = 17.5f.n())) {
                Box(Modifier.fillMaxWidth().height(42.5f.n()).alpha(if (canUpdate) 1f else 0.45f).clip(RoundedCornerShape(12.n())).background(AppColors.royal)
                    .pressable(enabled = canUpdate) { onUpdate(draft) }, contentAlignment = Alignment.Center) {
                    Text("Update", style = textStyle(15f, FontWeight.SemiBold, 'n'), color = Color.White)
                }
            }
        }
    }
}

@Composable private fun ToneChip(tone: AiTone, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = CircleShape
    Row(
        modifier.height(34.n()).clip(shape)
            .background(if (isSelected) Brush.linearGradient(listOf(Color(0x40007FFF), Color(0x0D007FFF))) else Brush.linearGradient(listOf(AppColors.toneChipSurface, AppColors.toneChipSurface)))
            .border(1.dp, if (isSelected) AppColors.toneChipBorderSelected else AppColors.toneChipBorder, shape)
            .pressable(onClick = onClick).padding(horizontal = 12.n()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(toneIcon(tone.id), 15.n(), if (isSelected) AppColors.toneAccent else Color.White.copy(alpha = 0.5f))
        Spacer(Modifier.width(6.n()))
        Text(tone.title, style = textStyle(11.5f, FontWeight.SemiBold, 'n'), color = Color.White.copy(alpha = 0.9f), maxLines = 1)
    }
}

/** The drawable of a tone, from the iOS tone icons (tone_<id in snake case>). */
fun toneIcon(id: String): Int = when (id) {
    "humanize" -> R.drawable.tone_humanize; "translate" -> R.drawable.tone_translate; "fixGrammar" -> R.drawable.tone_fix_grammar
    "shorten" -> R.drawable.tone_shorten; "expand" -> R.drawable.tone_expand; "simplify" -> R.drawable.tone_simplify
    "bullets" -> R.drawable.tone_bullets; "emojify" -> R.drawable.kb_tone_emojify; "professional" -> R.drawable.tone_professional
    "email" -> R.drawable.tone_email; "formal" -> R.drawable.tone_formal; "diplomatic" -> R.drawable.tone_diplomatic
    "persuasive" -> R.drawable.tone_persuasive; "assertive" -> R.drawable.tone_assertive; "urgent" -> R.drawable.tone_urgent
    "casual" -> R.drawable.tone_casual; "funny" -> R.drawable.tone_funny; "friendly" -> R.drawable.tone_friendly
    "witty" -> R.drawable.tone_witty; "sarcastic" -> R.drawable.tone_sarcastic; "genZ" -> R.drawable.tone_gen_z
    "empathetic" -> R.drawable.tone_empathetic; "polite" -> R.drawable.tone_polite; "poetic" -> R.drawable.tone_poetic
    "excited" -> R.drawable.tone_excited; "confident" -> R.drawable.tone_confident; "romantic" -> R.drawable.tone_romantic
    "dramatic" -> R.drawable.tone_dramatic; "flirty" -> R.drawable.tone_flirty; "apologetic" -> R.drawable.tone_apologetic
    "storyteller" -> R.drawable.tone_storyteller; "oldEnglish" -> R.drawable.tone_old_english; "robot" -> R.drawable.tone_robot
    else -> R.drawable.kb_sparkle
}

// ---------- Keyboard Languages ----------

@Composable fun KeyboardLanguagesScreen(enabled: List<KeyboardLanguage>, appLanguage: AppLanguage, onToggle: (KeyboardLanguage, Boolean) -> Unit, onDone: () -> Unit) {
    val order = remember {
        val first = listOfNotNull(appLanguage.keyboard, KeyboardLanguage.ENGLISH, AppLanguage.forRegion(AppLanguage.deviceRegion)?.keyboard).distinct()
        first + KeyboardLanguage.entries.filter { it !in first }
    }
    GlowBackground(AppColors.onboardingBackground, centerY = 0.05f, alpha = 0.18f) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Column(Modifier.padding(start = 20.c(), end = 26.c(), top = 20.c())) {
                Row(verticalAlignment = Alignment.Top) {
                    Text("Keyboard Languages", style = textStyle(22f, FontWeight.Bold, 'c'), color = Color.White, modifier = Modifier.weight(1f), maxLines = 1)
                    Spacer(Modifier.width(12.c()))
                    DonePill(onDone)
                }
                VSpace(12.c())
                Text("Turn on the languages you type in. Hold 🌐 on the keyboard to switch between them.", style = textStyle(12f, ref = 'c'), color = AppColors.optionSubtitle)
            }
            Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.c()).padding(top = 20.c(), bottom = 16.c()).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.c())) {
                order.forEach { kb ->
                    val isOn = kb in enabled
                    val shape = RoundedCornerShape(12.c())
                    Row(Modifier.fillMaxWidth().height(66.c()).clip(shape).background(AppColors.optionSurface).border(1.dp, AppColors.optionBorder, shape)
                        .padding(start = 12.c(), end = 16.c()), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.c()).clip(RoundedCornerShape(10.c())).background(AppColors.optionTile), contentAlignment = Alignment.Center) {
                            Image(painterResource(AppLanguage.flagFor(kb)), null, Modifier.width(28.c()).height(24.c()))
                        }
                        Spacer(Modifier.width(12.c()))
                        Column(Modifier.weight(1f)) {
                            Text(kb.nativeName, style = textStyle(14f, FontWeight.Medium, 'c'), color = Color.White, maxLines = 1)
                            VSpace(5.c())
                            Text(if (kb == KeyboardLanguage.ENGLISH) "Always on" else if (isOn) "On ✓" else "Off", style = textStyle(10f, ref = 'c'), color = AppColors.optionSubtitle)
                        }
                        AppSwitch(isOn, { if (kb != KeyboardLanguage.ENGLISH) onToggle(kb, it) }, width = 42.c(), height = 25.c())
                    }
                }
            }
        }
    }
}
