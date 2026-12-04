package tech.tarhun.glass

import android.content.Context
import androidx.compose.runtime.Composable
import tech.tarhun.glass.demo.DemoSize
import tech.tarhun.glass.demo.DemoWidgets
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.kaspi.KaspiOptions
import tech.tarhun.glass.kaspi.KaspiWidgets
import tech.tarhun.glass.school.SchoolSize
import tech.tarhun.glass.school.SchoolWidgets

internal data class WidgetCatalogEntry(
    val key: String,
    val name: String,
    val summary: String,
    val sizes: List<String>,
    val preview: @Composable (GlassStyle, Int, Boolean) -> Unit,
    val pin: (Int) -> Boolean,
    val refresh: suspend () -> Unit,
    val installed: suspend () -> Map<Int, GlassStyle>,
    val edit: (Int) -> Unit,
    val manageLabel: String? = null,
    val manage: (() -> Unit)? = null,
)

internal data class InstalledWidget(val entry: WidgetCatalogEntry, val id: Int, val style: GlassStyle)

internal fun widgetCatalog(context: Context): List<WidgetCatalogEntry> {
    val demo = DemoWidgets(context)
    val kaspi = KaspiWidgets(context)
    val school = SchoolWidgets(context)
    return listOf(
        WidgetCatalogEntry(
            key = "glass-demo",
            name = "Glass Demo",
            summary = "Время и дата",
            sizes = DemoSize.entries.map(DemoSize::label),
            preview = { style, size, compact -> GlassPreview(style, DemoSize.entries[size], compact) },
            pin = { demo.requestPin(DemoSize.entries[it]) },
            refresh = demo::refreshAll,
            installed = demo::installedStyles,
            edit = { id -> context.startActivity(WidgetConfigActivity.intent(context, id)) },
        ),
        WidgetCatalogEntry(
            key = "kaspi-glass",
            name = "Kaspi Glass",
            summary = "Баланс в тенге с ручным обновлением",
            sizes = listOf("3×2"),
            preview = { style, _, compact -> KaspiPreview(style, KaspiOptions(expanded = !compact)) },
            pin = { kaspi.pin() },
            refresh = { kaspi.refresh() },
            installed = kaspi::installedStyles,
            edit = { id -> context.startActivity(KaspiWidgets.configIntent(context, id)) },
            manageLabel = "Управлять балансом",
            manage = { context.startActivity(KaspiWidgets.configIntent(context)) },
        ),
        WidgetCatalogEntry(
            key = "glass-school",
            name = "Glass School",
            summary = "Расписание уроков и живой таймер",
            sizes = SchoolSize.entries.map(SchoolSize::label),
            preview = { style, size, _ -> SchoolPreview(style, SchoolSize.entries[size]) },
            pin = { school.pin(SchoolSize.entries[it]) },
            refresh = school::refresh,
            installed = school::installedStyles,
            edit = { id -> context.startActivity(SchoolWidgets.configIntent(context, id)) },
            manageLabel = "Открыть расписание",
            manage = { context.startActivity(SchoolWidgets.todayIntent(context)) },
        ),
    )
}
