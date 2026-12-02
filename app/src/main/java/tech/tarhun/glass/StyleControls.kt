package tech.tarhun.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassTheme
import tech.tarhun.glass.engine.GlassTint
import kotlin.math.roundToInt

internal val styleSaver = listSaver<GlassStyle, Any>(
    save = { listOf(it.theme.name, it.tint.name, it.opacity, it.requestLauncherBlur) },
    restore = {
        GlassStyle(GlassTheme.valueOf(it[0] as String), GlassTint.valueOf(it[1] as String),
            it[2] as Int, it[3] as Boolean)
    },
)

internal fun themeLabel(theme: GlassTheme) = when (theme) {
    GlassTheme.SYSTEM -> "Авто"
    GlassTheme.LIGHT -> "Светлая"
    GlassTheme.DARK -> "Тёмная"
}

@Composable
internal fun ThemePicker(theme: GlassTheme, onTheme: (GlassTheme) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in GlassTheme.entries) {
            FilterChip(selected = option == theme, onClick = { onTheme(option) },
                label = { Text(themeLabel(option)) })
        }
    }
}

@Composable
internal fun StyleControls(style: GlassStyle, samsung: Boolean, change: (GlassStyle) -> Unit) {
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Непрозрачность", style = MaterialTheme.typography.titleMedium)
            Text("${style.opacity}%", color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = style.opacity.toFloat(),
            onValueChange = { change(style.copy(opacity = it.roundToInt())) },
            valueRange = GlassStyle.MIN_OPACITY.toFloat()..GlassStyle.MAX_OPACITY.toFloat(),
            modifier = Modifier.semantics { contentDescription = "Непрозрачность стекла" },
        )
        Text("Тема виджета", style = MaterialTheme.typography.titleMedium)
        ThemePicker(style.theme) { change(style.copy(theme = it)) }
        Text("Оттенок стекла", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (option in GlassTint.entries) {
                FilterChip(
                    selected = style.tint == option,
                    onClick = { change(style.copy(tint = option)) },
                    label = { Text(tintLabel(option)) },
                )
            }
        }
    }
    Panel {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Размытие One UI Home", style = MaterialTheme.typography.titleMedium)
                Text("Эксперимент", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall)
            }
            Switch(
                checked = style.requestLauncherBlur,
                onCheckedChange = { change(style.copy(requestLauncherBlur = it)) },
                enabled = samsung || style.requestLauncherBlur,
                modifier = Modifier.semantics { contentDescription = "Запросить размытие One UI Home" },
            )
        }
        Text(
            if (samsung) "Проверьте эффект на домашнем экране. Интенсивность задаёт лаунчер."
            else "Сейчас используется матовое стекло. Для эксперимента нужен активный One UI Home.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun tintLabel(tint: GlassTint) = when (tint) {
    GlassTint.MINT -> "Мята"
    GlassTint.NEUTRAL -> "Нейтральный"
    GlassTint.LAVENDER -> "Лаванда"
    GlassTint.AMBER -> "Янтарь"
}
