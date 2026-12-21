package com.neuralkey.aikeyboard.ui

import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import com.neuralkey.aikeyboard.R
import kotlinx.coroutines.delay

data class HomeState(
    val isEnabled: Boolean,
    val isSelected: Boolean,
    val keyboardLanguages: String,
    val rewritesLeft: Int,
    val isUnlimited: Boolean,
    val isLoadingReward: Boolean,
)

private val phrases = listOf("Neural Key" to "AI", "Unlock" to "AI Superpowers", "Type Less" to "Do More", "Thinking" to "Forward", "Better" to "Replies")

/** Home (iOS HomeView): header, rotating headline, a field to test the keyboard, setup rows, rewrites. */
@Composable fun HomeScreen(
    state: HomeState,
    nativeAd: @Composable () -> Unit,
    onPremium: () -> Unit,
    onMenu: () -> Unit,
    onEnable: () -> Unit,
    onSelect: () -> Unit,
    onKeyboards: () -> Unit,
    onGetMore: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(AppColors.homeBackground)) {
        // Blue glow at the top-left, as on iOS.
        Box(Modifier.offset((-160).s(), (-260).s()).size(440.s()).background(Brush.radialGradient(listOf(AppColors.royal.copy(alpha = 0.22f), AppColors.royal.copy(alpha = 0.08f), Color.Transparent))))
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.n())) {
                HomeHeader(onPremium, onMenu)
                Column(Modifier.padding(horizontal = 16.n()).padding(top = 28.n())) {
                    RotatingHeadline()
                    VSpace(8.7f.n())
                    Text("Smart Typing. AI Powered.\nPerfectly Personalized.", style = textStyle(14f, ref = 'n', lineHeight = 17.5f), color = AppColors.homeTextSecondary)
                }
                Text("TEST YOUR KEYBOARD", style = textStyle(12f, FontWeight.Medium, 'n', tracking = -0.15f), color = AppColors.homeTextSecondary,
                    modifier = Modifier.padding(start = 15.5f.n(), top = 31.n()))
                KeyboardTestField(Modifier.padding(horizontal = 16.5f.n()).padding(top = 13.n()))
                Text("SETUP", style = textStyle(12f, FontWeight.Bold, 'n'), color = Color.White, modifier = Modifier.padding(start = 14.5f.n(), top = 32.n()))
                SetupCard(state, onEnable, onSelect, onKeyboards, onGetMore, Modifier.padding(horizontal = 12.5f.n()).padding(top = 8.n()))
            }
            // No ad between the field and the keyboard on short screens: there is only room for the field.
            val isShort = LocalConfiguration.current.screenHeightDp < 700
            if (!(isShort && WindowInsets.ime.getBottom(LocalDensity.current) > 0)) {
                Box(Modifier.padding(horizontal = 12.n(), vertical = 8.n())) { nativeAd() }
            }
        }
    }
}

@Composable private fun HomeHeader(onPremium: () -> Unit, onMenu: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 20.n(), end = 14.n(), top = 14.n()), verticalAlignment = Alignment.CenterVertically) {
        AppLogo(28.n(), 7.n())
        Text("Neural Key", style = textStyle(14f, FontWeight.Bold, 'n'), color = Color.White, modifier = Modifier.padding(start = 8.n()))
        Spacer(Modifier.weight(1f))
        CircleIconButton(R.drawable.icon_crown, 30.n(), 14.n(), AppColors.brand, onClick = onPremium)
        Spacer(Modifier.width(20.5f.n()))
        CircleIconButton(R.drawable.icon_menu, 32.n(), 15.n(), Brush.linearGradient(listOf(AppColors.controlSurface, AppColors.controlSurface)), onClick = onMenu)
    }
}

