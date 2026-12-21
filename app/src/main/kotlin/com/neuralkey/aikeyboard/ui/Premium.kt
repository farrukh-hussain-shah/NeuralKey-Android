package com.neuralkey.aikeyboard.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.neuralkey.aikeyboard.R
import com.neuralkey.aikeyboard.data.PlanPrice
import com.neuralkey.aikeyboard.data.PremiumPlan

/** Upgrade to Premium (iOS PremiumView), with Play Billing prices when they are loaded. */
@Composable fun PremiumScreen(
    prices: Map<PremiumPlan, PlanPrice>,
    isPremium: Boolean,
    isBusy: Boolean,
    onClose: () -> Unit,
    onSubscribe: (PremiumPlan) -> Unit,
    onManage: () -> Unit,
    onRestore: () -> Unit,
    onTerms: () -> Unit,
    onPrivacy: () -> Unit,
) {
    var plan by remember { mutableStateOf(PremiumPlan.MONTHLY) }
    val weeklyMicros = prices[PremiumPlan.WEEKLY]?.micros
    fun savings(p: PremiumPlan): Int? {
        val price = prices[p]
        if (price == null || weeklyMicros == null || weeklyMicros <= 0) return when (p) { PremiumPlan.MONTHLY -> 53; PremiumPlan.YEARLY -> 87; else -> null }
        if (p == PremiumPlan.WEEKLY) return null
        val percent = ((1 - (price.micros / p.weeks) / weeklyMicros) * 100).toInt()
        return percent.takeIf { it > 0 }
    }
    Box(Modifier.fillMaxSize().background(AppColors.premiumBackground).drawBehind {
        val c = Offset(size.width / 2, size.height * 0.12f)
        drawCircle(Brush.radialGradient(listOf(AppColors.royal.copy(alpha = 0.55f), AppColors.royal.copy(alpha = 0.12f), Color.Transparent), c, size.width * 0.9f), size.width * 0.9f, c)
    }) {
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        // Short screens give up the space above the title, so Subscribe is on screen without scrolling.
        val top = (maxHeight - 530.c()).coerceIn(40.c(), 180.c())
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.height(top))
            Row(verticalAlignment = Alignment.Top) {
                Text("Upgrade to Premium", style = textStyle(26f, FontWeight.Bold, 'c'), color = Color.White)
                AppIcon(R.drawable.premium_sparkles, 21.c(), Color(0xFFFCCE38), Modifier.offset(y = (-4).c()))
            }
            VSpace(3.c())
            Text("Unlock All Features", style = textStyle(14f, ref = 'c', tracking = -0.6f), color = Color.White)
            VSpace(20.c())
            FeatureGrid(Modifier.padding(start = 17.c(), end = 13.c()))
            VSpace(39.c())
            Row(Modifier.padding(horizontal = 18.c()), horizontalArrangement = Arrangement.spacedBy(13.5f.c())) {
                PremiumPlan.entries.forEach { p ->
                    PlanCard(p, prices[p]?.formatted ?: p.fallbackPrice, savings(p), showsBadge = p == PremiumPlan.MONTHLY, isSelected = p == plan, Modifier.weight(1f)) { plan = p }
                }
            }
            VSpace(16.8f.c())
            Text("Auto renewal, Cancel anytime", style = textStyle(9.5f, FontWeight.Light, 'c'), color = AppColors.premiumFinePrint)
            Spacer(Modifier.height(24.c()))
            val price = prices[plan]
            val priceText = "${price?.formatted ?: plan.fallbackPrice}/${plan.unit}"
            val disclaimer = when {
                isPremium -> "You have Premium."
                price != null && price.hasFreeTrial -> "Free premium for ${price.trialText}! After that, $priceText.\nCancel anytime before the trial ends to avoid charges."
                price != null -> "$priceText, renews automatically.\nCancel anytime in Google Play."
                else -> "Free premium for ${plan.trialDays} days! After that, $priceText.\nCancel anytime before the trial ends to avoid charges."
            }
            Text(disclaimer, style = textStyle(11f, ref = 'c', lineHeight = 16f), color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 24.c()))
            VSpace(18.8f.c())
            Box(Modifier.padding(horizontal = 16.c()).fillMaxWidth().height(56.c()).clip(RoundedCornerShape(16.c())).background(AppColors.brand)
                .pressable(enabled = !isBusy) { if (isPremium) onManage() else onSubscribe(plan) }, contentAlignment = Alignment.Center) {
                if (isBusy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                else Text(if (isPremium) "Manage Subscription" else "Subscribe Now", style = textStyle(16f, FontWeight.SemiBold, 'c', tracking = -0.65f), color = Color.White)
            }
            VSpace(20.4f.c())
            Row(verticalAlignment = Alignment.CenterVertically) {
                FooterLink("Restore", onRestore); LinkSeparator(); FooterLink("Terms of Use", onTerms); LinkSeparator(); FooterLink("Privacy Policy", onPrivacy)
            }
            VSpace(14.7f.c())
        }
        }
        Box(Modifier.statusBarsPadding().padding(top = 8.c(), end = 16.c()).align(Alignment.TopEnd).size(34.c()).pressable(onClick = onClose), contentAlignment = Alignment.Center) {
            Box(Modifier.size(24.c()).clip(RoundedCornerShape(5.c())).background(AppColors.premiumSurface), contentAlignment = Alignment.Center) {
                AppIcon(R.drawable.icon_close, 20.c(), Color.White)
            }
        }
    }
}

