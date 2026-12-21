package com.neuralkey.aikeyboard.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neuralkey.aikeyboard.R

/** The iOS app's colors (Shared/DesignSystem/Tokens/AppColor.swift). The app screens are dark. */
object AppColors {
    val primary = Color(0xFF0F5BF5)
    val primaryBright = Color(0xFF1462FF)
    val royal = Color(0xFF0D59F2)
    val cyan = Color(0xFF06B6D4)
    val tagline = Color(0xFF3B76FF)
    val soft = Color(0xFF6B9BFF)
    val pale = Color(0xFF8FB4FF)
    val textPrimary = Color.White
    val textSecondary = Color(0xFF94A3B8)
    val textTertiary = Color(0xFF8593A8)
    val homeTextSecondary = Color(0xFFA9B2C2)
    val textMuted = Color(0xFFB6C0CF)
    val textSubdued = Color(0xFFA6ADB9)
    val textPlaceholder = Color(0xFF8E8E93)
    val splashBackground = Color(0xFF0D121C)
    val onboardingBackground = Color(0xFF06080D)
    val homeBackground = Color(0xFF050505)
    val cardSurface = Color(0xFF121519)
    val cardBorder = Color(0xFF23272E)
    val iconTile = Color(0xFF1C2331)
    val selectedSurface = Color(0xFF131C2E)
    val groupedSurface = Color(0xFF15181E)
    val groupedBorder = Color(0xFF212124)
    val groupedDivider = Color(0xFF24272D)
    val progressTrack = Color(0xFF1C2331)
    val indicatorInactive = Color(0xFF2A3344)
    val stepConnector = Color(0xFF232C3B)
    val stepConnectorCompleted = Color(0xFF1F3F8A)
    val stepCompleted = Color(0xFF12244A)
    val stepPendingBorder = Color(0xFF2F394A)
    val switchTrackOff = Color(0xFF282E39)
    val optionSurface = Color(0xFF111113)
    val optionBorder = Color(0xFF232329)
    val optionSurfaceSelected = Color(0xFF101C32)
    val optionTile = Color(0xFF202125)
    val optionSubtitle = Color(0xFFA3A7B0)
    val optionSubtitleSelected = Color(0xFFB4C7EC)
    val radioBorder = Color(0xFF656973)
    /** Cards of Home and the side menu. */
    val oldCard = Color(0x80282E39)
    val oldDivider = Color(0x1A9CA6BA)
    val settingsSurface = Color(0xFF161920)
    val settingsBorder = Color.White.copy(alpha = 0.05f)
    val settingsSectionLabel = Color.White.copy(alpha = 0.6f)
    val settingsSecondary = Color.White.copy(alpha = 0.5f)
    val settingsValue = Color.White.copy(alpha = 0.4f)
    val tonesBackground = Color(0xFF050507)
    val tonesSubtitle = Color(0xFFDBEAFE).copy(alpha = 0.6f)
    val toneAccent = Color(0xFF60A5FA)
    val toneChipSurface = Color(0xFF141419).copy(alpha = 0.6f)
    val toneChipBorder = Color(0xFF007FFF).copy(alpha = 0.2f)
    val toneChipBorderSelected = Color(0xFF007FFF).copy(alpha = 0.8f)
    val premiumBackground = Color(0xFF050505)
    val premiumSurface = Color.White.copy(alpha = 0.1f)
    val premiumFinePrint = Color(0xFF666666)
    val adBadge = Color(0xFFFEA613)
    val brand = Brush.horizontalGradient(listOf(royal, cyan))
    val brandReversed = Brush.horizontalGradient(listOf(cyan, royal))
}

val SpaceGrotesk = FontFamily(
    Font(R.font.sg_regular, FontWeight.Normal),
    Font(R.font.sg_medium, FontWeight.Medium),
    Font(R.font.sg_semi_bold, FontWeight.SemiBold),
    Font(R.font.sg_bold, FontWeight.Bold),
)

