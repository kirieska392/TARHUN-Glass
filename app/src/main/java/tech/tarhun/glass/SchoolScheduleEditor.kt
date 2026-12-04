package tech.tarhun.glass

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import tech.tarhun.glass.school.Bell
import tech.tarhun.glass.school.BellTemplate
import tech.tarhun.glass.school.Lesson
import tech.tarhun.glass.school.SchoolDay
import tech.tarhun.glass.school.SchoolSchedule
import tech.tarhun.glass.school.SchoolTimeFormat
import tech.tarhun.glass.school.SchoolWeek
import tech.tarhun.glass.school.Vacation
import tech.tarhun.glass.school.validation
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

private enum class SchoolEditorPage(val label: String) {
    WEEK("Неделя"), BELLS("Звонки"), CALENDAR("Календарь"),
}

@Composable
internal fun SchoolScheduleEditor(
    schedule: SchoolSchedule, busy: Boolean, save: ((SchoolSchedule) -> SchoolSchedule) -> Unit,
) {
    var page by rememberSaveable { mutableStateOf(SchoolEditorPage.WEEK) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        SchoolEditorPage.entries.forEach {
            FilterChip(it == page, { page = it }, { Text(it.label) })
        }
    }
    when (page) {
        SchoolEditorPage.WEEK -> SchoolWeekEditor(schedule, busy, save)
        SchoolEditorPage.BELLS -> BellTemplatesEditor(schedule, busy, save)
        SchoolEditorPage.CALENDAR -> SchoolCalendarEditor(schedule, busy, save)
    }
}

