package com.neuralkey.aikeyboard.ui

import android.view.Gravity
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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import kotlin.math.roundToInt

data class HomeState(
    val isEnabled: Boolean,
    val isSelected: Boolean,
    val rewritesLeft: Int,
    val isUnlimited: Boolean,
    val isLoadingReward: Boolean,
)

private val phrases = listOf("Neural Key" to "AI", "Unlock" to "AI Superpowers", "Type Less" to "Do More", "Thinking" to "Forward")

/** Home, laid out like the first app's: logo, rotating headline, a field to test the keyboard, setup rows, rewrites. */
@Composable fun HomeScreen(
    state: HomeState,
    nativeAd: @Composable () -> Unit,
    onPremium: () -> Unit,
    onMenu: () -> Unit,
    onEnable: () -> Unit,
    onSelect: () -> Unit,
    onSwitch: () -> Unit,
    onGetMore: () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(AppColors.homeBackground).clipToBounds()) {
        Image(painterResource(R.drawable.home_glow), null, Modifier.offset((-90).dp, (-180).dp).requiredSizeFromTop(240.old(), 382.old()), contentScale = ContentScale.FillBounds)
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 20.old())) {
                HomeHeader(onPremium, onMenu)
                Column(Modifier.padding(start = 13.old(), end = 10.old())) {
                    VSpace(10.old())
                    RotatingHeadline()
                    VSpace(5.old())
                    Text("Smart Typing. AI Powered.\nPerfectly Personalized.", style = oldTextStyle(12), color = AppColors.textSecondary)
                    VSpace(25.old())
                    Text("TEST YOUR KEYBOARD", style = oldTextStyle(10, FontWeight.Medium), color = AppColors.textSecondary)
                    VSpace(5.old())
                }
                KeyboardTestField()
                Text("SETUP", style = headingStyle(), color = Color.White, modifier = Modifier.padding(start = 12.old()))
                SetupCard(state, onEnable, onSelect, onSwitch, onGetMore, Modifier.padding(horizontal = 11.old()).padding(top = 7.old()))
                if (state.isUnlimited) AiHub()
            }
            // No ad on a phone held sideways, nor between the field and the keyboard on short screens: there is no room.
            val height = LocalConfiguration.current.screenHeightDp
            if (height >= 480 && !(height < 700 && WindowInsets.ime.getBottom(LocalDensity.current) > 0)) nativeAd()
        }
    }
}

@Composable private fun headingStyle() = TextStyle(fontFamily = SpaceGrotesk, fontWeight = FontWeight.Bold, fontSize = 14.sp, platformStyle = PlatformTextStyle(includeFontPadding = true))

/** Its real size even where the screen is smaller, starting at the top left. */
private fun Modifier.requiredSizeFromTop(width: Dp, height: Dp) = wrapContentSize(Alignment.TopStart, unbounded = true).size(width, height)

/** Takes [by] less room and moves up by it, like the first app's labels with a negative top margin. */
private fun Modifier.raised(by: Dp) = layout { measurable, constraints ->
    val p = measurable.measure(constraints)
    layout(p.width, (p.height - by.roundToPx()).coerceAtLeast(0)) { p.placeRelative(0, -by.roundToPx()) }
}

@Composable private fun HomeHeader(onPremium: () -> Unit, onMenu: () -> Unit) {
    // The first app hid the clock; here it stays, so the logo keeps clear of it.
    val top = maxOf(25.old(), WindowInsets.statusBars.asPaddingValues().calculateTopPadding())
    Row(Modifier.fillMaxWidth().padding(start = 8.old(), end = 12.dp, top = top).height(45.old()), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.home_logo), null, Modifier.size(45.old()))
        Text("Neural Key", style = oldTextStyle(12, FontWeight.Bold), color = Color.White, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 5.old()))
        HeaderButton(R.drawable.home_premium, "Premium", 36.dp + 8.old(), 36.dp, onPremium)
        Spacer(Modifier.width(10.old()))
        HeaderButton(R.drawable.home_menu, "Menu", 40.dp + 6.old(), 40.dp, onMenu)
    }
}

