package tech.tarhun.glass.school

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class SchoolScheduleTest {
    private val zone = ZoneId.of("Asia/Almaty")
    private val monday = LocalDate.of(2026, 12, 7)
    private val math = lesson("Математика", "08:00", "08:45")
    private val history = lesson("История", "09:00", "09:45")
    private val normal = SchoolDay(listOf(math, history))
    private val schedule = SchoolSchedule(weeks = listOf(SchoolWeek("Обычное", mapOf(
        DayOfWeek.MONDAY to normal, DayOfWeek.TUESDAY to SchoolDay(off = true),
    ))))

    @Test fun firstLessonStartsAtItsExactBoundary() {
        val before = schedule.at("07:59:59")
        assertEquals(SchoolPhase.BEFORE, before.phase)
        assertEquals(math, before.next)
        assertEquals(instant("08:00"), before.countdownEnd)
        val lesson = schedule.at("08:00")
        assertEquals(SchoolPhase.LESSON, lesson.phase)
        assertEquals(1, lesson.index)
        assertEquals(0, lesson.progress)
        assertEquals(instant("08:45"), lesson.nextBoundary)
        assertEquals(instant("08:04:30"), lesson.nextProgress)
    }

    @Test fun endOfLessonStartsBreakAndEndOfBreakStartsNextLesson() {
        assertEquals(SchoolPhase.LESSON, schedule.at("08:44:59").phase)
        val breakTime = schedule.at("08:45")
        assertEquals(SchoolPhase.BREAK, breakTime.phase)
        assertEquals(history, breakTime.next)
        assertEquals(instant("09:00"), breakTime.countdownEnd)
        assertEquals(SchoolPhase.BREAK, schedule.at("08:59:59").phase)
        assertEquals(2, schedule.at("09:00").index)
        assertEquals(history, schedule.at("09:00").current)
    }

    @Test fun latestLessonWinsAndDayEndsWithoutStaleTimer() {
        val adjacent = history.copy(bell = history.bell.copy(start = LocalTime.parse("08:45")))
        assertEquals(adjacent, schedule.withMonday(SchoolDay(listOf(math, adjacent))).at("08:45").current)
        val done = schedule.at("09:45")
        assertEquals(SchoolPhase.DONE, done.phase)
        assertNull(done.countdownEnd)
        assertEquals(instant("00:00", monday.plusDays(1)), done.nextBoundary)
    }

    @Test fun midnightChangesDayAndUnconfiguredDayIsDistinctFromDayOff() {
        assertEquals(SchoolPhase.DONE, schedule.at("23:59:59").phase)
        assertEquals(SchoolPhase.OFF, schedule.at("00:00", monday.plusDays(1)).phase)
        assertEquals(SchoolPhase.UNSET, schedule.at("00:00", monday.plusDays(2)).phase)
    }

    @Test fun vacationIsInclusiveAndDateExceptionOverridesIt() {
        val holidays = schedule.copy(vacations = listOf(Vacation(monday, monday.plusDays(1))))
        assertEquals(SchoolPhase.VACATION, holidays.at("08:05").phase)
        assertEquals(SchoolPhase.VACATION, holidays.at("08:05", monday.plusDays(1)).phase)
        val teaching = holidays.copy(exceptions = mapOf(monday to normal))
        assertEquals(SchoolPhase.LESSON, teaching.at("08:05").phase)
        val off = schedule.copy(exceptions = mapOf(monday to SchoolDay(off = true)))
        assertEquals(SchoolPhase.OFF, off.at("08:05").phase)
    }

    @Test fun shortenedScheduleAndMidLessonEditsRecalculateCurrentState() {
        val short = BellTemplate("Сокращённый", listOf(bell("08:00", "08:25"), bell("08:30", "08:55")))
        val shortened = requireNotNull(normal.withBells(short))
        val changed = schedule.copy(weeks = schedule.weeks + SchoolWeek("Короткая", mapOf(DayOfWeek.MONDAY to shortened)), activeWeek = 1)
        assertEquals(SchoolPhase.LESSON, schedule.at("08:27").phase)
        assertEquals(SchoolPhase.BREAK, changed.at("08:27").phase)
        assertEquals(instant("08:30"), changed.at("08:27").countdownEnd)
        assertEquals(SchoolPhase.DONE, changed.at("08:55").phase)
    }

    @Test fun sameInstantUsesCurrentZoneAndProgressDoesNotCrossBoundary() {
        val now = instant("08:02")
        assertEquals(SchoolPhase.LESSON, schedule.stateAt(now, zone).phase)
        assertEquals(SchoolPhase.BEFORE, schedule.stateAt(now, ZoneId.of("UTC")).phase)
        val lesson = schedule.stateAt(now, zone)
        assertTrue(requireNotNull(lesson.nextProgress) < lesson.nextBoundary)
        assertNull(schedule.at("08:44").nextProgress)
    }

    @Test fun validatesOverlapTimeAndBlankSubjectAndReordersSubjectsInTimeSlots() {
        assertEquals(ScheduleError.SUBJECT, SchoolDay(listOf(math.copy(subject = " "))).validation())
        assertEquals(ScheduleError.TIME, SchoolDay(listOf(lesson("Физика", "08:45", "08:00"))).validation())
        assertEquals(ScheduleError.OVERLAP, SchoolDay(listOf(math, lesson("Физика", "08:30", "08:55"))).validation())
        assertEquals(ScheduleError.EMPTY, SchoolDay().validation())
        assertNull(SchoolDay(off = true).validation())
        val moved = normal.moveLesson(1, 0)
        assertEquals(listOf(history.subject, math.subject), moved.lessons.map(Lesson::subject))
        assertEquals(listOf(math.bell, history.bell), moved.lessons.map(Lesson::bell))
        assertNull(moved.validation())
    }

    private fun SchoolSchedule.withMonday(day: SchoolDay) =
        copy(weeks = listOf(SchoolWeek("Замена", mapOf(DayOfWeek.MONDAY to day))))
    private fun SchoolSchedule.at(time: String, date: LocalDate = monday) = stateAt(instant(time, date), zone)
    private fun instant(time: String, date: LocalDate = monday) = date.atTime(LocalTime.parse(time)).atZone(zone).toInstant()
    private fun bell(start: String, end: String) = Bell(LocalTime.parse(start), LocalTime.parse(end))
    private fun lesson(subject: String, start: String, end: String) = Lesson(subject, bell(start, end))
}