@Composable
private fun SchoolWeekEditor(
    schedule: SchoolSchedule, busy: Boolean, save: ((SchoolSchedule) -> SchoolSchedule) -> Unit,
) {
    var selection by rememberSaveable { mutableIntStateOf(schedule.activeWeek) }
    val index = selection.coerceIn(schedule.weeks.indices)
    val week = schedule.weeks[index]
    var day by rememberSaveable { mutableStateOf(DayOfWeek.MONDAY) }
    var naming by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    var copying by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val daySchedule = week.days[day]

    fun saveWeek(transform: (SchoolWeek) -> SchoolWeek) = save { current ->
        current.copy(weeks = current.weeks.mapIndexed { i, item -> if (i == index) transform(item) else item })
    }
    Panel {
        Text("Шаблоны расписания", style = MaterialTheme.typography.titleMedium)
        Text("Активное расписание · ${schedule.weeks[schedule.activeWeek].name}")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            schedule.weeks.forEachIndexed { i, item ->
                FilterChip(i == index, { selection = i }, { Text(item.name) }, enabled = !busy)
            }
        }
        FlowRow {
            if (index != schedule.activeWeek) TextButton(
                { save { it.copy(activeWeek = index) } }, enabled = !busy,
            ) { Text("Сделать активным") }
            TextButton({ naming = "" }, enabled = !busy) { Text("Добавить шаблон") }
            TextButton({ naming = week.name }, enabled = !busy) { Text("Переименовать") }
            if (schedule.weeks.size > 1) TextButton({ deleting = true }, enabled = !busy) { Text("Удалить") }
        }
    }
    Panel {
        Text("Дни недели", style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DayOfWeek.entries.forEach { item ->
                FilterChip(day == item, { day = item }, { Text(item.getDisplayName(TextStyle.SHORT, Locale.getDefault())) },
                    enabled = !busy)
            }
        }
        Text(day.weekdayName(), style = MaterialTheme.typography.titleMedium)
        SchoolDaySummary(daySchedule)
        FlowRow {
            TextButton({ editing = true }, enabled = !busy) { Text("Редактировать день") }
            TextButton({ copying = true }, enabled = !busy && week.days.keys.any { it != day }) { Text("Копировать из…") }
            if (daySchedule != null) TextButton({ clearing = true }, enabled = !busy) { Text("Очистить день") }
        }
    }
    naming?.let { original ->
        SchoolNameDialog(if (original.isEmpty()) "Новый шаблон расписания" else "Название шаблона", original,
            schedule.weeks.filterIndexed { i, _ -> original.isEmpty() || i != index }.map(SchoolWeek::name),
            dismiss = { naming = null }) { name ->
            if (original.isEmpty()) {
                selection = schedule.weeks.size
                save { it.copy(weeks = it.weeks + SchoolWeek(name)) }
            } else saveWeek { it.copy(name = name) }
            naming = null
        }
    }
    if (editing) SchoolDayDialog(day.weekdayName(), daySchedule ?: SchoolDay(), schedule.templates,
        dismiss = { editing = false }) { value ->
        saveWeek { it.copy(days = it.days + (day to value)) }
        editing = false
    }
    if (copying) AlertDialog(
        onDismissRequest = { copying = false },
        title = { Text("Копировать в ${day.weekdayName()}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                week.days.filterKeys { it != day }.toSortedMap().forEach { (source, value) ->
                    TextButton(onClick = {
                        saveWeek { it.copy(days = it.days + (day to value)) }
                        copying = false
                    }) { Text(source.weekdayName()) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton({ copying = false }) { Text("Отмена") } },
    )
    if (clearing) ConfirmSchoolDelete("Очистить расписание дня?", { clearing = false }) {
        saveWeek { it.copy(days = it.days - day) }
        clearing = false
    }
    if (deleting) ConfirmSchoolDelete("Удалить шаблон «${week.name}»?", { deleting = false }) {
        save { current ->
            val active = when {
                current.activeWeek == index -> 0
                current.activeWeek > index -> current.activeWeek - 1
                else -> current.activeWeek
            }
            current.copy(weeks = current.weeks.filterIndexed { i, _ -> i != index }, activeWeek = active)
        }
        selection = 0
        deleting = false
    }
}

@Composable
private fun BellTemplatesEditor(
    schedule: SchoolSchedule, busy: Boolean, save: ((SchoolSchedule) -> SchoolSchedule) -> Unit,
) {
    var editing by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var deleting by remember { mutableIntStateOf(-1) }
    Panel {
        Text("Шаблоны звонков", style = MaterialTheme.typography.titleMedium)
        Text("Создайте обычный или сокращённый набор времени и примените его в редакторе дня.")
        schedule.templates.forEachIndexed { index, item ->
            Text("${item.name} · ${item.bells.size} уроков")
            Text(item.bells.joinToString(" · ") { "${it.start.format(SchoolTimeFormat)}–${it.end.format(SchoolTimeFormat)}" },
                style = MaterialTheme.typography.bodySmall)
            FlowRow {
                TextButton({ editing = index }, enabled = !busy) { Text("Изменить") }
                TextButton({ deleting = index }, enabled = !busy) { Text("Удалить") }
            }
        }
        Button({ editing = -1 }, enabled = !busy) { Text("Добавить звонки") }
    }
    if (editing != Int.MIN_VALUE) {
        val original = schedule.templates.getOrNull(editing)
        SchoolDayDialog("Шаблон звонков",
            SchoolDay(original?.bells.orEmpty().mapIndexed { i, bell -> Lesson((i + 1).toString(), bell) }),
            emptyList(), templateName = original?.name.orEmpty(),
            existingNames = schedule.templates.filterIndexed { i, _ -> i != editing }.map(BellTemplate::name),
            dismiss = { editing = Int.MIN_VALUE },
        ) { day, name ->
            val index = editing
            val item = BellTemplate(requireNotNull(name), day.lessons.map(Lesson::bell))
            save { current ->
                val values = current.templates.toMutableList()
                if (index < 0) values.add(item) else values[index] = item
                current.copy(templates = values)
            }
            editing = Int.MIN_VALUE
        }
    }
    if (deleting >= 0) ConfirmSchoolDelete("Удалить шаблон звонков?", { deleting = -1 }) {
        val index = deleting
        save { current -> current.copy(templates = current.templates.filterIndexed { i, _ -> i != index }) }
        deleting = -1
    }
}

@Composable
private fun SchoolCalendarEditor(
    schedule: SchoolSchedule, busy: Boolean, save: ((SchoolSchedule) -> SchoolSchedule) -> Unit,
) {
    var vacation by remember { mutableIntStateOf(Int.MIN_VALUE) }
    var removeVacation by remember { mutableIntStateOf(-1) }
    var choosingDate by remember { mutableStateOf(false) }
    var editDate by remember { mutableStateOf<LocalDate?>(null) }
    var removeDate by remember { mutableStateOf<LocalDate?>(null) }
    Panel {
        Text("Каникулы", style = MaterialTheme.typography.titleMedium)
        schedule.vacations.forEachIndexed { index, item ->
            Text("${item.from} — ${item.through}")
            FlowRow {
                TextButton({ vacation = index }, enabled = !busy) { Text("Изменить") }
                TextButton({ removeVacation = index }, enabled = !busy) { Text("Удалить") }
            }
        }
        Button({ vacation = -1 }, enabled = !busy) { Text("Добавить период") }
    }
    Panel {
        Text("Исключения по датам", style = MaterialTheme.typography.titleMedium)
        Text("Исключение заменяет недельное расписание и каникулы на выбранную дату.")
        schedule.exceptions.toSortedMap().forEach { (date, value) ->
            Text("$date · ${if (value.off) "выходной" else "${value.lessons.size} уроков"}")
            FlowRow {
                TextButton({ editDate = date }, enabled = !busy) { Text("Изменить") }
                TextButton({ removeDate = date }, enabled = !busy) { Text("Удалить") }
            }
        }
        Button({ choosingDate = true }, enabled = !busy) { Text("Добавить дату") }
    }
    if (vacation != Int.MIN_VALUE) {
        val original = schedule.vacations.getOrNull(vacation)
        SchoolDateDialog("Период каникул", original?.from, original?.through,
            range = true, dismiss = { vacation = Int.MIN_VALUE }) { start, end ->
            val index = vacation
            save { current ->
                val values = current.vacations.toMutableList()
                val period = Vacation(start, requireNotNull(end))
                if (index < 0) values.add(period) else values[index] = period
                current.copy(vacations = values)
            }
            vacation = Int.MIN_VALUE
        }
    }
    if (removeVacation >= 0) ConfirmSchoolDelete("Удалить период каникул?", { removeVacation = -1 }) {
        val index = removeVacation
        save { current -> current.copy(vacations = current.vacations.filterIndexed { i, _ -> i != index }) }
        removeVacation = -1
    }
    if (choosingDate) SchoolDateDialog("Дата исключения", null, null,
        range = false, dismiss = { choosingDate = false }) { date, _ ->
        choosingDate = false
        editDate = date
    }
    editDate?.let { date ->
        val sources = schedule.weeks.mapNotNull { week -> week.days[date.dayOfWeek]?.let { week.name to it } }
        SchoolDayDialog("Исключение · $date", schedule.exceptions[date] ?: SchoolDay(),
            schedule.templates, sources = sources, dismiss = { editDate = null }) { day ->
            save { current -> current.copy(exceptions = current.exceptions + (date to day)) }
            editDate = null
        }
    }
    removeDate?.let { date ->
        ConfirmSchoolDelete("Удалить исключение на $date?", { removeDate = null }) {
            save { current -> current.copy(exceptions = current.exceptions - date) }
            removeDate = null
        }
    }
}

private data class LessonDraft(val subject: String = "", val start: String = "", val end: String = "")
private fun SchoolDay.drafts() = lessons.map { LessonDraft(it.subject, it.bell.start.format(SchoolTimeFormat), it.bell.end.format(SchoolTimeFormat)) }

@Composable
private fun SchoolDayDialog(
    title: String, initial: SchoolDay, templates: List<BellTemplate>, sources: List<Pair<String, SchoolDay>> = emptyList(),
    dismiss: () -> Unit, save: (SchoolDay) -> Unit,
) = SchoolDayDialog(title, initial, templates, sources, dismiss = dismiss) { day, _ -> save(day) }

@Composable
private fun SchoolDayDialog(
    title: String, initial: SchoolDay, templates: List<BellTemplate>,
    sources: List<Pair<String, SchoolDay>> = emptyList(), templateName: String? = null,
    existingNames: List<String> = emptyList(), dismiss: () -> Unit, save: (SchoolDay, String?) -> Unit,
) {
    var lessons by remember { mutableStateOf(initial.drafts()) }
    var off by remember { mutableStateOf(initial.off) }
    var name by remember { mutableStateOf(templateName.orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    fun replace(index: Int, value: LessonDraft) { lessons = lessons.mapIndexed { i, item -> if (i == index) value else item } }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (templateName != null) SchoolField(name, { name = it.take(40) }, "Название")
                else {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(if (off) "Выходной" else "Учебный день")
                        Switch(off, { off = it })
                    }
                    if (sources.isNotEmpty()) {
                        Text("Копировать из недельного шаблона")
                        FlowRow {
                            sources.forEach { (label, value) ->
                                TextButton({ lessons = value.drafts(); off = value.off; error = null }) { Text(label) }
                            }
                        }
                    }
                }
                if (!off) {
                    if (templates.isNotEmpty()) {
                        Text("Применить звонки")
                        FlowRow {
                            templates.forEach { item ->
                                TextButton({
                                    if (lessons.isNotEmpty() && lessons.size != item.bells.size) {
                                        error = "В шаблоне ${item.bells.size} уроков. В этом дне ${lessons.size}."
                                    } else {
                                        lessons = item.bells.mapIndexed { i, bell ->
                                            LessonDraft(lessons.getOrNull(i)?.subject.orEmpty(),
                                                bell.start.format(SchoolTimeFormat), bell.end.format(SchoolTimeFormat))
                                        }
                                        error = null
                                    }
                                }) { Text(item.name) }
                            }
                        }
                    }
                    lessons.forEachIndexed { i, lesson ->
                        Text("Урок ${i + 1}", style = MaterialTheme.typography.titleSmall)
                        if (templateName == null) SchoolField(lesson.subject, { replace(i, lesson.copy(subject = it.take(64))) }, "Предмет")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SchoolField(lesson.start, { replace(i, lesson.copy(start = it.take(5))) }, "Начало",
                                Modifier.weight(1f), hint = "ЧЧ:ММ")
                            SchoolField(lesson.end, { replace(i, lesson.copy(end = it.take(5))) }, "Конец",
                                Modifier.weight(1f), hint = "ЧЧ:ММ")
                        }
                        FlowRow {
                            if (templateName == null) {
                                fun move(to: Int) {
                                    val subjects = lessons.map(LessonDraft::subject).toMutableList()
                                    subjects.add(to, subjects.removeAt(i))
                                    lessons = lessons.zip(subjects) { item, subject -> item.copy(subject = subject) }
                                }
                                TextButton({ move(i - 1) }, enabled = i > 0) { Text("Выше") }
                                TextButton({ move(i + 1) }, enabled = i < lessons.lastIndex) { Text("Ниже") }
                            }
                            TextButton({ lessons = lessons.filterIndexed { index, _ -> index != i } }) { Text("Удалить") }
                        }
                    }
                    TextButton({ lessons = lessons + LessonDraft() }, enabled = lessons.size < 24) { Text("Добавить урок") }
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                val cleanedName = name.trim()
                if (templateName != null && (cleanedName.isEmpty() || existingNames.any { it.equals(cleanedName, true) })) {
                    error = "Укажите уникальное название шаблона"
                } else if (off) {
                    save(initial.copy(off = true), null)
                } else {
                    val parsed = lessons.mapIndexedNotNull { i, item ->
                        val start = parseTime(item.start)
                        val end = parseTime(item.end)
                        if (start == null || end == null) null
                        else Lesson(if (templateName != null) (i + 1).toString() else item.subject.trim(), Bell(start, end))
                    }
                    val day = SchoolDay(parsed)
                    error = if (parsed.size != lessons.size) "Введите время в формате ЧЧ:ММ" else day.validation()?.label
                    if (error == null) save(day, cleanedName.takeIf { templateName != null })
                }
            }) { Text("Сохранить") }
        },
        dismissButton = { TextButton(dismiss) { Text("Отмена") } },
    )
}

