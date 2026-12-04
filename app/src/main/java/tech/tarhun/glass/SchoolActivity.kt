package tech.tarhun.glass

import android.appwidget.AppWidgetManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.util.SizeF
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassTheme
import tech.tarhun.glass.engine.LauncherCapabilities
import tech.tarhun.glass.school.Bell
import tech.tarhun.glass.school.Lesson
import tech.tarhun.glass.school.SchoolOptions
import tech.tarhun.glass.school.SchoolPhase
import tech.tarhun.glass.school.SchoolProgress
import tech.tarhun.glass.school.SchoolSchedule
import tech.tarhun.glass.school.SchoolSize
import tech.tarhun.glass.school.SchoolState
import tech.tarhun.glass.school.SchoolTimeFormat
import tech.tarhun.glass.school.SchoolWidgets
import tech.tarhun.glass.school.schoolLayout
import tech.tarhun.glass.school.stateAt
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

class SchoolActivity : ComponentActivity() {
    private val preferences by lazy { GlassPreferences(this) }
    private val widgets by lazy { SchoolWidgets(this) }
    private var exact by mutableStateOf(false)
    private var error by mutableStateOf<String?>(null)
    private var busy by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val configuring = intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        setResult(RESULT_CANCELED, result)
        val format = if (configuring) widgets.format(id) else null
        if ((configuring && format == null) || (!configuring && intent.action != SchoolWidgets.TODAY)) {
            finish()
            return
        }

