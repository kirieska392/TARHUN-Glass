package tech.tarhun.glass

import android.Manifest
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.TextClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tech.tarhun.glass.demo.DemoSize
import tech.tarhun.glass.demo.DemoWidgets
import tech.tarhun.glass.demo.R as WidgetR
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassSurface
import tech.tarhun.glass.engine.GlassTheme
import tech.tarhun.glass.engine.GlassTint

@RunWith(AndroidJUnit4::class)
class WidgetIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = AppWidgetManager.getInstance(context)

    @Test
    fun providerMetadataExposesAllThreeSizes() {
        val providers = manager.getInstalledProvidersForPackage(context.packageName, null)
        for (size in DemoSize.entries) {
            val provider = providers.single { it.provider == size.component(context) }
            assertEquals(size.columns, provider.targetCellWidth)
            assertEquals(size.rows, provider.targetCellHeight)
            assertEquals(0, provider.updatePeriodMillis)
            assertEquals(WidgetConfigActivity::class.java.name, provider.configure.className)
        }
    }

    @Test
    fun appWidgetHostRendersTwoIndependentInstances() = runBlocking {
        val host = AppWidgetHost(context, 714)
        val ids = IntArray(2) { host.allocateAppWidgetId() }
        val styles = listOf(
            GlassStyle(GlassTheme.LIGHT, GlassTint.LAVENDER, 72),
            GlassStyle(GlassTheme.DARK, GlassTint.AMBER, 37),
        )
        try {
            instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.BIND_APPWIDGET)
            try {
                assertTrue(manager.bindAppWidgetIdIfAllowed(ids[0], DemoSize.STRIP.component(context)))
                assertTrue(manager.bindAppWidgetIdIfAllowed(ids[1], DemoSize.WIDE.component(context)))
            } finally {
                instrumentation.uiAutomation.dropShellPermissionIdentity()
            }

            val widgets = DemoWidgets(context)
            for ((index, id) in ids.withIndex()) {
                assertTrue(widgets.save(id, styles[index]))
            }
            assertEquals(styles, GlassPreferences(context).styles(ids.asIterable()).values.toList())

            instrumentation.runOnMainSync {
                for ((index, id) in ids.withIndex()) {
                    val view: AppWidgetHostView = host.createView(context, id, manager.getAppWidgetInfo(id))
                    assertNotNull(view.findViewById<TextClock>(WidgetR.id.demo_time))
                    assertNotNull(view.findViewById<TextClock>(WidgetR.id.demo_date))
                    val fill = view.findViewById<View>(WidgetR.id.glass_fill).background as ColorDrawable
                    assertEquals(GlassSurface.palette(styles[index], false).fill, fill.color)
                }
            }
        } finally {
            host.deleteHost()
            GlassPreferences(context).removeWidgets(ids)
        }
        assertFalse(DemoWidgets(context).installedStyles().keys.any { it in ids })
    }
}