@Composable
private fun SchoolNameDialog(title: String, original: String, names: List<String>, dismiss: () -> Unit, save: (String) -> Unit) {
    var value by remember { mutableStateOf(original) }
    val valid = value.isNotBlank() && names.none { it.equals(value.trim(), true) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) },
        text = { SchoolField(value, { value = it.take(40) }, "Название") },
        confirmButton = { TextButton({ save(value.trim()) }, enabled = valid) { Text("Сохранить") } },
        dismissButton = { TextButton(dismiss) { Text("Отмена") } })
}

@Composable
private fun SchoolDateDialog(
    title: String, from: LocalDate?, through: LocalDate?, range: Boolean, dismiss: () -> Unit, save: (LocalDate, LocalDate?) -> Unit,
) {
    var first by remember { mutableStateOf(from?.toString() ?: LocalDate.now().toString()) }
    var last by remember { mutableStateOf(through?.toString().orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SchoolField(first, { first = it.take(10) }, if (range) "С" else "Дата", hint = "ГГГГ-ММ-ДД")
                if (range) SchoolField(last, { last = it.take(10) }, "По включительно", hint = "ГГГГ-ММ-ДД")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton({
                val start = runCatching { LocalDate.parse(first) }.getOrNull()
                val end = if (range) runCatching { LocalDate.parse(last) }.getOrNull() else null
                if (start == null || (range && end == null)) error = "Введите дату в формате ГГГГ-ММ-ДД"
                else if (end != null && end < start) error = "Конец периода должен быть не раньше начала"
                else save(start, end)
            }) { Text("Продолжить") }
        },
        dismissButton = { TextButton(dismiss) { Text("Отмена") } })
}

