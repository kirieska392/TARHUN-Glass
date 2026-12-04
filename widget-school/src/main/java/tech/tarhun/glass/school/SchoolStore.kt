package tech.tarhun.glass.school

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

private val Context.schoolDataStore by preferencesDataStore(
    name = "glass_school", corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

internal class SchoolStore(context: Context) {
    private val store = context.applicationContext.schoolDataStore
    private val schedule = stringPreferencesKey("schedule")
    val schedules = store.data.map { SchoolScheduleCodec.decode(it[schedule]) }

    suspend fun change(transform: (SchoolSchedule) -> SchoolSchedule) {
        store.edit { preferences ->
            preferences[schedule] = SchoolScheduleCodec.encode(transform(SchoolScheduleCodec.decode(preferences[schedule])))
        }
    }
}

object SchoolScheduleCodec {
    fun encode(schedule: SchoolSchedule): String = JSONObject().apply {
        put("active", schedule.activeWeek)
        put("weeks", array(schedule.weeks) { week ->
            JSONObject().put("name", week.name).put("days", JSONObject().apply {
                week.days.forEach { (day, value) -> put(day.name, dayJson(value)) }
            })
        })
        put("bells", array(schedule.templates) { template ->
            JSONObject().put("name", template.name).put("times", array(template.bells, ::bellJson))
        })
        put("vacations", array(schedule.vacations) {
            JSONObject().put("from", it.from.toString()).put("through", it.through.toString())
        })
        put("exceptions", JSONObject().apply {
            schedule.exceptions.forEach { (date, day) -> put(date.toString(), dayJson(day)) }
        })
    }.toString()

    fun decode(value: String?): SchoolSchedule = runCatching {
        val json = JSONObject(value ?: return SchoolSchedule())
        val weeks = json.getJSONArray("weeks").objects { week ->
            val days = week.getJSONObject("days")
            SchoolWeek(week.getString("name"), days.keys().asSequence().associate {
                DayOfWeek.valueOf(it) to readDay(days.getJSONObject(it))
            })
        }
        val exceptions = json.getJSONObject("exceptions")
        SchoolSchedule(
            weeks.ifEmpty { SchoolSchedule().weeks },
            json.getInt("active").coerceIn(0, (weeks.size - 1).coerceAtLeast(0)),
            json.getJSONArray("bells").objects { BellTemplate(it.getString("name"), it.getJSONArray("times").objects(::readBell)) },
            json.getJSONArray("vacations").objects {
                Vacation(LocalDate.parse(it.getString("from")), LocalDate.parse(it.getString("through")))
            },
            exceptions.keys().asSequence().associate { LocalDate.parse(it) to readDay(exceptions.getJSONObject(it)) },
        )
    }.getOrElse { SchoolSchedule() }

    private fun dayJson(day: SchoolDay) = JSONObject().put("off", day.off).put("lessons",
        array(day.lessons) { bellJson(it.bell).put("subject", it.subject) })

    private fun readDay(value: JSONObject) = SchoolDay(value.getJSONArray("lessons").objects {
        Lesson(it.getString("subject"), readBell(it))
    }, value.getBoolean("off"))

    private fun bellJson(bell: Bell) = JSONObject().put("start", bell.start.toString()).put("end", bell.end.toString())
    private fun readBell(value: JSONObject) = Bell(LocalTime.parse(value.getString("start")), LocalTime.parse(value.getString("end")))

    private fun <T> JSONArray.objects(read: (JSONObject) -> T) = List(length()) { read(getJSONObject(it)) }
    private fun <T> array(values: Iterable<T>, write: (T) -> JSONObject) = JSONArray().apply {
        values.forEach { put(write(it)) }
    }
}