@Composable private fun RotatingHeadline() {
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(3_000); index = (index + 1) % phrases.size } }
    Box(Modifier.fillMaxWidth().clipToBounds()) {
        AnimatedContent(index, transitionSpec = {
            (slideInVertically(tween(600)) { it } + fadeIn(tween(600))) togetherWith (slideOutVertically(tween(600)) { -it } + fadeOut(tween(600)))
        }, label = "headline") { i ->
            val (primary, accent) = phrases[i]
            Text(buildAnnotatedString { append(primary); append(" "); withStyle(SpanStyle(color = AppColors.royal)) { append(accent) } },
                style = textStyle(25f, FontWeight.Bold, 'n'), color = Color.White, maxLines = 1)
        }
    }
}

/** A real text field, so the user can try Neural Key here (it opens whatever keyboard is chosen). */
@Composable private fun KeyboardTestField(modifier: Modifier) {
    val shape = RoundedCornerShape(12.n())
    // On short screens and in landscape the keyboard would cover the field: scroll it into view.
    val intoView = remember { BringIntoViewRequester() }
    val keyboardHeight = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(keyboardHeight) { if (keyboardHeight > 0) { delay(60); intoView.bringIntoView() } }
    Box(
        modifier.bringIntoViewRequester(intoView).fillMaxWidth().height(52.n()).clip(shape).background(AppColors.inputSurface)
            .border(1.5f.n(), Brush.horizontalGradient(listOf(AppColors.royal.copy(alpha = 0.6f), AppColors.cyan.copy(alpha = 0.6f))), shape)
            .padding(horizontal = 13.5f.n()),
        contentAlignment = Alignment.CenterStart,
    ) {
        AndroidView(factory = { ctx ->
            EditText(ctx).apply {
                background = null
                hint = "Type something..."
                setHintTextColor(AppColors.textPlaceholder.toArgb())
                setTextColor(Color.White.toArgb())
                textSize = 14f
                typeface = ResourcesCompat.getFont(ctx, R.font.sg_regular)
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_DONE
                setPadding(0, 0, 0, 0)
                contentDescription = "Test your keyboard"
            }
        }, modifier = Modifier.fillMaxWidth())
    }
}

@Composable private fun SetupCard(state: HomeState, onEnable: () -> Unit, onSelect: () -> Unit, onKeyboards: () -> Unit, onGetMore: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(12.n())
    Column(modifier.fillMaxWidth().clip(shape).background(AppColors.groupedSurface).border(1.dp, AppColors.groupedBorder, shape)) {
        ToggleRow(R.drawable.icon_toggle, "Enable Keyboard", if (state.isEnabled) "Keyboard Enabled ✓" else "Keyboard Disabled", state.isEnabled, onEnable)
        Divider()
        ToggleRow(R.drawable.icon_keyboard, "Select Keyboard", if (state.isSelected) "Neural Key Selected ✓" else "Not Selected", state.isSelected, onSelect)
        Divider()
        Row(Modifier.fillMaxWidth().height(60.n()).pressable(onClick = onKeyboards).padding(horizontal = 12.n()), verticalAlignment = Alignment.CenterVertically) {
            RowLabel(R.drawable.icon_globe, "Keyboard Languages", state.keyboardLanguages, Modifier.weight(1f))
            AppIcon(R.drawable.icon_chevron_right, 15.n(), AppColors.textSubdued)
        }
        Divider()
        Row(Modifier.fillMaxWidth().height(56.n()).background(AppColors.groupedFooter).padding(horizontal = 12.n()), verticalAlignment = Alignment.CenterVertically) {
            IconTile(R.drawable.icon_bolt)
            Spacer(Modifier.width(10.n()))
            Text(buildAnnotatedString {
                if (state.isUnlimited) { append("Rewrites: "); withStyle(SpanStyle(color = AppColors.royal)) { append("Unlimited") } }
                else { append("Rewrites left: "); withStyle(SpanStyle(color = AppColors.royal)) { append("${state.rewritesLeft}") } }
            }, style = textStyle(15f, FontWeight.Medium, 'n'), color = Color.White, maxLines = 1, modifier = Modifier.weight(1f))
            if (!state.isUnlimited) {
                Row(
                    Modifier.height(24.n()).clip(CircleShape).background(AppColors.royal).pressable(enabled = !state.isLoadingReward, onClick = onGetMore)
                        .padding(start = 8.5f.n(), end = 8.n()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.isLoadingReward) CircularProgressIndicator(Modifier.size(12.n()), color = Color.White, strokeWidth = 1.5.dp)
                    else {
                        Text("Get More", style = textStyle(10f, FontWeight.Medium, 'n'), color = Color.White, maxLines = 1)
                        Spacer(Modifier.width(4.n()))
                        AdMark()
                    }
                }
            }
        }
    }
}