@Composable private fun FooterLink(title: String, onClick: () -> Unit) {
    Text(title, style = textStyle(10f, ref = 'c').copy(textDecoration = TextDecoration.Underline), color = Color.White.copy(alpha = 0.7f),
        modifier = Modifier.pressable(onClick = onClick).padding(horizontal = 6.c(), vertical = 6.c()))
}

@Composable private fun LinkSeparator() { Box(Modifier.width(1.c()).height(7.c()).background(Color.White.copy(alpha = 0.5f))) }

@Composable private fun FeatureGrid(modifier: Modifier) {
    val features = listOf("Unlimited AI Rewrites", "Unlimited Translation", "100% Ad Free")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.c())) {
        features.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.c())) {
                row.forEach { Feature(it, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable private fun Feature(title: String, modifier: Modifier) {
    Row(modifier.height(27.c()).clip(RoundedCornerShape(8.c())).background(AppColors.premiumSurface).padding(start = 13.c()), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(R.drawable.premium_feature_bullet, 11.c(), AppColors.cyan)
        Spacer(Modifier.width(7.c()))
        Text(title, style = textStyle(10f, FontWeight.Medium, 'c', tracking = -0.55f), color = Color.White, maxLines = 1)
    }
}

@Composable private fun PlanCard(plan: PremiumPlan, price: String, savings: Int?, showsBadge: Boolean, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.c())
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().height(113.c()).clip(shape)
                .background(if (isSelected) AppColors.brand else Brush.linearGradient(listOf(AppColors.premiumSurface, AppColors.premiumSurface)))
                .pressable(onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VSpace(11.5f.c())
            Text(plan.title, style = textStyle(12f, FontWeight.SemiBold, 'c'), color = Color.White)
            VSpace(11.9f.c())
            Box(Modifier.padding(horizontal = 12.c()).fillMaxWidth().height(0.5f.c()).background(Color.White.copy(alpha = 0.2f)))
            VSpace(11.75f.c())
            val pill by animateColorAsState(if (isSelected) Color.White else AppColors.premiumSurface, label = "pill")
            Box(Modifier.padding(horizontal = 8.c()).fillMaxWidth().height(26.c()).clip(RoundedCornerShape(8.c())).background(pill), contentAlignment = Alignment.Center) {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium)) { append(price) }
                    withStyle(SpanStyle(fontSize = textStyle(8f, ref = 'c').fontSize)) { append(" / ${plan.unit}") }
                }, style = textStyle(11f, ref = 'c'), color = if (isSelected) Color.Black else Color.White, maxLines = 1)
            }
            VSpace(12.6f.c())
            if (savings != null) Text(buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append("$savings% ") }
                withStyle(SpanStyle(fontSize = textStyle(8f, ref = 'c').fontSize)) { append("Save") }
            }, style = textStyle(10f, ref = 'c'), color = Color.White, maxLines = 1)
        }
        // Radio
        Box(Modifier.align(Alignment.TopEnd).padding(top = 8.3f.c(), end = 8.1f.c()).size(12.5f.c()).clip(CircleShape)
            .border(1.25f.c(), if (isSelected) Color.White.copy(alpha = 0.3f) else AppColors.royal.copy(alpha = 0.3f), CircleShape), contentAlignment = Alignment.Center) {
            if (isSelected) Box(Modifier.size(7.5f.c()).clip(CircleShape).background(Color.White))
        }
        if (showsBadge && savings != null) {
            Box(Modifier.align(Alignment.TopCenter).offset(y = (-9).c()).width(54.c()).height(18.c()).clip(CircleShape).background(AppColors.brandReversed), contentAlignment = Alignment.Center) {
                Text("$savings% OFF", style = textStyle(8f, ref = 'c', tracking = 0.3f), color = Color.White, maxLines = 1)
            }
        }
    }
}
