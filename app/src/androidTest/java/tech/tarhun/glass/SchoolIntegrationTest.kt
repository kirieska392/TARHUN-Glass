package tech.tarhun.glass

import android.Manifest
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.res.Configuration
import android.os.SystemClock
import android.util.SizeF
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tech.tarhun.glass.engine.GlassFonts
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassTextStyle
import tech.tarhun.glass.engine.GlassTint
import tech.tarhun.glass.engine.GlassTypography
import tech.tarhun.glass.engine.R as EngineR
import tech.tarhun.glass.school.Bell
import tech.tarhun.glass.school.BellTemplate
import tech.tarhun.glass.school.Lesson
import tech.tarhun.glass.school.R as SchoolR
import tech.tarhun.glass.school.SchoolDay
import tech.tarhun.glass.school.SchoolOptions
import tech.tarhun.glass.school.SchoolProgress
import tech.tarhun.glass.school.SchoolSchedule
import tech.tarhun.glass.school.SchoolScheduleCodec
import tech.tarhun.glass.school.SchoolSize
import tech.tarhun.glass.school.SchoolWeek
import tech.tarhun.glass.school.SchoolWidgets
import tech.tarhun.glass.school.Vacation
import tech.tarhun.glass.school.schoolLayout
import tech.tarhun.glass.school.stateAt
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class SchoolIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = AppWidgetManager.getInstance(context)
    private val date = LocalDate.of(2026, 12, 7)
    private val bell = Bell(LocalTime.of(8, 0), LocalTime.of(8, 40))
    private val next = Bell(LocalTime.of(8, 50), LocalTime.of(9, 30))
    private val day = SchoolDay(listOf(Lesson("Математика", bell), Lesson("История", next)))
    private val schedule = SchoolSchedule(
        weeks = listOf(SchoolWeek("Основное", mapOf(DayOfWeek.MONDAY to day)), SchoolWeek("Короткое")),
        templates = listOf(BellTemplate("Звонки", listOf(bell, next))),
        vacations = listOf(Vacation(date.plusDays(7), date.plusDays(10))),
        exceptions = mapOf(date.plusDays(1) to SchoolDay(off = true)),
    )

    @Test fun allProvidersExposeRequestedSizesAndNoPolling() {
        val providers = manager.getInstalledProvidersForPackage(context.packageName, null)
        for ((format, grid) in SchoolSize.entries.zip(listOf(2 to 1, 2 to 2, 4 to 2))) {
            val provider = providers.single { it.provider == format.component(context) }
            assertEquals(grid.first, provider.targetCellWidth)
            assertEquals(grid.second, provider.targetCellHeight)
            assertEquals(0, provider.updatePeriodMillis)
            assertEquals(SchoolActivity::class.java.name, provider.configure.className)
        }
    }

    @Test fun allFifteenFontsKeepLiveTimerAndCrispWidgetText() = onMain {
        val display = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
            densityDpi = 480
            fontScale = 1f
        })
        val zone = ZoneId.of("Asia/Almaty")
        val now = date.atTime(8, 10).atZone(zone).toInstant()
        val state = schedule.stateAt(now, zone)
        val fonts = GlassFonts.catalog(context).filterNot { it.imported }
        assertEquals(15, fonts.size)
        for (font in fonts) {
            val choice = GlassTextStyle(font.id)
            val style = GlassStyle(typography = GlassTypography(choice, choice))
            for (format in SchoolSize.entries) {
                val parent = FrameLayout(display)
                val root = schoolLayout(display, style, SchoolOptions(), state, format.preview, now, 2_000L).apply(display, parent)
                val timer = root.findViewById<Chronometer>(EngineR.id.tarhun_live_timer)
                assertTrue(timer.isCountDown)
                assertEquals(1_802_000L, timer.base)
                val native = root.findViewById<FrameLayout>(SchoolR.id.school_subject_native)
                    .findViewById<TextView>(EngineR.id.tarhun_widget_text)
                val system = root.findViewById<TextView>(SchoolR.id.school_subject)
                val image = root.findViewById<ImageView>(SchoolR.id.school_subject_image)
                when {
                    native != null -> assertEquals(day.lessons.first().subject, native.text.toString())
                    system.visibility == View.VISIBLE -> assertEquals(day.lessons.first().subject, system.text.toString())
                    else -> {
                        assertNotNull(image.drawable)
                        assertEquals(ImageView.ScaleType.CENTER_INSIDE, image.scaleType)
                        assertEquals(day.lessons.first().subject, image.contentDescription)
                    }
                }
                val progress = root.findViewById<ProgressBar>(SchoolR.id.school_progress_value)
                if (format == SchoolSize.STRIP) assertNull(progress) else assertEquals(25, progress.progress)
            }
        }
    }

    @Test fun nativeTimerIsRemovedAtEndAndCanRestartOnAnotherDay() = onMain {
        val zone = ZoneId.of("UTC")
        val before = date.atTime(8, 39).atZone(zone).toInstant()
        val after = date.atTime(9, 30).atZone(zone).toInstant()
        val parent = FrameLayout(context)
        val size = SizeF(240f, 115f)
        fun render(now: Instant) = schoolLayout(context, GlassStyle(), SchoolOptions(), schedule.stateAt(now, zone),
            size, now, SystemClock.elapsedRealtime())
        val root = render(before).apply(context, parent)
        assertNotNull(root.findViewById<Chronometer>(EngineR.id.tarhun_live_timer))
        render(after).reapply(context, root)
        assertNull(root.findViewById<Chronometer>(EngineR.id.tarhun_live_timer))
        render(before).reapply(context, root)
        assertNotNull(root.findViewById<Chronometer>(EngineR.id.tarhun_live_timer))
    }

    @Test fun persistedScheduleSharedByTwoInstancesWithIndependentAppearance() = runBlocking {
        assertEquals(schedule, SchoolScheduleCodec.decode(SchoolScheduleCodec.encode(schedule)))
        val widgets = SchoolWidgets(context)
        val previous = widgets.schedules.first()
        val host = AppWidgetHost(context, 717)
        val ids = IntArray(2) { host.allocateAppWidgetId() }
        val alternate = SchoolOptions(SchoolProgress.BLUE, true)
        try {
            instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.BIND_APPWIDGET)
            try {
                assertTrue(manager.bindAppWidgetIdIfAllowed(ids[0], SchoolSize.SQUARE.component(context)))
                assertTrue(manager.bindAppWidgetIdIfAllowed(ids[1], SchoolSize.WIDE.component(context)))
            } finally {
                instrumentation.uiAutomation.dropShellPermissionIdentity()
            }
            widgets.changeSchedule { schedule }
            assertTrue(widgets.saveStyle(ids[0], GlassStyle(), SchoolOptions()))
            assertTrue(widgets.saveStyle(ids[1], GlassStyle(tint = GlassTint.AMBER), alternate))
            assertEquals(schedule, SchoolWidgets(context).schedules.first())
            assertEquals(SchoolOptions(), widgets.options(ids[0]))
            assertEquals(alternate, widgets.options(ids[1]))
            assertEquals(GlassTint.AMBER, widgets.installedStyles()[ids[1]]?.tint)
            onMain {
                for (id in ids) {
                    val view = host.createView(context, id, manager.getAppWidgetInfo(id))
                    assertNotNull(view.findViewById<View>(SchoolR.id.school_root))
                }
            }
        } finally {
            host.deleteHost()
            GlassPreferences(context).removeWidgets(ids, "school")
            widgets.changeSchedule { previous }
        }
        assertFalse(widgets.installedStyles().keys.any { it in ids })
    }

    private fun onMain(action: () -> Unit) = instrumentation.runOnMainSync(action)
}