/** Sizes from the iOS designs are scaled by screen width, like AppScale (standard 390, compact 375, narrow 360). */
class AppScale(val width: Float) {
    private fun f(ref: Float) = (width / ref).coerceIn(0.82f, 1.3f)
    val standard = f(390f)
    val compact = f(375f)
    val narrow = f(360f)
    /** The first app's own unit (its "sdp" and "ssp"): 1 on a 300 dp wide phone, growing in steps of 30 dp. */
    val old = ((width / 30f).toInt() * 30 / 300f).coerceIn(1f, 1.56f)
}

val LocalAppScale = staticCompositionLocalOf { AppScale(390f) }

@Composable fun ProvideAppScale(content: @Composable () -> Unit) {
    // In landscape a phone keeps its portrait sizes: its long side would blow everything up.
    val width = LocalConfiguration.current.let { minOf(it.screenWidthDp, it.smallestScreenWidthDp) }.toFloat()
    val scale = remember(width) { AppScale(width) }
    CompositionLocalProvider(LocalAppScale provides scale, content = content)
}

/** Design points to dp: [s] standard, [c] compact, [n] narrow. */
@Composable fun Float.s(): Dp = (this * LocalAppScale.current.standard).dp
@Composable fun Float.c(): Dp = (this * LocalAppScale.current.compact).dp
@Composable fun Float.n(): Dp = (this * LocalAppScale.current.narrow).dp
/** The first app's sdp, for Home and the side menu, which copy its layout. */
@Composable fun Int.old(): Dp = (this * LocalAppScale.current.old).dp
@Composable fun Int.s(): Dp = toFloat().s()
@Composable fun Int.c(): Dp = toFloat().c()
@Composable fun Int.n(): Dp = toFloat().n()

@Composable fun textStyle(size: Float, weight: FontWeight = FontWeight.Normal, ref: Char = 's', tracking: Float = 0f, lineHeight: Float? = null): TextStyle {
    val scale = LocalAppScale.current
    val factor = when (ref) { 'c' -> scale.compact; 'n' -> scale.narrow; else -> scale.standard }
    return TextStyle(
        fontFamily = SpaceGrotesk,
        fontWeight = weight,
        fontSize = (size * factor).sp,
        letterSpacing = if (tracking == 0f) TextUnit.Unspecified else (tracking * factor).sp,
        lineHeight = lineHeight?.let { (it * factor).sp } ?: TextUnit.Unspecified,
    )
}

/** Text of the first app: its ssp sizes, with Android's own space above and below the letters unless [tight]. */
@Composable fun oldTextStyle(size: Int, weight: FontWeight = FontWeight.Normal, tight: Boolean = false): TextStyle = TextStyle(
    fontFamily = SpaceGrotesk, fontWeight = weight, fontSize = (size * LocalAppScale.current.old).sp,
    platformStyle = PlatformTextStyle(includeFontPadding = !tight),
)

/** Shrinks a little while pressed, like the iOS PressableButtonStyle. */
@Composable fun Modifier.pressable(enabled: Boolean = true, role: Role = Role.Button, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(stiffness = 800f), label = "press")
    return this.scale(scale).clickable(source, indication = null, enabled = enabled, role = role, onClick = onClick)
}

@Composable fun AppIcon(id: Int, size: Dp, tint: Color, modifier: Modifier = Modifier) {
    Icon(painterResource(id), contentDescription = null, tint = tint, modifier = modifier.size(size))
}

@Composable fun AppLogo(size: Dp, corner: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.app_logo), contentDescription = null, modifier = modifier.size(size).clip(RoundedCornerShape(corner)))
}

/** "Better replies," in white then "one tap away." in blue. */
@Composable fun TwoToneHeadline(primary: String, accent: String, modifier: Modifier = Modifier) {
    Text(
        buildAnnotatedString {
            append(primary); append(" ")
            withStyle(SpanStyle(color = AppColors.primary)) { append(accent) }
        },
        style = textStyle(34f, FontWeight.Bold, tracking = -0.34f, lineHeight = 38f),
        color = AppColors.textPrimary,
        modifier = modifier,
    )
}