@Composable private fun HeaderButton(image: Int, label: String, size: Dp, imageSize: Dp, onClick: () -> Unit) {
    Box(Modifier.size(size).pressable(onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Image(painterResource(image), null, Modifier.size(imageSize))
    }
}

@Composable private fun RotatingHeadline() {
    var index by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(4_000); index = (index + 1) % phrases.size } }
    Box(Modifier.fillMaxWidth().clipToBounds()) {
        AnimatedContent(index, transitionSpec = {
            (slideInVertically(tween(600)) { it } + fadeIn(tween(600))) togetherWith (slideOutVertically(tween(600)) { -it } + fadeOut(tween(600)))
        }, label = "headline") { i ->
            val (primary, accent) = phrases[i]
            Text(buildAnnotatedString { append(primary); append(" "); withStyle(SpanStyle(color = AppColors.royal)) { append(accent) } },
                style = oldTextStyle(22, FontWeight.Bold), color = Color.White, maxLines = 1)
        }
    }
}

/** A real text field, so the user can try Neural Key here (it opens whatever keyboard is chosen). */
@Composable private fun KeyboardTestField() {
    // On short screens and in landscape the keyboard would cover the field: scroll it into view.
    val intoView = remember { BringIntoViewRequester() }
    val keyboardHeight = WindowInsets.ime.getBottom(LocalDensity.current)
    LaunchedEffect(keyboardHeight) { if (keyboardHeight > 0) { delay(60); intoView.bringIntoView() } }
    val size = 12 * LocalAppScale.current.old
    val density = LocalDensity.current
    val side = with(density) { 25.old().roundToPx() }
    val top = with(density) { 15.old().roundToPx() }
    val frame = ImageBitmap.imageResource(R.drawable.home_field)
    Box(Modifier.bringIntoViewRequester(intoView).fillMaxWidth().height(70.old()).drawBehind { drawFrame(frame) }) {
        AndroidView(factory = { ctx ->
            EditText(ctx).apply {
                background = null
                hint = "Type something..."
                setHintTextColor(0x80FFFFFF.toInt())
                setTextColor(0xE6FFFFFF.toInt())
                typeface = ResourcesCompat.getFont(ctx, R.font.sg_regular)
                isSingleLine = true
                imeOptions = EditorInfo.IME_ACTION_DONE
                gravity = Gravity.TOP or Gravity.START
                contentDescription = "Test your keyboard"
            }
        }, update = { it.textSize = size; it.setPadding(side, top, side, 0) }, modifier = Modifier.fillMaxSize())
    }
}

/** The glowing frame. Its ends keep their shape on wide screens; only the middle stretches. */
private fun DrawScope.drawFrame(image: ImageBitmap) {
    val scale = minOf(size.width / image.width, size.height / image.height * 1.1f)
    val end = 90
    val endWidth = (end * scale).roundToInt()
    val w = size.width.roundToInt()
    val h = size.height.roundToInt()
    fun piece(from: Int, width: Int, x: Int, toWidth: Int) =
        drawImage(image, IntOffset(from, 0), IntSize(width, image.height), IntOffset(x, 0), IntSize(toWidth, h), filterQuality = FilterQuality.Medium)
    piece(0, end, 0, endWidth)
    piece(end, image.width - 2 * end, endWidth, w - 2 * endWidth)
    piece(image.width - end, end, w - endWidth, endWidth)
}

