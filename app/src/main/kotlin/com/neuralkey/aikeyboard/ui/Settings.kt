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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.neuralkey.aikeyboard.R
import com.neuralkey.aikeyboard.data.KeyboardAppearance
import com.neuralkey.core.ai.AiTone
import com.neuralkey.core.ai.AiToneCategory
import com.neuralkey.core.keyboard.KeyboardLanguage

/** Settings (iOS SettingsView): upgrade card, General, Support & Legal, Keyboard Appearance. */
@Composable fun SettingsScreen(
    primaryTone: String?,
    haptics: Boolean,
    language: String,
    appearance: KeyboardAppearance,
    isPremium: Boolean,
    onBack: () -> Unit,
    onUpgrade: () -> Unit,
    onTones: () -> Unit,
    onHaptics: (Boolean) -> Unit,
    onLanguage: () -> Unit,
    onRate: () -> Unit,
    onShare: () -> Unit,
    onPrivacy: () -> Unit,
    onSupport: () -> Unit,
    onAppearance: (KeyboardAppearance) -> Unit,
) {
    Column(Modifier.fillMaxSize().background(AppColors.homeBackground).statusBarsPadding().verticalScroll(rememberScrollState())
        .padding(horizontal = 11.5f.n()).padding(bottom = 32.n()).navigationBarsPadding()) {
        Row(Modifier.padding(top = 8.n()), verticalAlignment = Alignment.CenterVertically) {
            BackButton(onBack)
            Spacer(Modifier.width(12.n()))
            Text("Settings", style = textStyle(22.5f, FontWeight.Bold, 'n'), color = Color.White)
        }
        VSpace(15.n())
        if (!isPremium) UpgradeCard(onUpgrade)
        SectionLabel("General")
        Group {
            NavRow(R.drawable.icon_sliders, "AI Tone Adjustment", primaryTone, onClick = onTones)
            GroupDivider()
            ToggleSettingRow(R.drawable.icon_phone, "Haptic Feedback", haptics, onHaptics)
            GroupDivider()
            NavRow(R.drawable.icon_globe, "Change Language", language, onClick = onLanguage)
        }
        SectionLabel("Support & Legal")
        Group {
            NavRow(R.drawable.icon_star, "Rate Us", onClick = onRate)
            GroupDivider()
            NavRow(R.drawable.icon_share, "Share App", onClick = onShare)
            GroupDivider()
            NavRow(R.drawable.icon_shield, "Privacy Policy", onClick = onPrivacy)
            GroupDivider()
            NavRow(R.drawable.icon_external_link, "Contact Us", onClick = onSupport)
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
    Text(title, style = textStyle(11.5f, FontWeight.SemiBold, 'n'), color = AppColors.settingsSectionLabel,
        modifier = Modifier.padding(start = 8.n(), top = 19.4f.n(), bottom = 12.n()))
}

@Composable private fun Group(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.n())
    Column(Modifier.fillMaxWidth().clip(shape).background(AppColors.settingsSurface).border(1.dp, AppColors.settingsBorder, shape)) { content() }
}

@Composable private fun GroupDivider() { Box(Modifier.fillMaxWidth().height(1.dp).background(AppColors.settingsBorder)) }

@Composable private fun NavRow(icon: Int, title: String, value: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.n()).pressable(onClick = onClick).padding(start = 12.5f.n(), end = 13.n()), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(icon, 20.n(), AppColors.royal)
        Spacer(Modifier.width(10.n()))
        Text(title, style = textStyle(14f, FontWeight.Medium, 'n'), color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
        if (value != null) { Text(value, style = textStyle(12f, ref = 'n'), color = AppColors.settingsValue, maxLines = 1); Spacer(Modifier.width(5.n())) }
        AppIcon(R.drawable.icon_chevron_right, 14.n(), AppColors.settingsValue)
    }
}

