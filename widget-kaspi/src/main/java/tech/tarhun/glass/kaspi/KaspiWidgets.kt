package tech.tarhun.glass.kaspi

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.LauncherCapabilities
import java.io.IOException

class KaspiWidgets(context: Context) {
    private val app = context.applicationContext
    private val manager = AppWidgetManager.getInstance(app)
    private val provider = ComponentName(app, KaspiWidgetProvider::class.java)
    private val styleStore = GlassPreferences(app)
    private val store = KaspiStore(app)
    val balance = store.balance

    fun owns(id: Int) = id != AppWidgetManager.INVALID_APPWIDGET_ID && manager.getAppWidgetInfo(id)?.provider == provider

    fun pin() = manager.isRequestPinAppWidgetSupported && manager.requestPinAppWidget(provider, null, null)

    suspend fun installedStyles() = styleStore.styles(ids().asIterable())

    suspend fun options(id: Int) = decodeKaspiOptions(styleStore.widgetOptions(Module, listOf(id))[id])

    suspend fun save(id: Int, style: GlassStyle, options: KaspiOptions): Boolean = updates.withLock {
        if (!owns(id)) return@withLock false
        styleStore.saveWidget(id, style, Module to options.encode())
        publish(intArrayOf(id))
        true
    }

    suspend fun saveAmount(amount: Long) = updates.withLock {
        store.saveAmount(amount)
        publish(ids())
    }

    suspend fun toggle(id: Int? = null) = updates.withLock {
        if (id != null && !owns(id)) return@withLock
        store.toggle()
        publish(ids())
    }

    suspend fun refresh(ids: IntArray = ids()) = updates.withLock { publish(ids) }

    internal suspend fun remove(ids: IntArray) = updates.withLock {
        styleStore.removeWidgets(ids, Module)
    }

    internal suspend fun restore(oldIds: IntArray, newIds: IntArray) = updates.withLock {
        styleStore.restoreWidgets(oldIds, newIds, Module)
        publish(newIds)
    }

    private fun ids() = manager.getAppWidgetIds(provider)

    private suspend fun publish(ids: IntArray) {
        if (ids.isEmpty()) return
        val supported = LauncherCapabilities.read(app).samsungHome
        val balance = store.snapshot()
        val options = styleStore.widgetOptions(Module, ids.asIterable())
        for (id in ids) {
            if (!owns(id)) continue
            val style = styleStore.initializeWidget(id)
            manager.updateAppWidget(id, renderKaspi(app, style, decodeKaspiOptions(options[id]), balance,
                supported, id, manager.getAppWidgetOptions(id)))
        }
    }

    companion object {
        const val EDIT_AMOUNT = "tech.tarhun.glass.kaspi.EDIT_AMOUNT"
        const val TOGGLE = "tech.tarhun.glass.kaspi.TOGGLE"
        private const val Module = "kaspi"
        private val updates = Mutex()

        fun configIntent(context: Context, id: Int? = null, editAmount: Boolean = false): Intent =
            Intent().setClassName(context, "tech.tarhun.glass.KaspiConfigActivity")
                .setAction(if (editAmount || id == null) EDIT_AMOUNT else AppWidgetManager.ACTION_APPWIDGET_CONFIGURE)
                .apply { id?.let { putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, it) } }
    }
}

class KaspiWidgetProvider : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            KaspiWidgets.TOGGLE -> handle(context) {
                toggle(intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID))
            }
            Intent.ACTION_MY_PACKAGE_REPLACED, Intent.ACTION_LOCALE_CHANGED, Intent.ACTION_TIMEZONE_CHANGED ->
                handle(context) { refresh() }
            AppWidgetManager.ACTION_APPWIDGET_RESTORED -> {
                val old = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS)
                val new = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
                if (old != null && new != null && old.size == new.size) handle(context) { restore(old, new) }
            }
            else -> super.onReceive(context, intent)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) =
        handle(context) { refresh(ids) }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) =
        handle(context) { refresh(intArrayOf(id)) }

    override fun onDeleted(context: Context, ids: IntArray) = handle(context) { remove(ids) }

    private fun handle(context: Context, work: suspend KaspiWidgets.() -> Unit) {
        val pending = goAsync()
        scope.launch {
            try {
                KaspiWidgets(context).work()
            } catch (error: IOException) {
                Log.w("KaspiGlass", "Widget storage is unavailable", error)
            } catch (error: IllegalStateException) {
                Log.w("KaspiGlass", "Could not publish widget", error)
            } finally {
                pending.finish()
            }
        }
    }

    private companion object {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    }
}

class OpenKaspiActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openKaspi(this)
        finish()
    }
}

fun openKaspi(context: Context) {
    val launch = context.packageManager.getLaunchIntentForPackage("kz.kaspi.mobile")
    if (launch != null) {
        try {
            context.startActivity(launch)
            return
        } catch (_: ActivityNotFoundException) {
            // Kaspi may have been removed since the package lookup.
        }
    }
    Toast.makeText(context, R.string.kaspi_not_installed, Toast.LENGTH_SHORT).show()
}