@Composable fun AdMark() {
    Box(Modifier.width(13.n()).height(10.n()).border(0.8.dp, Color.White, RoundedCornerShape(2.n())), contentAlignment = Alignment.Center) {
        Text("AD", style = textStyle(5.5f, FontWeight.Bold, 'n'), color = Color.White, maxLines = 1)
    }
}

@Composable private fun Divider() { Box(Modifier.fillMaxWidth().height(1.dp).background(AppColors.groupedDivider)) }

@Composable private fun RowLabel(icon: Int, title: String, subtitle: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon)
        Spacer(Modifier.width(10.n()))
        Column {
            Text(title, style = textStyle(15f, FontWeight.Medium, 'n'), color = Color.White, maxLines = 1)
            Text(subtitle, style = textStyle(10.5f, ref = 'n'), color = AppColors.textSubdued, maxLines = 1)
        }
    }
}

@Composable private fun ToggleRow(icon: Int, title: String, subtitle: String, isOn: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(60.n()).pressable(onClick = onClick).padding(horizontal = 12.n()), verticalAlignment = Alignment.CenterVertically) {
        RowLabel(icon, title, subtitle, Modifier.weight(1f))
        AppSwitch(isOn, { onClick() }, width = 42.n(), height = 25.n())
    }
}

// ---------- Dialogs ----------

@Composable fun DialogScrim(onDismiss: (() -> Unit)?, content: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.62f))
            .pressable(enabled = onDismiss != null) { onDismiss?.invoke() },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.padding(horizontal = 28.n()).widthIn(max = 340.dp).pressable(enabled = true) {}) { content() }
    }
}

@Composable private fun DialogCard(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(28.n())
    Column(
        Modifier.fillMaxWidth().clip(shape).background(AppColors.groupedSurface)
            .background(Brush.radialGradient(listOf(AppColors.royal.copy(alpha = 0.26f), Color.Transparent), radius = 500f, center = androidx.compose.ui.geometry.Offset(400f, 0f)))
            .border(1.dp, Color.White.copy(alpha = 0.08f), shape).padding(24.n()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

@Composable fun RewardDialog(amount: Int, total: Int, moreAmount: Int, isLoadingAd: Boolean, onGetMore: () -> Unit, onClose: () -> Unit) {
    DialogScrim(onDismiss = if (isLoadingAd) null else onClose) {
        DialogCard {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF3B7BFF), AppColors.royal))), contentAlignment = Alignment.Center) {
                AppIcon(R.drawable.icon_bolt, 28.dp, Color.White)
            }
            VSpace(14.n())
            Text("Congratulations!", style = textStyle(22f, FontWeight.Bold, 'n', tracking = -0.3f), color = Color.White)
            VSpace(8.n())
            Text("$amount rewrites have been added to your account.", style = textStyle(14f, ref = 'n', lineHeight = 20f), color = AppColors.homeTextSecondary, textAlign = TextAlign.Center)
            VSpace(18.n())
            Row(Modifier.clip(CircleShape).background(Color.White.copy(alpha = 0.05f)).border(1.dp, Color.White.copy(alpha = 0.08f), CircleShape).padding(horizontal = 14.n(), vertical = 8.n()),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppIcon(R.drawable.icon_bolt, 14.dp, AppColors.royal)
                Text("Rewrites left", style = textStyle(14f, FontWeight.Medium, 'n'), color = AppColors.homeTextSecondary)
                Text("$total", style = textStyle(15f, FontWeight.Bold, 'n'), color = Color.White)
            }
            VSpace(22.n())
            Row(Modifier.fillMaxWidth().height(50.n()).clip(RoundedCornerShape(16.n())).background(AppColors.royal).pressable(enabled = !isLoadingAd, onClick = onGetMore),
                horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                if (isLoadingAd) CircularProgressIndicator(Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                else { Text("Get $moreAmount More Rewrites", style = textStyle(16f, FontWeight.SemiBold, 'n'), color = Color.White, maxLines = 1); Spacer(Modifier.width(6.dp)); AdMark() }
            }
            VSpace(4.n())
            Box(Modifier.fillMaxWidth().height(44.n()).pressable(enabled = !isLoadingAd, onClick = onClose), contentAlignment = Alignment.Center) {
                Text("Done", style = textStyle(14f, FontWeight.Medium, 'n'), color = AppColors.homeTextSecondary)
            }
        }
    }
}

