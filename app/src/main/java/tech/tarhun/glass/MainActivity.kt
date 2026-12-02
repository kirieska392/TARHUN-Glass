package tech.tarhun.glass

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassTheme
import tech.tarhun.glass.engine.LauncherCapabilities
import java.io.IOException

private enum class Page(val label: String) {
    WIDGETS("Виджеты"),
    STYLE("Оформление"),
    SETTINGS("Настройки"),
    DIAGNOSTICS("Диагностика"),
    ABOUT("О проекте"),
}

private data class DeviceSnapshot(
    val capabilities: LauncherCapabilities,
    val instances: List<InstalledWidget> = emptyList(),
    val error: Boolean = false,
)

class MainActivity : ComponentActivity() {
    private val prefs by lazy { GlassPreferences(this) }
    private val catalog by lazy { widgetCatalog(this) }
    private val message = SnackbarHostState()
    private var snapshot by mutableStateOf<DeviceSnapshot?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val theme by prefs.appTheme.collectAsStateWithLifecycle(GlassTheme.SYSTEM)
            val defaults by prefs.defaults.collectAsStateWithLifecycle(initialValue = null)
            TarhunTheme(theme) {
                Home(
                    catalog = catalog,
                    defaults = defaults,
                    theme = theme,
                    snapshot = snapshot,
                    message = message,
                    pin = ::pin,
                    saveStyle = { style ->
                        change("Оформление сохранено") { prefs.setDefaults(style) }
                    },
                    saveTheme = { selected -> change { prefs.setAppTheme(selected) } },
                    check = { inspect(showMessage = true) },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        inspect()
    }

    private fun inspect(showMessage: Boolean = false) {
        lifecycleScope.launch {
            val capabilities = LauncherCapabilities.read(this@MainActivity)
            try {
                val instances = catalog.flatMap { entry ->
                    entry.refresh()
                    entry.installed().map { (id, style) -> InstalledWidget(entry, id, style) }
                }
                snapshot = DeviceSnapshot(capabilities, instances)
                if (showMessage) message.showSnackbar("Параметры лаунчера обновлены")
            } catch (_: IOException) {
                snapshot = DeviceSnapshot(capabilities, snapshot?.instances.orEmpty(), error = true)
                if (showMessage) message.showSnackbar("Не удалось прочитать настройки виджетов")
            } catch (_: IllegalStateException) {
                snapshot = DeviceSnapshot(capabilities, snapshot?.instances.orEmpty(), error = true)
                if (showMessage) message.showSnackbar("Не удалось обновить виджеты")
            }
        }
    }

    private fun pin(entry: WidgetCatalogEntry, size: Int) {
        val submitted = try {
            entry.pin(size)
        } catch (_: IllegalStateException) {
            false
        }
        if (!submitted) lifecycleScope.launch {
            message.showSnackbar("Добавьте ${entry.name} из списка виджетов на домашнем экране")
        }
    }

    private fun change(success: String? = null, change: suspend () -> Unit) {
        lifecycleScope.launch {
            try {
                change()
                success?.let { message.showSnackbar(it) }
            } catch (_: IOException) {
                message.showSnackbar("Не удалось сохранить настройки. Попробуйте ещё раз.")
            }
        }
    }
}

@Composable
private fun Home(
    catalog: List<WidgetCatalogEntry>,
    defaults: GlassStyle?,
    theme: GlassTheme,
    snapshot: DeviceSnapshot?,
    message: SnackbarHostState,
    pin: (WidgetCatalogEntry, Int) -> Unit,
    saveStyle: (GlassStyle) -> Unit,
    saveTheme: (GlassTheme) -> Unit,
    check: () -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(Page.WIDGETS) }
    var selected by rememberSaveable { mutableStateOf(catalog.first().key) }
    val entry = catalog.firstOrNull { it.key == selected } ?: catalog.first()
    var size by rememberSaveable(entry.key) { mutableIntStateOf(entry.sizes.lastIndex) }
    val form = size.coerceIn(entry.sizes.indices)
    BackHandler(enabled = page != Page.WIDGETS) { page = Page.WIDGETS }
    Scaffold(
        topBar = {
            Box(
                Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) { Wordmark() }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                for (item in Page.entries) {
                    NavigationBarItem(
                        selected = item == page,
                        onClick = { page = item },
                        icon = { PageIcon(item) },
                        label = { Text(item.label, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                }
            }
        },
        snackbarHost = { SnackbarHost(message) },
    ) { insets ->
        Crossfade(page, modifier = Modifier.padding(insets).fillMaxSize(), label = "section") { target ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 580.dp).fillMaxSize().verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 20.dp, top = 9.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(17.dp),
                ) {
                    when (target) {
                        Page.WIDGETS -> Catalogue(
                            catalog, entry, { selected = it.key }, defaults ?: GlassStyle(), form,
                            { size = it }, { pin(entry, form) }, snapshot?.capabilities?.pinSupported,
                        )
                        Page.STYLE -> {
                            SectionHeader("Оформление", "Стекло для новых экземпляров виджетов.")
                            if (defaults != null) Defaults(defaults, entry, form, { size = it },
                                snapshot?.capabilities?.samsungHome == true, saveStyle)
                        }
                        Page.SETTINGS -> Settings(theme, snapshot?.instances.orEmpty(), saveTheme)
                        Page.DIAGNOSTICS -> Diagnostics(snapshot, check) { page = Page.STYLE }
                        Page.ABOUT -> About()
                    }
                }
            }
        }
    }
}

