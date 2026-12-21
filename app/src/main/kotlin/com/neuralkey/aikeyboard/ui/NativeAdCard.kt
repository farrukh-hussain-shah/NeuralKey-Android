package com.neuralkey.aikeyboard.ui

import android.graphics.Color as AColor
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.neuralkey.aikeyboard.R

/** Home's native ad, laid out like the first app's: icon, Ad mark, headline, body and a wide blue button. */
@Composable fun NativeAdCard(ad: NativeAd) {
    val unit = LocalAppScale.current.old
    AndroidView(
        factory = { ctx ->
            val density = ctx.resources.displayMetrics.density
            fun px(v: Float) = (v * density).toInt()
            fun old(v: Float) = px(v * unit)
            val medium = ResourcesCompat.getFont(ctx, R.font.sg_medium) ?: Typeface.DEFAULT
            val semiBold = ResourcesCompat.getFont(ctx, R.font.sg_semi_bold) ?: Typeface.DEFAULT
            NativeAdView(ctx).apply {
                background = GradientDrawable().apply { setColor(0xFF1A1A1C.toInt()); cornerRadius = old(8f).toFloat(); setStroke(px(1f), 0xFF0D59F2.toInt()) }
                val edge = px(1f) + old(5f)
                val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(edge, edge, edge, edge) }
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val icon = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(old(43f), old(43f))
                    background = GradientDrawable().apply { setColor(0xFF222222.toInt()); cornerRadius = old(4f).toFloat() }
                    clipToOutline = true
                }
                val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = old(6f); marginEnd = old(4f) } }
                val titleRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val badge = TextView(ctx).apply {
                    text = "Ad"; textSize = 9f * unit; typeface = medium; includeFontPadding = false; setTextColor(AColor.WHITE)
                    background = GradientDrawable().apply { setColor(AColor.BLACK); cornerRadius = old(2f).toFloat() }
                    setPadding(px(4f), 0, px(4f), 0)
                }
                val headline = TextView(ctx).apply {
                    textSize = 13f; typeface = semiBold; includeFontPadding = false; setTextColor(AColor.WHITE); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = px(6f) }
                }
                titleRow.addView(badge); titleRow.addView(headline)
                val body = TextView(ctx).apply {
                    textSize = 11f; typeface = medium; setTextColor(AColor.WHITE); maxLines = 2; ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = px(2f) }
                }
                texts.addView(titleRow); texts.addView(body)
                val cta = Button(ctx).apply {
                    isAllCaps = false; textSize = 12f * unit; typeface = medium; setTextColor(AColor.WHITE); maxLines = 1; stateListAnimator = null
                    background = GradientDrawable().apply { setColor(0xFF0D59F2.toInt()); cornerRadius = px(7f).toFloat() }
                    setPadding(px(20f), 0, px(20f), 0)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, old(36f)).apply { topMargin = old(5f) }
                }
                row.addView(icon); row.addView(texts)
                column.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)); column.addView(cta)
                addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                iconView = icon; headlineView = headline; bodyView = body; callToActionView = cta
            }
        },
        update = { view ->
            (view.headlineView as TextView).text = ad.headline
            (view.bodyView as TextView).text = ad.body
            (view.callToActionView as Button).text = ad.callToAction ?: "Open"
            val iconView = view.iconView as ImageView
            ad.icon?.drawable?.let { iconView.setImageDrawable(it) } ?: iconView.setImageResource(R.drawable.app_logo)
            view.setNativeAd(ad)
        },
        modifier = Modifier.padding(5.old()).fillMaxWidth(),
    )
}

/** Holds the ad's place while it loads: the first app's blue blocks with a light passing over them. */
@Composable fun NativeAdPlaceholder() {
    val pass by rememberInfiniteTransition(label = "ad").animateFloat(-1f, 2f, infiniteRepeatable(tween(1_200, easing = LinearEasing)), label = "ad")
    val block = Color(0x660D59F2)
    val shape = RoundedCornerShape(8.old())
    val edge = with(LocalDensity.current) { 1.dp + 5.old() }
    Column(
        Modifier.padding(5.old()).fillMaxWidth().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val x = size.width * pass
                drawRect(Brush.linearGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Black, Color.Black.copy(alpha = 0.4f)), Offset(x - size.width / 2, 0f), Offset(x + size.width / 2, size.height / 2)), blendMode = BlendMode.DstIn)
            }
            .background(Color(0x0DFFFFFF), shape).border(1.dp, block, shape).padding(edge),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(43.old()).background(block, RoundedCornerShape(8.dp)))
            Column(Modifier.padding(start = 6.old())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Ad", style = oldTextStyle(9, FontWeight.Medium, tight = true), color = Color.White, modifier = Modifier.background(Color(0x80282E39)).padding(horizontal = 4.dp))
                    Box(Modifier.padding(start = 6.old()).fillMaxWidth().height(10.dp).background(block, RoundedCornerShape(4.dp)))
                }
                Box(Modifier.padding(top = 10.old()).fillMaxWidth().height(9.dp).background(block, RoundedCornerShape(4.dp)))
            }
        }
        Box(Modifier.padding(top = 5.old()).fillMaxWidth().height(36.old()).background(block, RoundedCornerShape(10.dp)))
    }
}
