package com.neuralkey.aikeyboard.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import com.neuralkey.aikeyboard.data.RewriteBalance

/** Upgrade to Premium, laid out like the first Android app's, with Play Billing prices when they are loaded. */
@Composable fun PremiumScreen(
    prices: Map<PremiumPlan, PlanPrice>,
    isPremium: Boolean,
    isBusy: Boolean,
    onClose: () -> Unit,
    /** Ads watched towards the free week; null when there are no ads to offer. */
    adsWatched: Int?,
    isAdLoading: Boolean,
    onWatchAd: () -> Unit,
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
    Box(Modifier.fillMaxSize().background(AppColors.premiumBackground)) {
        Image(painterResource(R.drawable.premium_bg), null, Modifier.fillMaxWidth().height(354.old()), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xB3050505), Color(0x99050505), Color(0xFF050505)))))
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            val screen = maxHeight
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).heightIn(min = screen), horizontalAlignment = Alignment.CenterHorizontally) {
                // The title sits a third down the picture; short screens give that room to the plans and the button.
                val rest = if (adsWatched != null) 455.old() else 400.old()
                Spacer(Modifier.height((screen - rest).coerceIn(40.old(), 235.old())))
                Text("Upgrade to Premium", style = oldTextStyle(19, FontWeight.Bold), color = Color.White)
                Text("Unlock All Features", style = oldTextStyle(11), color = Color.White)
                if (adsWatched != null) {
                    VSpace(12.old())
                    WatchAdButton(adsWatched, isAdLoading, onWatchAd)
                }
                VSpace(9.old())
                Column(Modifier.padding(horizontal = 13.old()), verticalArrangement = Arrangement.spacedBy(9.old())) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.old())) { Feature("Unlimited Rewrites", Modifier.weight(1f)); Feature("All AI Tones", Modifier.weight(1f)) }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.old())) { Feature("Unlimited Translation", Modifier.weight(1f)); Feature("100% Ad Free", Modifier.weight(1f)) }
                }
                VSpace(23.old())
                Row(Modifier.padding(horizontal = 15.old()), horizontalArrangement = Arrangement.spacedBy(10.old())) {
                    PremiumPlan.entries.forEach { p ->
                        PlanCard(p, prices[p]?.formatted ?: p.fallbackPrice, savings(p), showsBadge = p == PremiumPlan.MONTHLY, isSelected = p == plan, Modifier.weight(1f)) { plan = p }
                    }
                }
                VSpace(7.old())
                Text("Auto renewal, Cancel anytime", style = oldTextStyle(8), color = Color.White.copy(alpha = 0.7f))
                val price = prices[plan]
                val priceText = "${price?.formatted ?: plan.fallbackPrice}/${plan.unit}"
                val disclaimer = when {
                    isPremium -> "You have Premium."
                    price != null && price.hasFreeTrial -> "Free premium for ${price.trialText}! After that, $priceText.\nCancel anytime before the trial ends to avoid charges."
                    price != null -> "$priceText, renews automatically.\nCancel anytime in Google Play."
                    else -> "Free premium for ${plan.trialDays} days! After that, $priceText.\nCancel anytime before the trial ends to avoid charges."
                }
                Text(disclaimer, style = oldTextStyle(9), color = Color.White.copy(alpha = 0.7f), textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 15.old()).padding(top = 5.old()))
                VSpace(12.old())
                Box(Modifier.padding(horizontal = 10.old()).fillMaxWidth().height(38.old()).clip(RoundedCornerShape(12.old())).background(AppColors.brand)
                    .pressable(enabled = !isBusy) { if (isPremium) onManage() else onSubscribe(plan) }, contentAlignment = Alignment.Center) {
                    if (isBusy) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                    else Text(if (isPremium) "Manage Subscription" else "Subscribe Now", style = oldTextStyle(13, FontWeight.Medium), color = Color.White)
                }
                Spacer(Modifier.weight(1f).heightIn(min = 6.old()))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FooterLink("Restore", onRestore); LinkSeparator(); FooterLink("Terms of Use", onTerms); LinkSeparator(); FooterLink("Privacy Policy", onPrivacy)
                }
                VSpace(6.old())
            }
        }
        Box(Modifier.statusBarsPadding().padding(top = 4.old(), end = 8.old()).align(Alignment.TopEnd).size(34.old()).pressable(onClick = onClose), contentAlignment = Alignment.Center) {
            Box(Modifier.size(24.dp).clip(RoundedCornerShape(5.dp)).background(AppColors.premiumSurface), contentAlignment = Alignment.Center) {
                AppIcon(R.drawable.icon_close, 20.dp, Color.White)
            }
        }
    }
}

