package com.neuralkey.aikeyboard.ime

import android.app.Dialog
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.neuralkey.aikeyboard.R
import com.neuralkey.core.ai.RewriteLanguage

/**
 * The first AI Keyboard's language chooser for Improve and Translate: a tall window over the app and the keyboard.
 * It hangs on the keyboard's own window and never takes the focus, so the app's text field keeps it.
 */
class LanguageWindow<T>(private val ime: T) where T : InputMethodService, T : LifecycleOwner, T : ViewModelStoreOwner, T : SavedStateRegistryOwner {
    private var dialog: Dialog? = null
    val isOpen: Boolean get() = dialog != null

    fun show(anchor: View, theme: KbTheme, languages: List<RewriteLanguage>, selected: RewriteLanguage, onSelect: (RewriteLanguage) -> Unit) {
        close()
        val token = anchor.windowToken ?: return
        val d = Dialog(ime, android.R.style.Theme_Translucent_NoTitleBar)
        val content = ComposeView(ime).apply {
            setContent { KbTheming(theme, 1f) { LanguageCard(languages, selected, onClose = ::close) { close(); onSelect(it) } } }
        }
        d.setContentView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        d.window?.apply {
            decorView.setViewTreeLifecycleOwner(ime)
            decorView.setViewTreeViewModelStoreOwner(ime)
            decorView.setViewTreeSavedStateRegistryOwner(ime)
            attributes = attributes.apply {
                this.token = token
                type = WindowManager.LayoutParams.TYPE_APPLICATION_ATTACHED_DIALOG
                if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM or WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            // See-through behind the phone's bars too, or they turn black over the app and the keyboard.
            WindowCompat.setDecorFitsSystemWindows(this, false)
            @Suppress("DEPRECATION") run { statusBarColor = android.graphics.Color.TRANSPARENT; navigationBarColor = android.graphics.Color.TRANSPARENT }
            if (Build.VERSION.SDK_INT >= 29) { isNavigationBarContrastEnforced = false; isStatusBarContrastEnforced = false }
            WindowCompat.getInsetsController(this, decorView).isAppearanceLightNavigationBars = !theme.isDark
            setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
        d.setOnDismissListener { if (dialog === d) dialog = null }
        // The keyboard can be on its way out while the tap arrives; its window is gone then.
        runCatching { d.show() }.onSuccess { dialog = d }.onFailure { Log.w("NeuralKey", "language window: ${it.javaClass.simpleName}") }
    }

    fun close() {
        val d = dialog ?: return
        dialog = null
        runCatching { d.dismiss() }
    }
}

@Composable
private fun LanguageCard(languages: List<RewriteLanguage>, selected: RewriteLanguage, onClose: () -> Unit, onSelect: (RewriteLanguage) -> Unit) {
    val t = LocalKb.current
    val text = if (t.isDark) Color(0xFFE2E3DF) else Color(0xFF4A4A50)
    // The chosen language comes first.
    val ordered = remember(languages, selected) { listOf(selected) + languages.filter { it != selected } }
    BoxWithConstraints(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, onClick = onClose), contentAlignment = Alignment.Center) {
        val short = maxHeight < 600.dp
        Column(
            Modifier.padding(horizontal = 32.dp, vertical = if (short) 24.dp else minOf(104.dp, maxHeight * 0.12f)).widthIn(max = 480.dp).fillMaxSize()
                .clip(RoundedCornerShape(28.dp)).background(if (t.isDark) Color(0xFF2F312D) else Color(0xFFEEEDF4))
                .clickable(remember { MutableInteractionSource() }, null) {}
                .padding(horizontal = if (maxWidth < 360.dp) 20.dp else 32.dp).padding(top = if (short) 14.dp else 26.dp),
        ) {
            Text("Select language", style = TextStyle(fontSize = 24.sp), color = if (t.isDark) text else Color(0xFF1A1B20), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(top = 13.dp, bottom = 26.dp)) {
                items(ordered, key = { it.id }) { l ->
                    val chosen = l == selected
                    Row(
                        Modifier.fillMaxWidth().height(70.dp).clip(RoundedCornerShape(20.dp))
                            .background(if (!chosen) Color.Transparent else if (t.isDark) Color(0xFF2F4578) else Color(0xFFD9E2FF))
                            .semantics { contentDescription = "Choose ${l.name}" }.clickable { onSelect(l) }.padding(horizontal = 13.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(28.dp).fillMaxHeight()) {
                            if (chosen) Image(painterResource(R.drawable.kb_t_check), null, Modifier.fillMaxSize(), colorFilter = ColorFilter.tint(text))
                        }
                        Text(if (l.isDetect) "Detect Language" else l.name, style = TextStyle(fontSize = 19.sp), color = text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 13.dp))
                        if (l.isDetect) Image(painterResource(R.drawable.kb_t_ai), null, Modifier.padding(end = 6.dp).size(21.dp), colorFilter = ColorFilter.tint(text))
                    }
                }
            }
        }
    }
}
