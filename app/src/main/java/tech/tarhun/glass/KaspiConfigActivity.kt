package tech.tarhun.glass

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import android.util.SizeF
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassTheme
import tech.tarhun.glass.engine.LauncherCapabilities
import tech.tarhun.glass.kaspi.KaspiBalance
import tech.tarhun.glass.kaspi.KaspiOptions
import tech.tarhun.glass.kaspi.KaspiWidgets
import tech.tarhun.glass.kaspi.Tenge
import tech.tarhun.glass.kaspi.kaspiLayout
import tech.tarhun.glass.kaspi.openKaspi
import tech.tarhun.glass.kaspi.updatedLabel
import java.io.IOException
import kotlin.math.roundToInt

class KaspiConfigActivity : ComponentActivity() {
    private val preferences by lazy { GlassPreferences(this) }
    private val widgets by lazy { KaspiWidgets(this) }
    private var initial by mutableStateOf<Pair<GlassStyle, KaspiOptions>?>(null)
    private var error by mutableStateOf<String?>(null)
    private var saving by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val invalid = AppWidgetManager.INVALID_APPWIDGET_ID
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, invalid)
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(RESULT_CANCELED, result)
        val configuring = intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        if ((id != invalid && !widgets.owns(id)) || (configuring && id == invalid) ||
            (!configuring && intent.action != KaspiWidgets.EDIT_AMOUNT)) {
            finish()
            return
        }
        if (configuring) readStyle(id)
        enableEdgeToEdge()
        val samsung = LauncherCapabilities.read(this).samsungHome
        val state = widgets.balance.catch { cause ->
            if (cause !is IOException) throw cause
            error = "Не удалось прочитать локальный баланс"
        }
        setContent {
            val theme by preferences.appTheme.collectAsStateWithLifecycle(GlassTheme.SYSTEM)
            val balance by state.collectAsStateWithLifecycle(null)
            TarhunTheme(theme) {
                Scaffold { insets ->
                    Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                        Column(
                            Modifier.widthIn(max = 560.dp).fillMaxSize()
                                .verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Wordmark()
                            SectionHeader("Kaspi Glass", if (configuring) "Оформление экземпляра #$id" else "Ручной баланс в тенге")
                            balance?.let {
                                KaspiBalanceEditor(it, widgets, editImmediately = !configuring && id != invalid) {
                                    if (!configuring && id != invalid) finish()
                                }
                            }
                            initial?.let { (style, options) ->
                                KaspiStyleEditor(style, options, samsung, saving) { draft, layout ->
                                    lifecycleScope.launch {
                                        saving = true
                                        error = null
                                        try {
                                            if (widgets.save(id, draft, layout)) {
                                                setResult(RESULT_OK, result)
                                                finish()
                                            } else {
                                                error = "Этот виджет больше не размещён"
                                            }
                                        } catch (_: IOException) {
                                            error = "Не удалось записать настройки"
                                        } catch (_: IllegalStateException) {
                                            error = "Не удалось обновить виджет"
                                        } finally {
                                            saving = false
                                        }
                                    }
                                }
                            }
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            TextButton(onClick = { finish() }, enabled = !saving) { Text("Закрыть") }
                        }
                    }
                }
            }
        }
    }

    private fun readStyle(id: Int) = lifecycleScope.launch {
        try {
            initial = preferences.styles(listOf(id)).getValue(id) to widgets.options(id)
        } catch (_: IOException) {
            error = "Не удалось прочитать оформление"
        }
    }
}

