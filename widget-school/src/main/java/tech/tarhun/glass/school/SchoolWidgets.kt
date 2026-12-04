package tech.tarhun.glass.school

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.util.SizeF
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.LauncherCapabilities
import java.io.IOException
import java.time.Instant
import java.time.ZoneId

enum class SchoolSize(
    val label: String, val preview: SizeF, private val receiver: Class<out AppWidgetProvider>,
) {
    STRIP("2×1", SizeF(146f, 54f), SchoolStripProvider::class.java),
    SQUARE("2×2", SizeF(146f, 114f), SchoolSquareProvider::class.java),
    WIDE("4×2", SizeF(292f, 114f), SchoolWideProvider::class.java);

    fun component(context: Context) = ComponentName(context, receiver)
}

class SchoolWidgets(context: Context) {
    private val app = context.applicationContext
    private val manager = AppWidgetManager.getInstance(app)
    private val preferences = GlassPreferences(app)
    private val store = SchoolStore(app)
    val schedules = store.schedules

    fun format(id: Int) = manager.getAppWidgetInfo(id)?.provider?.let { provider ->
        SchoolSize.entries.firstOrNull { it.component(app) == provider }
    }
    fun pin(size: SchoolSize) = manager.isRequestPinAppWidgetSupported &&
        manager.requestPinAppWidget(size.component(app), null, null)
    fun canScheduleExactly() = app.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
    suspend fun installedStyles() = preferences.styles(ids())
    suspend fun options(id: Int) = SchoolOptions.decode(preferences.widgetOptions(Module, listOf(id))[id])

    suspend fun saveStyle(id: Int, style: GlassStyle, options: SchoolOptions): Boolean = updates.withLock {
        if (format(id) == null) return@withLock false
        preferences.saveWidget(id, style, Module to options.encode())
        publish()
        true
    }

    suspend fun changeSchedule(transform: (SchoolSchedule) -> SchoolSchedule) = updates.withLock {
        store.change(transform)
        publish()
    }

    suspend fun refresh() = updates.withLock { publish() }

    internal suspend fun remove(ids: IntArray) = updates.withLock {
        preferences.removeWidgets(ids, Module)
        publish()
    }

    internal suspend fun restore(old: IntArray, new: IntArray) = updates.withLock {
        preferences.restoreWidgets(old, new, Module)
        publish()
    }

    private fun ids() = SchoolSize.entries.flatMap { manager.getAppWidgetIds(it.component(app)).asIterable() }

    private suspend fun publish() {
        val ids = ids()
        val alarms = SchoolAlarms(app)
        if (ids.isEmpty()) {
            alarms.replace(null, null)
            return
        }
        val schedule = schedules.first()
        val options = preferences.widgetOptions(Module, ids)
        val samsung = LauncherCapabilities.read(app).samsungHome
        val now = Instant.now()
        val elapsed = SystemClock.elapsedRealtime()
        val state = schedule.stateAt(now, ZoneId.systemDefault())
        // Install transition alarms even if the widget host rejects a particular update.
        alarms.replace(state.nextBoundary, state.nextProgress)
        for (id in ids) {
            val format = format(id) ?: continue
            val style = preferences.initializeWidget(id)
            val views = renderSchool(app, style, SchoolOptions.decode(options[id]), state, now, elapsed,
                samsung, id, manager.getAppWidgetOptions(id), format)
            try {
                manager.updateAppWidget(id, views)
            } catch (error: IllegalArgumentException) {
                Log.w("GlassSchool", "Widget host rejected the update", error)
            }
        }
    }

    companion object {
        const val TODAY = "tech.tarhun.glass.school.TODAY"
        private const val Module = "school"
        private val updates = Mutex()

        fun todayIntent(context: Context) = Intent(TODAY)
            .setClassName(context, "tech.tarhun.glass.SchoolActivity")
        fun configIntent(context: Context, id: Int) = todayIntent(context)
            .setAction(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    }
}

internal class SchoolAlarms(context: Context) {
    private val manager = context.getSystemService(AlarmManager::class.java)
    private val transition = pending(context, 0)
    private val progress = pending(context, 1)
    private val recovery = pending(context, 2)

    fun replace(boundary: Instant?, step: Instant?) {
        manager.cancel(recovery)
        if (boundary == null) manager.cancel(transition)
        else {
            val time = boundary.toEpochMilli()
            if (manager.canScheduleExactAlarms()) {
                try {
                    manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, transition)
                    // The system cancels exact alarms when the user revokes access.
                    manager.setAndAllowWhileIdle(AlarmManager.RTC, time + 60_000, recovery)
                } catch (_: SecurityException) {
                    manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, transition)
                }
            } else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time, transition)
        }
        if (step == null) manager.cancel(progress)
        else manager.set(AlarmManager.RTC, step.toEpochMilli(), progress)
    }

    private fun pending(context: Context, request: Int) = PendingIntent.getBroadcast(
        context, request, Intent(context, SchoolRefreshReceiver::class.java).setAction(Refresh),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val Refresh = "tech.tarhun.glass.school.REFRESH"
    }
}

class SchoolRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            SchoolAlarms.Refresh,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> runSchoolAsync(goAsync(), context) { refresh() }
        }
    }
}

abstract class SchoolProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AppWidgetManager.ACTION_APPWIDGET_RESTORED) {
            val old = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS)
            val new = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
            if (old != null && new != null && old.size == new.size) {
                runSchoolAsync(goAsync(), context) { restore(old, new) }
            }
        } else super.onReceive(context, intent)
    }
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        runSchoolAsync(goAsync(), context) { refresh() }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        runSchoolAsync(goAsync(), context) { refresh() }

    override fun onDeleted(context: Context, ids: IntArray) =
        runSchoolAsync(goAsync(), context) { remove(ids) }

    override fun onDisabled(context: Context) = runSchoolAsync(goAsync(), context) { refresh() }
}

class SchoolStripProvider : SchoolProvider()
class SchoolSquareProvider : SchoolProvider()
class SchoolWideProvider : SchoolProvider()

private val schoolUpdates = CoroutineScope(SupervisorJob() + Dispatchers.Default)
private fun runSchoolAsync(pending: BroadcastReceiver.PendingResult, context: Context, block: suspend SchoolWidgets.() -> Unit) {
    schoolUpdates.launch {
        try {
            SchoolWidgets(context).block()
        } catch (error: IOException) {
            Log.w("GlassSchool", "Could not access local schedule", error)
        } catch (error: IllegalStateException) {
            Log.w("GlassSchool", "Could not update widgets", error)
        } finally {
            pending.finish()
        }
    }
}