/** The wide gradient button at the bottom of onboarding (and Premium). */
@Composable fun PrimaryButton(title: String, modifier: Modifier = Modifier, trailingIcon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier.fillMaxWidth().height(56.s()).clip(RoundedCornerShape(16.s())).background(AppColors.brand)
            .pressable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.s())) {
            Text(title, style = textStyle(17f, FontWeight.SemiBold), color = Color.White, maxLines = 1)
            if (trailingIcon != null) AppIcon(trailingIcon, 18.s(), Color.White)
        }
    }
}

/** The small square tile behind a row's icon (onboarding cards, Home's setup rows). */
@Composable fun IconTile(icon: Int, size: Dp = 36.n(), iconSize: Dp = 18.n(), tile: Color = AppColors.iconTile, tint: Color = AppColors.soft) {
    Box(Modifier.size(size).clip(RoundedCornerShape(10.n())).background(tile), contentAlignment = Alignment.Center) {
        AppIcon(icon, iconSize, tint)
    }
}

/** An iOS-like switch: blue track when on, a white knob that slides. */
@Composable fun AppSwitch(checked: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, width: Dp = 46.n(), height: Dp = 28.n()) {
    val progress by animateFloatAsState(if (checked) 1f else 0f, spring(dampingRatio = 0.75f, stiffness = 600f), label = "switch")
    val knob = height - 4.dp
    Box(
        modifier.width(width).height(height).clip(CircleShape)
            .background(lerpColor(AppColors.switchTrackOff, AppColors.royal, progress))
            .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Switch) { onChange(!checked) },
    ) {
        Box(
            Modifier.padding(2.dp).offset(x = (width - knob - 4.dp) * progress).size(knob).clip(CircleShape).background(Color.White),
        )
    }
}

fun lerpColor(a: Color, b: Color, t: Float) = Color(
    red = a.red + (b.red - a.red) * t, green = a.green + (b.green - a.green) * t,
    blue = a.blue + (b.blue - a.blue) * t, alpha = a.alpha + (b.alpha - a.alpha) * t,
)

/** A soft blue glow on a dark screen (splash, onboarding, language lists). */
@Composable fun GlowBackground(base: Color, glow: Color = AppColors.primary, centerY: Float = 0.43f, radiusRatio: Float = 0.77f, alpha: Float = 0.26f, content: @Composable BoxScope.() -> Unit) {
    Box(
        Modifier.fillMaxSize().background(base).drawBehind {
            val center = Offset(size.width / 2, size.height * centerY)
            val radius = size.width * radiusRatio
            val stops = (0..16).map { i -> val p = i / 16f; val fall = (1 - p) * (1 - p) * (1 + 2 * p); (p * 0.72f) to glow.copy(alpha = alpha * fall) }.toTypedArray()
            drawCircle(Brush.radialGradient(
                *stops,
                center = center, radius = radius,
            ), radius = radius, center = center)
        },
        content = content,
    )
}

/** The page dots of onboarding: the current one is a long blue capsule. */
@Composable fun PageIndicator(count: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.s())) {
        repeat(count) { i ->
            val w by animateFloatAsState(if (i == current) 24f else 6f, spring(dampingRatio = 0.82f), label = "dot")
            Box(Modifier.height(6.s()).width(w.s()).clip(CircleShape).background(if (i == current) AppColors.primary else AppColors.indicatorInactive))
        }
    }
}

/** "Done" on a small gradient pill (language lists). */
@Composable fun DonePill(onClick: () -> Unit) {
    Box(Modifier.width(62.c()).height(27.c()).clip(RoundedCornerShape(10.c())).background(AppColors.brand).pressable(onClick = onClick), contentAlignment = Alignment.Center) {
        Text("Done", style = textStyle(12f, FontWeight.SemiBold, 'c'), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable fun Modifier.card(shape: Shape, fill: Color, border: Color): Modifier = this.clip(shape).background(fill).border(1.dp, border, shape)

@Composable fun VSpace(dp: Dp) = Spacer(Modifier.height(dp))
