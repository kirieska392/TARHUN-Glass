package tech.tarhun.glass

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import tech.tarhun.glass.demo.DemoSize
import tech.tarhun.glass.demo.DemoWidgets
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassTheme
import tech.tarhun.glass.engine.LauncherCapabilities
import java.io.IOException

class WidgetConfigActivity : ComponentActivity() {
    private val prefs by lazy { GlassPreferences(this) }
    private val widgets by lazy { DemoWidgets(this) }
    private var initial by mutableStateOf<GlassStyle?>(null)
    private var saving by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(RESULT_CANCELED, result)
        val size = widgets.sizeOf(id)
        if (intent.action != AppWidgetManager.ACTION_APPWIDGET_CONFIGURE || size == null) {
            finish()
            return
        }
        enableEdgeToEdge()
        val launcher = LauncherCapabilities.read(this)
        load(id)
        setContent {
            val theme by prefs.appTheme.collectAsStateWithLifecycle(GlassTheme.SYSTEM)
            TarhunTheme(theme) {
                Scaffold { insets ->
                    Box(Modifier.padding(insets).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                        Column(
                            Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState())
                                .padding(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Wordmark()
                            SectionHeader("Glass Demo", "Оформление экземпляра #$id")
                            val style = initial
                            if (style != null) {
                                InstanceForm(style, size, launcher.samsungHome, saving) {
                                    save(id, it, result)
                                }
                            } else if (error == null) {
                                CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                            } else {
                                TextButton(onClick = { load(id) }) { Text("Повторить загрузку") }
                            }
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            TextButton(onClick = { finish() }, enabled = !saving) { Text("Отмена") }
                        }
                    }
                }
            }
        }
    }

    private fun load(id: Int) {
        lifecycleScope.launch {
            error = null
            try {
                initial = prefs.styles(listOf(id)).getValue(id)
            } catch (_: IOException) {
                error = "Не удалось прочитать настройки виджета."
            }
        }
    }

    private fun save(id: Int, style: GlassStyle, result: Intent) {
        saving = true
        error = null
        lifecycleScope.launch {
            try {
                if (widgets.save(id, style)) {
                    setResult(RESULT_OK, result)
                    finish()
                } else {
                    error = "Экземпляр больше недоступен. Закройте настройки и проверьте домашний экран."
                }
            } catch (_: IOException) {
                error = "Не удалось сохранить настройки. Попробуйте ещё раз."
            } catch (_: IllegalStateException) {
                error = "Не удалось обновить виджет. Попробуйте ещё раз."
            } finally {
                saving = false
            }
        }
    }

    companion object {
        internal fun intent(context: Context, id: Int) =
            Intent(context, WidgetConfigActivity::class.java)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    }
}

@Composable
private fun InstanceForm(
    initial: GlassStyle,
    size: DemoSize,
    samsung: Boolean,
    saving: Boolean,
    onSave: (GlassStyle) -> Unit,
) {
    var draft by rememberSaveable(stateSaver = styleSaver) { mutableStateOf(initial) }
    var previewSize by rememberSaveable { mutableStateOf(size) }
    GlassPreview(draft, previewSize, compact = true)
    SizePicker(DemoSize.entries.map(DemoSize::label), previewSize.ordinal) { previewSize = DemoSize.entries[it] }
    StyleControls(draft, samsung) { draft = it }
    Button(onClick = { onSave(draft) }, enabled = !saving, modifier = Modifier.fillMaxWidth()) {
        Text("Применить к виджету")
    }
}