@Composable private fun SetupCard(state: HomeState, onEnable: () -> Unit, onSelect: () -> Unit, onSwitch: () -> Unit, onGetMore: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Column(modifier.fillMaxWidth().clip(shape).background(AppColors.oldCard).border(1.dp, AppColors.oldCard, shape)) {
        SetupRow(R.drawable.home_enable, "Enable Keyboard", if (state.isEnabled) "Keyboard Enabled ✓" else "Step 1: System Settings", onEnable) { AppSwitch(state.isEnabled, { onEnable() }, width = 44.dp, height = 24.dp) }
        Divider()
        SetupRow(R.drawable.home_select, "Select Keyboard", if (state.isSelected) "Keyboard Selected ✓" else "Step 2: Set Default", onSelect, Modifier.alpha(if (state.isEnabled) 1f else 0.5f)) {
            AppSwitch(state.isSelected, { onSelect() }, width = 44.dp, height = 24.dp)
        }
        Divider()
        SetupRow(R.drawable.home_switch, "Switch Keyboard", "Switch Current Input Method", onSwitch) { Image(painterResource(R.drawable.home_next), null, Modifier.size(20.dp, 24.dp)) }
        if (state.isUnlimited) {
            Row(Modifier.fillMaxWidth().background(Color(0xFF44301B)).padding(10.old()), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.home_rewrites_pro), null, Modifier.size(35.dp))
                Text(buildAnnotatedString { append("You have "); withStyle(SpanStyle(color = Color(0xFFFFA325))) { append("Unlimited") }; append(" Pro Rewrites") },
                    style = oldTextStyle(12, FontWeight.Medium), color = Color.White, maxLines = 1, modifier = Modifier.padding(start = 7.old()))
            }
        } else {
            Divider()
            Row(Modifier.fillMaxWidth().background(Color(0x991A202C)).padding(10.old()), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.home_rewrites), null, Modifier.size(35.dp))
                Text(buildAnnotatedString { append("Rewrites left: "); withStyle(SpanStyle(color = AppColors.royal, fontWeight = FontWeight.Bold)) { append("${state.rewritesLeft}") } },
                    style = oldTextStyle(13, FontWeight.Medium), color = Color.White, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 7.old()))
                Row(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(AppColors.royal).pressable(enabled = !state.isLoadingReward, onClick = onGetMore)
                        .padding(horizontal = 7.old(), vertical = 3.old()),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Get More", style = headingStyle().copy(fontWeight = FontWeight.Medium, fontSize = 12.sp), color = Color(0xE6FFFFFF), maxLines = 1)
                    Spacer(Modifier.width(3.old()))
                    if (state.isLoadingReward) CircularProgressIndicator(Modifier.size(14.dp, 12.dp), color = Color.White, strokeWidth = 1.5.dp)
                    else Image(painterResource(R.drawable.home_watch_ad), null, Modifier.size(14.dp, 12.dp))
                }
            }
        }
    }
}

@Composable private fun Divider() { Box(Modifier.fillMaxWidth().height(1.dp).background(AppColors.oldDivider)) }

@Composable private fun SetupRow(image: Int, title: String, subtitle: String, onClick: () -> Unit, modifier: Modifier = Modifier, end: @Composable () -> Unit) {
    Row(modifier.fillMaxWidth().pressable(onClick = onClick).padding(10.old()), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(image), null, Modifier.size(35.dp))
        Column(Modifier.weight(1f).padding(start = 7.old(), end = 10.old()).raised(5.dp)) {
            Text(title, style = oldTextStyle(13, FontWeight.Medium), color = Color.White, maxLines = 1)
            Text(subtitle, style = oldTextStyle(9), color = AppColors.textSecondary, maxLines = 1)
        }
        end()
    }
}

/** What Premium gives, as the first app shows it to subscribers. */
@Composable private fun AiHub() {
    Text("AI Hub", style = headingStyle(), color = Color.White, modifier = Modifier.padding(start = 12.old(), top = 15.old()))
    Row(Modifier.padding(top = 7.old()).horizontalScroll(rememberScrollState()).padding(horizontal = 11.old()), horizontalArrangement = Arrangement.spacedBy(10.old())) {
        Image(painterResource(R.drawable.home_hub1), "Smart Rewrite: refine grammar instantly", Modifier.size(256.dp, 144.dp))
        Image(painterResource(R.drawable.home_hub2), "Tone Shift: adjust message tone", Modifier.size(256.dp, 144.dp))
        Image(painterResource(R.drawable.home_hub3), "Live Translate: real-time typing translation", Modifier.size(256.dp, 144.dp))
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
                else { Text("Get $moreAmount More Rewrites", style = textStyle(16f, FontWeight.SemiBold, 'n'), color = Color.White, maxLines = 1); Spacer(Modifier.width(6.dp)); Image(painterResource(R.drawable.home_watch_ad), null, Modifier.size(14.dp, 12.dp)) }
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