@Composable fun UpdateDialog(versionName: String, isForced: Boolean, onUpdate: () -> Unit, onLater: () -> Unit) {
    DialogScrim(onDismiss = null) {
        DialogCard {
            Box(Modifier.size(64.dp).clip(CircleShape).background(Brush.linearGradient(listOf(Color(0xFF3B7BFF), AppColors.royal))), contentAlignment = Alignment.Center) {
                AppIcon(R.drawable.icon_arrow_right, 26.dp, Color.White, Modifier.offset(y = 0.dp))
            }
            VSpace(14.n())
            Text("New update available", style = textStyle(22f, FontWeight.Bold, 'n', tracking = -0.3f), color = Color.White, textAlign = TextAlign.Center)
            VSpace(8.n())
            Text(
                if (isForced) "Version $versionName is required to keep using Neural Key. Please update to continue."
                else "Version $versionName is ready with improvements and fixes.",
                style = textStyle(14f, ref = 'n', lineHeight = 20f), color = AppColors.homeTextSecondary, textAlign = TextAlign.Center,
            )
            VSpace(22.n())
            Box(Modifier.fillMaxWidth().height(50.n()).clip(RoundedCornerShape(16.n())).background(AppColors.royal).pressable(onClick = onUpdate), contentAlignment = Alignment.Center) {
                Text("Update Now", style = textStyle(16f, FontWeight.SemiBold, 'n'), color = Color.White)
            }
            if (!isForced) {
                VSpace(4.n())
                Box(Modifier.fillMaxWidth().height(44.n()).pressable(onClick = onLater), contentAlignment = Alignment.Center) {
                    Text("Later", style = textStyle(14f, FontWeight.Medium, 'n'), color = AppColors.homeTextSecondary)
                }
            }
        }
    }
}

@Composable fun AdLoadingDialog() {
    DialogScrim(onDismiss = null) {
        Row(Modifier.clip(RoundedCornerShape(16.n())).background(Color(0xFF050608)).border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.n())).padding(20.n()),
            verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(20.dp), color = AppColors.royal, strokeWidth = 2.dp)
            Spacer(Modifier.width(12.dp))
            Text("Loading ad...", style = textStyle(13f, FontWeight.Bold, 'n'), color = Color.White)
        }
    }
}

@Composable fun Toast(message: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(message != null, modifier, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
        Text(message.orEmpty(), style = textStyle(14f, FontWeight.Medium, 'n'), color = Color.White, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp).clip(CircleShape).background(AppColors.groupedSurface).border(1.dp, Color.White.copy(alpha = 0.1f), CircleShape)
                .padding(horizontal = 18.dp, vertical = 12.dp))
    }
}