        enableEdgeToEdge()
        val schedules = widgets.schedules.catch { cause ->
            if (cause !is IOException) throw cause
            error = "Не удалось прочитать расписание"
        }
        setContent {
            val theme by preferences.appTheme.collectAsStateWithLifecycle(GlassTheme.SYSTEM)
            val schedule by schedules.collectAsStateWithLifecycle(null)
            TarhunTheme(theme) {
                Scaffold { insets ->
                    Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
                        Column(
                            Modifier.widthIn(max = 560.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Wordmark()
                            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            if (format != null) {
                                var initial by remember { mutableStateOf<Pair<GlassStyle, SchoolOptions>?>(null) }
                                LaunchedEffect(id) {
                                    try {
                                        initial = preferences.styles(listOf(id)).getValue(id) to widgets.options(id)
                                    } catch (_: IOException) {
                                        error = "Не удалось прочитать оформление"
                                    }
                                }
                                initial?.let { (style, options) ->
                                    SchoolAppearance(format, style, options, busy) { updated, choice ->
                                        perform {
                                            if (widgets.saveStyle(id, updated, choice)) {
                                                setResult(RESULT_OK, result)
                                                finish()
                                            } else error = "Виджет больше не размещён"
                                        }
                                    }
                                }
                            } else {
                                var editor by rememberSaveable { mutableStateOf(false) }
                                SectionHeader("Glass School", if (editor) "Редактор расписания" else "Учебный день")
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(!editor, { editor = false }, { Text("Сегодня") })
                                    FilterChip(editor, { editor = true }, { Text("Расписание") })
                                }
                                schedule?.let { shared ->
                                    if (editor) SchoolScheduleEditor(shared, busy) { change ->
                                        perform { widgets.changeSchedule(change) }
                                    } else SchoolToday(shared)
                                } ?: Text("Загрузка расписания")
                            }
                            if (!exact) Panel {
                                Text("Точные переходы", style = MaterialTheme.typography.titleMedium)
                                Text("Разрешите точные будильники, чтобы виджет менял уроки и перемены вовремя. Сейчас Android может задерживать переходы. Звуковых сигналов нет.")
                                TextButton(onClick = {
                                    try {
                                        startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                                    } catch (_: ActivityNotFoundException) {
                                        error = "На устройстве недоступен экран точных будильников"
                                    }
                                }) { Text("Открыть системные настройки") }
                            }
                            TextButton(onClick = { finish() }, enabled = !busy) { Text("Закрыть") }
                        }
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        exact = widgets.canScheduleExactly()
        perform { widgets.refresh() }
    }

    private fun perform(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        lifecycleScope.launch {
            try {
                block()
            } catch (_: IOException) {
                error = "Не удалось сохранить или прочитать данные"
            } catch (_: IllegalStateException) {
                error = "Не удалось обновить виджеты"
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun SchoolToday(schedule: SchoolSchedule) {
    val life = LocalLifecycleOwner.current
    val now by produceState(Instant.now(), life) {
        life.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                value = Instant.now()
                delay(1_000)
            }
        }
    }
    val state = schedule.stateAt(now, ZoneId.systemDefault())
    Panel {
        Text(state.date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL)))
        Text(state.phase.label, style = MaterialTheme.typography.headlineSmall)
        state.current?.let {
            Text("${it.subject} · урок ${state.index} из ${state.lessons.size}")
            Text("${it.bell.start.format(SchoolTimeFormat)}–${it.bell.end.format(SchoolTimeFormat)}")
        }
        state.countdownEnd?.let {
            val seconds = (Duration.between(now, it).toMillis().coerceAtLeast(0) + 999) / 1000
            Text(String.format(Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60),
                style = MaterialTheme.typography.displaySmall)
        }
        state.progress?.let { LinearProgressIndicator(progress = { it / 100f }, Modifier.fillMaxWidth()) }
        state.next?.let { Text("Далее · ${it.subject}") }
    }
    if (state.lessons.isNotEmpty()) Panel {
        Text("Уроки сегодня", style = MaterialTheme.typography.titleMedium)
        state.lessons.forEachIndexed { index, lesson ->
            Text("${index + 1}. ${lesson.subject} · ${lesson.bell.start.format(SchoolTimeFormat)}–${lesson.bell.end.format(SchoolTimeFormat)}")
        }
    }
}

@Composable
private fun SchoolAppearance(
    format: SchoolSize, initial: GlassStyle, options: SchoolOptions, busy: Boolean,
    save: (GlassStyle, SchoolOptions) -> Unit,
) {
    val context = LocalContext.current
    val samsung = remember(context) { LauncherCapabilities.read(context).samsungHome }
    var draft by rememberSaveable(stateSaver = styleSaver) { mutableStateOf(initial) }
    var color by rememberSaveable { mutableStateOf(options.color) }
    var stateTint by rememberSaveable { mutableStateOf(options.stateTint) }
    val choice = SchoolOptions(color, stateTint)
    SectionHeader("Glass School", "Оформление экземпляра")
    SchoolPreview(draft, format, choice)
    StyleControls(draft, samsung) { draft = it }
    Panel {
        Text("Цвет прогресса", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SchoolProgress.entries.forEach { item ->
                FilterChip(color == item, { color = item }, { Text(item.label) })
            }
        }
        Text("Оттенок по состоянию")
        Switch(stateTint, { stateTint = it })
    }
    Button({ save(draft, choice) }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Применить к виджету") }
}

@Composable
internal fun SchoolPreview(style: GlassStyle, size: SchoolSize, options: SchoolOptions = SchoolOptions()) {
    val context = LocalContext.current
    var phase by rememberSaveable { mutableStateOf(SchoolPhase.LESSON) }
    val preview = remember(phase) {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val date = now.atZone(zone).toLocalDate()
        val lesson = Lesson("Математика", Bell(LocalTime.of(10, 0), LocalTime.of(10, 45)))
        val next = Lesson("История", Bell(LocalTime.of(11, 0), LocalTime.of(11, 45)))
        val boundary = now.plusSeconds(if (phase == SchoolPhase.LESSON) 1_110 else 220)
        SchoolState(phase, date, listOf(lesson, next), boundary,
            current = lesson.takeIf { phase == SchoolPhase.LESSON }, index = 1,
            next = next.takeIf { phase != SchoolPhase.DONE },
            countdownEnd = boundary.takeIf { phase != SchoolPhase.DONE },
            progress = 60.takeIf { phase == SchoolPhase.LESSON })
    }
    Panel {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(SchoolPhase.LESSON, SchoolPhase.BREAK, SchoolPhase.DONE).forEach {
                FilterChip(it == phase, { phase = it }, { Text(it.label) })
            }
        }
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxWidth().height((size.preview.height + 18).dp).background(
                Brush.linearGradient(listOf(Color(0xFF102622), Color(0xFF4A917D), Color(0xFFC1E8BD))),
                RoundedCornerShape(22.dp),
            ), contentAlignment = Alignment.Center,
        ) {
            val width = minOf(size.preview.width, maxWidth.value - 8).coerceAtLeast(1f)
            AndroidView(factory = { FrameLayout(it) },
                modifier = Modifier.width(width.dp).height(size.preview.height.dp),
                update = { frame ->
                    val views = schoolLayout(context, style, options, preview, SizeF(width, size.preview.height),
                        Instant.now(), SystemClock.elapsedRealtime())
                    frame.removeAllViews()
                    frame.addView(views.apply(context, frame))
                })
        }
    }
}
