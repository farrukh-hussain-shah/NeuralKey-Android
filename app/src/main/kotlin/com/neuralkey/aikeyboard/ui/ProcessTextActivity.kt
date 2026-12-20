package com.neuralkey.aikeyboard.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.neuralkey.aikeyboard.App
import com.neuralkey.aikeyboard.R
import com.neuralkey.core.ai.AiException
import com.neuralkey.core.ai.RewriteTone
import com.neuralkey.core.rules.RewriteCost

/** "Neural Key" in the text selection menu: improve the selected text and put it back. */
class ProcessTextActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
        val readOnly = intent?.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false) ?: true
        if (text.isBlank()) { finish(); return }
        val graph = App.graph
        setContent {
            ProvideAppScale {
                var options by remember { mutableStateOf<List<String>?>(null) }
                var error by remember { mutableStateOf<String?>(null) }
                var attempt by remember { mutableStateOf(0) }
                LaunchedEffect(attempt) {
                    options = null; error = null
                    if (!graph.balance.canSpend(RewriteCost.IMPROVE)) { error = "No rewrites left. Open Neural Key to get more."; return@LaunchedEffect }
                    try {
                        val result = graph.ai.rewrite(text.take(2000), RewriteTone.Improve, graph.prefs.improveLanguage)
                        if (result.options.isEmpty()) throw AiException.Empty()
                        graph.balance.spend(RewriteCost.IMPROVE)
                        options = result.options.take(3)
                    } catch (e: Throwable) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        error = (e as? AiException)?.message ?: "Something went wrong. Please try again."
                    }
                }
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pressable { finish() }, contentAlignment = Alignment.BottomCenter) {
                    Column(
                        Modifier.fillMaxWidth().pressable {}.background(AppColors.groupedSurface, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                            .navigationBarsPadding().padding(20.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AppLogo(28.dp, 7.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Improve with Neural Key", style = textStyle(17f, FontWeight.Bold, 'n'), color = Color.White)
                        }
                        Spacer(Modifier.height(16.dp))
                        val list = options
                        when {
                            error != null -> {
                                Text(error.orEmpty(), style = textStyle(14f, ref = 'n'), color = AppColors.homeTextSecondary)
                                Spacer(Modifier.height(12.dp))
                                Text("Try Again", style = textStyle(15f, FontWeight.SemiBold, 'n'), color = AppColors.royal, modifier = Modifier.pressable { attempt++ }.padding(vertical = 8.dp))
                            }
                            list == null -> Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(28.dp), color = AppColors.royal, strokeWidth = 2.5.dp)
                            }
                            else -> Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                list.forEachIndexed { i, option ->
                                    Row(
                                        Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(14.dp))
                                            .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                            .pressable { if (readOnly) copy(option) else replace(option) }.padding(14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text("Option ${i + 1}", style = textStyle(12f, FontWeight.Medium, 'n'), color = AppColors.homeTextSecondary)
                                            Spacer(Modifier.height(2.dp))
                                            Text(option, style = textStyle(15f, ref = 'n'), color = Color.White)
                                        }
                                        Spacer(Modifier.width(8.dp))
                                        AppIcon(R.drawable.kb_copy, 18.dp, AppColors.homeTextSecondary, Modifier.pressable { copy(option) })
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun replace(text: String) {
        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, text))
        finish()
    }

    private fun copy(text: String) {
        (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Neural Key", text))
        Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
        finish()
    }
}
