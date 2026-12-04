package tech.tarhun.glass.school

import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class Bell(val start: LocalTime, val end: LocalTime)
data class Lesson(val subject: String, val bell: Bell)
data class SchoolDay(val lessons: List<Lesson> = emptyList(), val off: Boolean = false)
data class SchoolWeek(val name: String, val days: Map<DayOfWeek, SchoolDay> = emptyMap())
data class BellTemplate(val name: String, val bells: List<Bell>)
data class Vacation(val from: LocalDate, val through: LocalDate) {
    operator fun contains(date: LocalDate) = date in from..through
}

data class SchoolSchedule(
    val weeks: List<SchoolWeek> = listOf(SchoolWeek("Основное")),
    val activeWeek: Int = 0,
    val templates: List<BellTemplate> = emptyList(),
    val vacations: List<Vacation> = emptyList(),
    val exceptions: Map<LocalDate, SchoolDay> = emptyMap(),
)

enum class SchoolPhase(val label: String) {
    UNSET("Расписание не настроено"), BEFORE("До занятий"), LESSON("Идёт урок"),
    BREAK("Перемена"), DONE("Занятия завершены"), OFF("Выходной"), VACATION("Каникулы"),
}

data class SchoolState(
    val phase: SchoolPhase,
    val date: LocalDate,
    val lessons: List<Lesson>,
    val nextBoundary: Instant,
    val current: Lesson? = null,
    val index: Int? = null,
    val next: Lesson? = null,
    val countdownEnd: Instant? = null,
    val progress: Int? = null,
    val nextProgress: Instant? = null,
)

private data class TimedLesson(val lesson: Lesson, val start: Instant, val end: Instant)

fun SchoolSchedule.stateAt(now: Instant, zone: ZoneId): SchoolState {
    val date = now.atZone(zone).toLocalDate()
    val midnight = date.plusDays(1).atStartOfDay(zone).toInstant()
    val exception = exceptions[date]
    if (exception == null && vacations.any { date in it }) {
        return SchoolState(SchoolPhase.VACATION, date, emptyList(), midnight)
    }
    val day = exception ?: weeks.getOrNull(activeWeek)?.days?.get(date.dayOfWeek)
    if (day?.off == true) return SchoolState(SchoolPhase.OFF, date, emptyList(), midnight)

    val timed = day?.lessons.orEmpty().mapNotNull { lesson ->
        val start = date.atTime(lesson.bell.start).atZone(zone).toInstant()
        val end = date.atTime(lesson.bell.end).atZone(zone).toInstant()
        if (start < end) TimedLesson(lesson, start, end) else null
    }.sortedBy { it.start }
    val lessons = timed.map(TimedLesson::lesson)
    val upcoming = timed.indexOfFirst { now < it.start }
    val active = timed.indexOfLast { now >= it.start && now < it.end }
    if (active >= 0) {
        val item = timed[active]
        val boundary = minOf(item.end, timed.getOrNull(upcoming)?.start ?: item.end)
        val duration = Duration.between(item.start, item.end).toMillis()
        val elapsed = Duration.between(item.start, now).toMillis()
        val progress = (elapsed * 100 / duration).toInt()
        val nextStep = item.start.plusMillis(duration * (progress / 10 + 1) / 10)
        return SchoolState(SchoolPhase.LESSON, date, lessons, boundary, item.lesson,
            active + 1, timed.getOrNull(active + 1)?.lesson, boundary, progress,
            nextStep.takeIf { it > now && it < boundary })
    }
    if (upcoming >= 0) {
        val item = timed[upcoming]
        val phase = if (upcoming == 0) SchoolPhase.BEFORE else SchoolPhase.BREAK
        return SchoolState(phase, date, lessons, item.start, index = upcoming + 1,
            next = item.lesson, countdownEnd = item.start)
    }
    return SchoolState(if (lessons.isEmpty()) SchoolPhase.UNSET else SchoolPhase.DONE,
        date, lessons, midnight)
}

enum class ScheduleError(val label: String) {
    SUBJECT("Введите название каждого предмета"),
    TIME("Окончание должно быть позже начала"),
    OVERLAP("Проверьте порядок и пересечения уроков"),
    EMPTY("Добавьте хотя бы один урок"),
}

fun validateBells(bells: List<Bell>): ScheduleError? = when {
    bells.isEmpty() -> ScheduleError.EMPTY
    bells.any { it.end <= it.start } -> ScheduleError.TIME
    bells.zipWithNext().any { (first, second) -> first.end > second.start } -> ScheduleError.OVERLAP
    else -> null
}

fun SchoolDay.validation(): ScheduleError? = when {
    off -> null
    lessons.any { it.subject.isBlank() } -> ScheduleError.SUBJECT
    else -> validateBells(lessons.map(Lesson::bell))
}

fun SchoolDay.moveLesson(from: Int, to: Int): SchoolDay {
    if (from !in lessons.indices || to !in lessons.indices) return this
    val subjects = lessons.map(Lesson::subject).toMutableList()
    subjects.add(to, subjects.removeAt(from))
    return copy(lessons = lessons.zip(subjects) { lesson, subject -> lesson.copy(subject = subject) })
}

fun SchoolDay.withBells(template: BellTemplate): SchoolDay? {
    if (lessons.size != template.bells.size) return null
    return copy(lessons = lessons.zip(template.bells) { lesson, bell -> lesson.copy(bell = bell) })
}
