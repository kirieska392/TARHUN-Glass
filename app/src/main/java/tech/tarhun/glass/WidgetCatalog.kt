package tech.tarhun.glass

import android.content.Context
import androidx.compose.runtime.Composable
import tech.tarhun.glass.demo.DemoSize
import tech.tarhun.glass.demo.DemoWidgets
import tech.tarhun.glass.engine.GlassStyle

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
)

internal data class InstalledWidget(val entry: WidgetCatalogEntry, val id: Int, val style: GlassStyle)

internal fun widgetCatalog(context: Context): List<WidgetCatalogEntry> {
    val demo = DemoWidgets(context)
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
    )
}
