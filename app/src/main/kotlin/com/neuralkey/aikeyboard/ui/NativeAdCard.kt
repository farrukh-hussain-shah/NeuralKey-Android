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
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.res.ResourcesCompat
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView
import com.neuralkey.aikeyboard.R

/** Home's native ad, drawn like the iOS card: icon, AD badge, headline, body and a blue button. */
@Composable fun NativeAdCard(ad: NativeAd) {
    AndroidView(
        factory = { ctx ->
            val density = ctx.resources.displayMetrics.density
            fun px(v: Float) = (v * density).toInt()
            val medium = ResourcesCompat.getFont(ctx, R.font.sg_medium) ?: Typeface.DEFAULT
            val regular = ResourcesCompat.getFont(ctx, R.font.sg_regular) ?: Typeface.DEFAULT
            NativeAdView(ctx).apply {
                background = GradientDrawable().apply { setColor(0xFF111113.toInt()); cornerRadius = px(14f).toFloat(); setStroke(px(1f), 0x1A12C0C0) }
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(12f), px(10f), px(12f), px(10f)) }
                val icon = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(px(44f), px(44f))
                    background = GradientDrawable().apply { setColor(0xFF222222.toInt()); cornerRadius = px(10f).toFloat() }
                    clipToOutline = true
                }
                val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = px(10f); marginEnd = px(10f) } }
                val titleRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val badge = TextView(ctx).apply {
                    text = "AD"; textSize = 8f; typeface = medium; setTextColor(0xFF0D0D0D.toInt())
                    background = GradientDrawable().apply { setColor(0xFFFEA613.toInt()); cornerRadius = px(3f).toFloat() }
                    setPadding(px(4f), px(1f), px(4f), px(1f))
                }
                val headline = TextView(ctx).apply {
                    textSize = 15f; typeface = medium; setTextColor(AColor.WHITE); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = px(6f) }
                }
                titleRow.addView(badge); titleRow.addView(headline)
                val body = TextView(ctx).apply { textSize = 12f; typeface = regular; setTextColor(0xFFA9B2C2.toInt()); maxLines = 2; ellipsize = TextUtils.TruncateAt.END }
                texts.addView(titleRow); texts.addView(body)
                val cta = Button(ctx).apply {
                    isAllCaps = false; textSize = 13f; typeface = medium; setTextColor(AColor.WHITE); minWidth = 0; minimumWidth = 0
                    background = GradientDrawable().apply { setColor(0xFF0D59F2.toInt()); cornerRadius = px(10f).toFloat() }
                    setPadding(px(14f), 0, px(14f), 0)
                    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, px(36f))
                }
                row.addView(icon); row.addView(texts); row.addView(cta)
                addView(row)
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
        modifier = Modifier.fillMaxWidth().height(70.dp),
    )
}
