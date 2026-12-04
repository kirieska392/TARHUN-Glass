package tech.tarhun.glass

import android.graphics.Typeface
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tech.tarhun.glass.engine.GlassFont
import tech.tarhun.glass.engine.GlassFonts
import tech.tarhun.glass.engine.GlassTextStyle
import tech.tarhun.glass.engine.GlassTypography
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
internal fun TypographyControls(style: GlassTypography, onChange: (GlassTypography) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Panel {
        Text("Типографика", style = MaterialTheme.typography.titleMedium)
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Настроить шрифты")
        }
    }
    if (open) TypographyDialog(style, onChange) { open = false }
}

@Composable
private fun TypographyDialog(style: GlassTypography, onChange: (GlassTypography) -> Unit, close: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isMain by rememberSaveable { mutableStateOf(true) }
    var choosing by rememberSaveable { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    var importing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var imported by remember { mutableStateOf<String?>(null) }
    val fonts by produceState(emptyList<GlassFont>(), context, revision) {
        value = withContext(Dispatchers.IO) { GlassFonts.catalog(context) }
    }
    val choice = if (isMain) style.value else style.supporting
    val currentFont = fonts.firstOrNull { it.id == choice.family }
    fun change(choice: GlassTextStyle) {
        onChange(if (isMain) style.copy(value = choice) else style.copy(supporting = choice))
    }
    fun choose(font: GlassFont) {
        val italic = (choice.italic && font.italicWeights.isNotEmpty()) || font.uprightWeights.isEmpty()
        val weight = font.weights(italic).minBy { abs(it - choice.weight) }
        change(choice.copy(family = font.id, weight = weight, italic = italic))
        choosing = false
        error = null
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            importing = true
            error = null
            try {
                imported = withContext(Dispatchers.IO) { GlassFonts.importFont(context, uri) }
                revision++
            } catch (_: IOException) {
                error = "Не удалось прочитать файл шрифта"
            } catch (_: IllegalArgumentException) {
                error = "Выберите корректный TTF или OTF размером до 12 МБ. Доступно до 12 импортов."
            } catch (_: SecurityException) {
                error = "Android не предоставил доступ к файлу"
            } finally {
                importing = false
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(fonts, imported) {
        fonts.firstOrNull { it.id == imported }?.let {
            imported = null
            choose(it)
        }
    }

    Dialog(
        onDismissRequest = { if (choosing) choosing = false else close() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 580.dp).fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
                    if (choosing) {
                        SectionHeader("Семейство шрифта", "Выберите шрифт для этой роли")
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton({ choosing = false }) { Text("Назад") }
                            TextButton(
                                onClick = { pick.launch(arrayOf("*/*")) },
                                enabled = !importing,
                            ) { Text(if (importing) "Импорт…" else "Импортировать TTF / OTF") }
                        }
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        LazyColumn {
                            items(fonts, key = GlassFont::id) { font ->
                                val exampleItalic = font.uprightWeights.isEmpty()
                                val exampleWeight = font.weights(exampleItalic).minBy { abs(it - 400) }
                                Column(
                                    Modifier.fillMaxWidth().clickable(role = Role.Button) { choose(font) }
                                        .padding(horizontal = 4.dp, vertical = 12.dp),
                                ) {
                                    TypographyText(font.name, GlassTextStyle(font.id, exampleWeight, exampleItalic), 21)
                                    Text(
                                        when {
                                            font.id == choice.family -> "Выбран"
                                            font.imported -> "Локальный файл"
                                            else -> "Аа · Әә · ₸"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                    } else {
                        Column(
                            Modifier.weight(1f).verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(13.dp),
                        ) {
                            SectionHeader("Типографика", "Шрифты виджета и предпросмотр")
                            Panel {
                                TypographyText("126 450,75 ₸", style.value, 30)
                                TypographyText("Баланс · Ә Ғ Қ Ң Ө Ұ Ү Һ І", style.supporting, 14)
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(isMain, { isMain = true }, label = { Text("Основное значение") })
                                FilterChip(!isMain, { isMain = false }, label = { Text("Второстепенный текст") })
                            }
                            Panel {
                                OutlinedButton(onClick = { choosing = true }, modifier = Modifier.fillMaxWidth()) {
                                    Text("Семейство · ${currentFont?.name ?: "System"}")
                                }
                                if (currentFont != null) {
                                    val alternate = currentFont.weights(!choice.italic)
                                    if (alternate.isNotEmpty()) {
                                        FilterChip(choice.italic, {
                                            val weight = alternate.minBy { abs(it - choice.weight) }
                                            change(choice.copy(italic = !choice.italic, weight = weight))
                                        }, label = { Text("Курсив") })
                                    }
                                    Text("Начертание")
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        for (weight in currentFont.weights(choice.italic)) {
                                            FilterChip(choice.weight == weight, { change(choice.copy(weight = weight)) },
                                                label = { Text(weight.toString()) })
                                        }
                                    }
                                    if (currentFont.imported) {
                                        Text("Для живых часов Glass Demo локальные файлы заменяются системной гарнитурой.",
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                                Text("Размер · ${choice.size}%")
                                Slider(choice.size.toFloat(), { change(choice.copy(size = it.roundToInt())) },
                                    modifier = Modifier.semantics { contentDescription = "Размер текста" },
                                    valueRange = 75f..140f)
                                Text("Интервал · ${choice.tracking}‰")
                                Slider(choice.tracking.toFloat(), { change(choice.copy(tracking = it.roundToInt())) },
                                    modifier = Modifier.semantics { contentDescription = "Межсимвольное расстояние" },
                                    valueRange = -50f..150f)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically) {
                            TextButton({ onChange(GlassTypography()) }) { Text("Сбросить") }
                            Button(close) { Text("Готово") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TypographyText(
    text: String,
    choice: GlassTextStyle,
    baseSp: Int,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
) {
    val context = LocalContext.current
    val face by produceState<Typeface?>(initialValue = null, context, choice.family, choice.weight, choice.italic) {
        value = withContext(Dispatchers.IO) { GlassFonts.typeface(context, choice) }
    }
    val size = baseSp * choice.size / 100f
    Text(
        text, color = color, fontFamily = face?.let { FontFamily(it) },
        fontSize = size.sp, lineHeight = (size * 1.12f).sp,
        letterSpacing = (choice.tracking / 1000f).em, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}