@Composable private fun WatchAdButton(watched: Int, isLoading: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.height(50.dp).clip(RoundedCornerShape(16.dp)).background(AppColors.brandReversed).pressable(enabled = !isLoading, onClick = onClick).padding(horizontal = 12.old()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(34.dp), contentAlignment = Alignment.Center) {
            if (isLoading) CircularProgressIndicator(Modifier.size(24.dp), color = Color.White, strokeWidth = 2.dp)
            else AppIcon(R.drawable.premium_ad, 34.dp, Color.White)
        }
        Column(Modifier.padding(start = 7.old())) {
            Text("Watch Ad to Unlock", style = oldTextStyle(13, FontWeight.Bold, tight = true), color = Color.White, maxLines = 1)
            Text("to get Premium for ${RewriteBalance.PREMIUM_DAYS} days ($watched/${RewriteBalance.PREMIUM_ADS})", style = oldTextStyle(8, tight = true), color = Color.White, maxLines = 1)
        }
    }
}

@Composable private fun FooterLink(title: String, onClick: () -> Unit) {
    Text(title, style = oldTextStyle(9).copy(textDecoration = TextDecoration.Underline), color = Color.White.copy(alpha = 0.7f),
        modifier = Modifier.pressable(onClick = onClick).padding(horizontal = 6.old(), vertical = 6.old()))
}

@Composable private fun LinkSeparator() { Box(Modifier.width(1.dp).height(8.old()).background(Color.White.copy(alpha = 0.5f))) }

@Composable private fun Feature(title: String, modifier: Modifier) {
    Row(modifier.height(30.dp).clip(RoundedCornerShape(8.dp)).background(AppColors.premiumSurface).padding(start = 12.old(), end = 4.old()), verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.premium_feature), null, Modifier.size(9.dp))
        Text(title, style = oldTextStyle(8, FontWeight.Medium), color = Color.White, maxLines = 1, modifier = Modifier.padding(start = 5.old()))
    }
}

@Composable private fun PlanCard(plan: PremiumPlan, price: String, savings: Int?, showsBadge: Boolean, isSelected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val surface = Color.White.copy(alpha = 0.2f)
    Box(modifier) {
        Column(
            Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(12.old())).then(if (isSelected) Modifier.background(AppColors.brand) else Modifier.background(surface)).pressable(onClick = onClick),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            VSpace(7.old())
            Text(plan.title, style = oldTextStyle(9, FontWeight.Bold), color = Color.White)
            Box(Modifier.padding(horizontal = 8.old()).padding(top = 7.old(), bottom = 9.old()).fillMaxWidth().height(1.dp).background(surface))
            Box(Modifier.padding(horizontal = 5.old()).fillMaxWidth().height(25.dp).clip(RoundedCornerShape(8.dp)).background(if (isSelected) Color.White else AppColors.premiumSurface), contentAlignment = Alignment.Center) {
                Text(buildAnnotatedString {
                    withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append("$price / ") }
                    append(plan.unit)
                }, style = oldTextStyle(8), color = if (isSelected) Color.Black else Color.White, maxLines = 1)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (savings != null) Text("$savings% Save", style = oldTextStyle(8), color = Color.White, maxLines = 1)
            }
        }
        Image(painterResource(if (isSelected) R.drawable.premium_radio_on else R.drawable.premium_radio_off), null, colorFilter = ColorFilter.tint(Color.White.copy(alpha = if (isSelected) 1f else 0.5f)), modifier = Modifier.align(Alignment.TopEnd).padding(5.old()).size(16.dp))
        if (showsBadge && savings != null) {
            Box(Modifier.align(Alignment.TopCenter).offset(y = (-9).dp).width(54.dp).height(18.dp).clip(CircleShape).background(AppColors.brandReversed), contentAlignment = Alignment.Center) {
                Text("$savings% OFF", style = oldTextStyle(7, FontWeight.Medium, tight = true), color = Color.White, maxLines = 1)
            }
        }
    }
}