@Composable
private fun KaspiBalanceEditor(
    balance: KaspiBalance, widgets: KaspiWidgets, editImmediately: Boolean, onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by rememberSaveable { mutableStateOf(editImmediately) }
    var amount by rememberSaveable { mutableStateOf(if (editImmediately) Tenge.inputText(balance.amount) else "") }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    Panel {
        Text("Общий баланс", style = MaterialTheme.typography.titleMedium)
        Text(when {
            balance.hidden -> "Баланс скрыт"
            balance.amount != null -> Tenge.format(requireNotNull(balance.amount))
            else -> "Сумма не введена"
        })
        balance.updatedAt?.let { Text("Обновлено ${updatedLabel(context, it)}") }
        if (editing) {
            OutlinedTextField(
                value = amount, onValueChange = { amount = it.take(24); error = null },
                label = { Text("Сумма в тенге") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(), enabled = !busy,
            )
            Button(enabled = !busy, onClick = {
                val parsed = Tenge.parse(amount)
                if (parsed == null) {
                    error = "Допустимо до 10 цифр и до двух знаков после запятой"
                } else {
                    scope.launch {
                        busy = true
                        try {
                            widgets.saveAmount(parsed)
                            amount = ""
                            editing = false
                            error = null
                            onSaved()
                        } catch (_: IOException) {
                            error = "Не удалось сохранить сумму"
                        } catch (_: IllegalStateException) {
                            error = "Не удалось обновить виджеты"
                        } finally {
                            busy = false
                        }
                    }
                }
            }) { Text("Сохранить сумму") }
            TextButton(onClick = { editing = false; amount = ""; error = null }, enabled = !busy) { Text("Отмена") }
        } else {
            Button(onClick = { amount = Tenge.inputText(balance.amount); editing = true }) { Text("Ввести или изменить") }
        }
        OutlinedButton(
            enabled = !busy,
            onClick = {
                scope.launch {
                    busy = true
                    try {
                        widgets.toggle()
                        error = null
                    } catch (_: IOException) {
                        error = "Не удалось сохранить видимость"
                    } catch (_: IllegalStateException) {
                        error = "Не удалось обновить виджеты"
                    } finally {
                        busy = false
                    }
                }
            },
        ) { Text(if (balance.hidden) "Показать баланс" else "Скрыть баланс") }
        TextButton(onClick = { openKaspi(context) }) { Text("Открыть Kaspi.kz") }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}

private val optionSaver = listSaver<KaspiOptions, Any>(
    save = { listOf(it.expanded, it.showUpdated, it.scale) },
    restore = { KaspiOptions(it[0] as Boolean, it[1] as Boolean, it[2] as Int) },
)

@Composable
private fun KaspiStyleEditor(
    initial: GlassStyle,
    initialOptions: KaspiOptions,
    samsung: Boolean,
    saving: Boolean,
    save: (GlassStyle, KaspiOptions) -> Unit,
) {
    var draft by rememberSaveable(stateSaver = styleSaver) { mutableStateOf(initial) }
    var options by rememberSaveable(stateSaver = optionSaver) { mutableStateOf(initialOptions) }
    KaspiPreview(draft, options)
    StyleControls(draft, samsung) { draft = it }
    Panel {
        Text("Компоновка", style = MaterialTheme.typography.titleMedium)
        FilterChip(!options.expanded, { options = options.copy(expanded = false) }, label = { Text("Компактная") })
        FilterChip(options.expanded, { options = options.copy(expanded = true) }, label = { Text("Расширенная") })
        Text("Масштаб суммы · ${options.scale}%")
        Slider(options.scale.toFloat(), { options = options.copy(scale = it.roundToInt()) }, valueRange = 80f..130f)
        Text("Показывать время обновления")
        Switch(options.showUpdated, { options = options.copy(showUpdated = it) })
    }
    Button({ save(draft, options) }, enabled = !saving, modifier = Modifier.fillMaxWidth()) { Text("Применить к виджету") }
}

@Composable
internal fun KaspiPreview(style: GlassStyle, options: KaspiOptions = KaspiOptions()) {
    val context = LocalContext.current
    val width = if (options.expanded) 232f else 150f
    val height = 126f
    val example = KaspiBalance(12_645_075, 1_735_732_800_000)
    Box(
        Modifier.fillMaxWidth().height(164.dp).background(
            Brush.linearGradient(listOf(Color(0xFF102622), Color(0xFF4A917D), Color(0xFFC1E8BD))),
            RoundedCornerShape(24.dp),
        ),
        contentAlignment = Alignment.Center,
    ) {
        AndroidView(
            factory = { FrameLayout(it) },
            modifier = Modifier.width(width.dp).height(height.dp),
            update = { frame ->
                val views = kaspiLayout(context, style, options, example, SizeF(width, height))
                frame.removeAllViews()
                frame.addView(views.apply(context, frame))
            },
        )
    }
}
