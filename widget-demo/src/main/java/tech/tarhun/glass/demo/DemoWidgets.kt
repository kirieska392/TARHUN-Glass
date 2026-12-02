package tech.tarhun.glass.demo

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.LauncherCapabilities
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.IOException

enum class DemoSize(
    val columns: Int,
    val rows: Int,
    val receiver: Class<out AppWidgetProvider>,
) {
    STRIP(2, 1, DemoStripProvider::class.java),
    SQUARE(2, 2, DemoSquareProvider::class.java),
    WIDE(4, 2, DemoWideProvider::class.java);

    val label get() = "$columns×$rows"
    fun component(context: Context) = ComponentName(context, receiver)
}

class DemoWidgets(context: Context) {
    private val app = context.applicationContext
    private val manager = AppWidgetManager.getInstance(app)
    private val preferences = GlassPreferences(app)

    fun sizeOf(id: Int): DemoSize? {
        val provider = manager.getAppWidgetInfo(id)?.provider
        return DemoSize.entries.find { it.component(app) == provider }
    }

    fun requestPin(size: DemoSize): Boolean =
        manager.isRequestPinAppWidgetSupported &&
            manager.requestPinAppWidget(size.component(app), null, null)

    suspend fun installedStyles(): Map<Int, GlassStyle> = preferences.styles(installedIds())

    suspend fun save(id: Int, style: GlassStyle): Boolean = updates.withLock {
        val info = manager.getAppWidgetInfo(id)
        if (sizeOf(id) == null || info == null) return@withLock false
        val views = renderDemo(app, id, style.normalized(), LauncherCapabilities.read(app), info.configure)
        preferences.saveWidget(id, style)
        manager.updateAppWidget(id, views)
        true
    }

    suspend fun refreshAll() = updates.withLock {
        publish(installedIds())
    }

    internal suspend fun refresh(ids: IntArray) = updates.withLock {
        publish(ids.asIterable())
    }

    internal suspend fun remove(ids: IntArray) = updates.withLock {
        preferences.removeWidgets(ids)
    }

    internal suspend fun restore(oldIds: IntArray, newIds: IntArray) = updates.withLock {
        preferences.restoreWidgets(oldIds, newIds)
        publish(newIds.asIterable())
    }

    private suspend fun publish(ids: Iterable<Int>) {
        val capabilities = LauncherCapabilities.read(app)
        for (id in ids) {
            val info = manager.getAppWidgetInfo(id)
            if (info == null || sizeOf(id) == null) continue
            val style = preferences.initializeWidget(id)
            manager.updateAppWidget(id, renderDemo(app, id, style, capabilities, info.configure))
        }
    }

    private fun installedIds() = DemoSize.entries
        .flatMap { manager.getAppWidgetIds(it.component(app)).asIterable() }
        .sorted()

    private companion object {
        val updates = Mutex()
    }
}

internal fun editIntent(context: Context, id: Int, configure: ComponentName): PendingIntent =
    PendingIntent.getActivity(
        context,
        id,
        Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
            .setComponent(configure)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

abstract class DemoProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == AppWidgetManager.ACTION_APPWIDGET_RESTORED) {
            val oldIds = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS)
            val newIds = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
            if (oldIds != null && newIds != null && oldIds.size == newIds.size && newIds.isNotEmpty()) {
                completeAsync(context) { restore(oldIds, newIds) }
            }
            return
        }
        super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        completeAsync(context) { refresh(ids) }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle,
    ) = completeAsync(context) { refresh(intArrayOf(appWidgetId)) }

    override fun onDeleted(context: Context, ids: IntArray) =
        completeAsync(context) { remove(ids) }

    private fun completeAsync(context: Context, action: suspend DemoWidgets.() -> Unit) {
        val result = goAsync()
        val widgets = DemoWidgets(context)
        scope.launch {
            try {
                widgets.action()
            } catch (error: IOException) {
                Log.w("GlassDemo", "Could not read or write widget settings", error)
            } catch (error: IllegalStateException) {
                Log.w("GlassDemo", "Could not update widget", error)
            } finally {
                result.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
}

class DemoStripProvider : DemoProvider()
class DemoSquareProvider : DemoProvider()
class DemoWideProvider : DemoProvider()