@Composable
private fun PageIcon(page: Page) {
    when (page) {
        Page.STYLE -> GlassMark(Modifier.size(21.dp), androidx.compose.material3.LocalContentColor.current)
        else -> Icon(
            when (page) {
                Page.WIDGETS -> Icons.Default.DateRange
                Page.SETTINGS -> Icons.Default.Settings
                Page.DIAGNOSTICS -> Icons.Default.Build
                Page.ABOUT -> Icons.Default.Info
                Page.STYLE -> error("Rendered separately")
            },
            contentDescription = null,
        )
    }
}

@Composable
private fun Catalogue(
    catalog: List<WidgetCatalogEntry>,
    entry: WidgetCatalogEntry,
    select: (WidgetCatalogEntry) -> Unit,
    style: GlassStyle,
    size: Int,
    onSize: (Int) -> Unit,
    pin: () -> Unit,
    pinSupported: Boolean?,
) {
    SectionHeader("Виджеты", "Матовое стекло для домашнего экрана.")
    if (catalog.size > 1) {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (item in catalog) {
                FilterChip(item == entry, onClick = { select(item) }, label = { Text(item.name) })
            }
        }
    }
    entry.preview(style, size, false)
    Panel {
        Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(entry.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(entry.summary, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            GlassMark(Modifier.size(21.dp))
        }
        SizePicker(entry.sizes, size, onSize)
        entry.manage?.let { manage ->
            OutlinedButton(onClick = manage, modifier = Modifier.fillMaxWidth()) { Text("Управлять балансом") }
        }
        if (pinSupported == false) {
            Text("Чтобы добавить виджет, откройте список виджетов лаунчера и выберите ${entry.name}.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium)
        } else {
            Button(onClick = pin, modifier = Modifier.fillMaxWidth(), enabled = pinSupported == true) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                Text("Добавить на экран", Modifier.padding(start = 8.dp))
            }
        }
    }
}

@Composable
internal fun SizePicker(formats: List<String>, size: Int, onSize: (Int) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        formats.forEachIndexed { index, label ->
            FilterChip(selected = index == size, onClick = { onSize(index) }, label = { Text(label) })
        }
    }
}