@Composable
private fun ConfirmSchoolDelete(title: String, dismiss: () -> Unit, confirm: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, title = { Text(title) },
        confirmButton = { TextButton(confirm) { Text("Удалить") } },
        dismissButton = { TextButton(dismiss) { Text("Отмена") } })
}

@Composable
private fun SchoolField(value: String, change: (String) -> Unit, label: String, modifier: Modifier = Modifier.fillMaxWidth(), hint: String? = null) {
    OutlinedTextField(value, change, modifier, label = { Text(label) }, placeholder = hint?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(capitalization = if (hint == null) KeyboardCapitalization.Sentences else KeyboardCapitalization.None),
        singleLine = true)
}

@Composable
private fun SchoolDaySummary(day: SchoolDay?) {
    when {
        day == null -> Text("Расписание на этот день ещё не задано")
        day.off -> Text("Выходной")
        else -> day.lessons.forEachIndexed { i, item ->
            Text("${i + 1}. ${item.subject} · ${item.bell.start.format(SchoolTimeFormat)}–${item.bell.end.format(SchoolTimeFormat)}")
        }
    }
}

private fun DayOfWeek.weekdayName() = getDisplayName(TextStyle.FULL_STANDALONE, Locale.forLanguageTag("ru"))
    .replaceFirstChar { it.uppercase() }

private fun parseTime(value: String): LocalTime? {
    if (!value.matches(Regex("[0-9]{2}:[0-9]{2}"))) return null
    return runCatching { LocalTime.parse(value) }.getOrNull()
}