@Composable private fun ToggleSettingRow(icon: Int, title: String, isOn: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(52.n()).padding(start = 12.5f.n(), end = 13.n()), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(icon, 20.n(), AppColors.royal)
        Spacer(Modifier.width(10.n()))
        Text(title, style = textStyle(14f, FontWeight.Medium, 'n'), color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
        AppSwitch(isOn, onChange, width = 42.n(), height = 25.n())
    }
}

@Composable private fun UpgradeCard(onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.n())
    Row(
        Modifier.fillMaxWidth().height(63.5f.n()).clip(shape).background(AppColors.settingsSurface)
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.Transparent)))
            .border(1.dp, Color.White.copy(alpha = 0.1f), shape).pressable(onClick = onClick).padding(start = 14.5f.n(), end = 14.n()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(29.5f.n()).clip(CircleShape).background(AppColors.brand), contentAlignment = Alignment.Center) { AppIcon(R.drawable.icon_crown, 15.n(), Color.White) }
        Spacer(Modifier.width(12.5f.n()))
        Column(Modifier.weight(1f)) {
            Text("Unlock Full Access", style = textStyle(14f, FontWeight.Bold, 'n'), color = Color.White, maxLines = 1)
            Text("Unlimited AI Rewrite & Ad Free", style = textStyle(10.5f, ref = 'n'), color = AppColors.settingsSecondary, maxLines = 1)
        }
        Row(Modifier.height(23.5f.n()).clip(RoundedCornerShape(8.n())).background(Color.White.copy(alpha = 0.1f)).padding(start = 11.n(), end = 9.n()),
            verticalAlignment = Alignment.CenterVertically) {
            Text("Upgrade", style = textStyle(10f, FontWeight.SemiBold, 'n'), color = Color.White, maxLines = 1)
            Spacer(Modifier.width(6.n()))
            AppIcon(R.drawable.icon_chevron_right, 12.n(), Color.White)
        }
    }
}

@Composable private fun AppearancePicker(selection: KeyboardAppearance, onSelect: (KeyboardAppearance) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(13.n())) {
        KeyboardAppearance.entries.forEach { a ->
            val selected = a == selection
            Column(Modifier.weight(1f).pressable { onSelect(a) }, horizontalAlignment = Alignment.CenterHorizontally) {
                val shape = RoundedCornerShape(16.n())
                Box(
                    Modifier.fillMaxWidth().height(84.n()).clip(shape)
                        .background(when (a) {
                            KeyboardAppearance.SYSTEM -> Brush.linearGradient(listOf(Color(0xFF1D293D), Color.Black))
                            KeyboardAppearance.DARK -> Brush.linearGradient(listOf(Color(0xFF1C1C1E), Color(0xFF1C1C1E)))
                            KeyboardAppearance.LIGHT -> Brush.linearGradient(listOf(Color(0xFFE6E5EA), Color(0xFFE6E5EA)))
                        })
                        .border(if (selected) 1.5f.n() else 1.dp, if (selected) AppColors.royal else Color.White.copy(alpha = 0.1f), shape),
                    contentAlignment = Alignment.Center,
                ) {
                    when (a) {
                        KeyboardAppearance.SYSTEM -> Box(Modifier.size(40.n()).clip(RoundedCornerShape(4.n())).background(Color(0xCC1D293D)), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(33.5f.n()).clip(RoundedCornerShape(2.n())).background(Color(0x8045556C)))
                        }
                        KeyboardAppearance.DARK -> AppIcon(R.drawable.icon_moon, 24.n(), Color(0xFF90A1B9))
                        KeyboardAppearance.LIGHT -> AppIcon(R.drawable.icon_sun, 24.n(), Color(0xFF62748E))
                    }
                }
                VSpace(8.n())
                Text(a.title, style = textStyle(11.5f, FontWeight.Medium, 'n'), color = if (selected) AppColors.royal else AppColors.settingsSecondary)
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