@Composable
private fun Defaults(
    defaults: GlassStyle,
    entry: WidgetCatalogEntry,
    size: Int,
    onSize: (Int) -> Unit,
    samsung: Boolean,
    save: (GlassStyle) -> Unit,
) {
    var draft by rememberSaveable(defaults, stateSaver = styleSaver) { mutableStateOf(defaults) }
    entry.preview(draft, size, true)
    SizePicker(entry.sizes, size, onSize)
    StyleControls(draft, samsung) { draft = it }
    Button(onClick = { save(draft) }, enabled = defaults != draft, modifier = Modifier.fillMaxWidth()) {
        Text("Сохранить оформление")
    }
}

@Composable
private fun Settings(
    theme: GlassTheme,
    installed: List<InstalledWidget>,
    saveTheme: (GlassTheme) -> Unit,
) {
    SectionHeader("Настройки", "Тема приложения и виджеты на домашнем экране.")
    Panel {
        Text("Тема приложения", style = MaterialTheme.typography.titleMedium)
        ThemePicker(theme, saveTheme)
    }
    Panel {
        Text("Установленные виджеты", style = MaterialTheme.typography.titleMedium)
        if (installed.isEmpty()) {
            Text("Добавьте виджет, чтобы настроить отдельный экземпляр.",
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        for ((entry, id, style) in installed) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${entry.name} #$id", fontWeight = FontWeight.Medium)
                    Text("${style.opacity}% · ${themeLabel(style.theme)}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = { entry.edit(id) }) { Text("Настроить") }
            }
        }
    }
}

@Composable
private fun Diagnostics(snapshot: DeviceSnapshot?, check: () -> Unit, openStyle: () -> Unit) {
    SectionHeader("Диагностика", "Лаунчер, размещение и режим стекла.")
    val launcher = snapshot?.capabilities
    val unknown = "Определяется"
    Panel {
        StatusLine("Устройство", "${Build.MANUFACTURER} ${Build.MODEL}")
        StatusLine("Android", "${Build.VERSION.RELEASE} · API ${Build.VERSION.SDK_INT}")
        StatusLine("Лаунчер", launcher?.packageName ?: if (launcher == null) unknown else "Не определён")
        launcher?.versionName?.let { StatusLine("Версия лаунчера", it) }
        StatusLine("Добавление из приложения", launcher?.let { if (it.pinSupported) "Доступно" else "Через меню лаунчера" } ?: unknown)
        StatusLine("Установлено экземпляров", snapshot?.instances?.size?.toString() ?: unknown)
        if (snapshot?.error == true) {
            Text("Возникла ошибка при обновлении настроек.", color = MaterialTheme.colorScheme.error)
        }
    }
    Panel {
        Text("Размытие обоев", style = MaterialTheme.typography.titleMedium)
        Text(
            if (launcher?.samsungHome == true) {
                "Обнаружен One UI Home. Эксперимент отправляет запрос лаунчеру. Результат проверяется на домашнем экране."
            } else {
                "Доступно матовое стекло. Эксперимент рассчитан на Samsung с активным One UI Home."
            },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (launcher?.samsungHome == true && snapshot.instances.isNotEmpty()) {
            StatusLine("Запрос отправлен для экземпляров",
                snapshot.instances.count { it.style.requestLauncherBlur }.toString())
        }
        Text("Для проверки разместите два экземпляра на контрастных обоях и включите эксперимент у одного из них.",
            style = MaterialTheme.typography.bodyMedium)
        FilledTonalButton(onClick = openStyle) { Text("Открыть оформление") }
    }
    OutlinedButton(onClick = check, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(19.dp))
        Text("Обновить диагностику", Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun About() {
    SectionHeader("О приложении", "TARHUN Technologies")
    Panel {
        GlassMark(Modifier.size(38.dp))
        Text("TARHUN Glass", style = MaterialTheme.typography.headlineSmall)
        Text("0.2.0 Alpha", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Panel {
        Text("Приватность", style = MaterialTheme.typography.titleMedium)
        Text("Настройки хранятся на устройстве. Приложение работает офлайн, без рекламы, подписок и телеметрии.")
    }
}
