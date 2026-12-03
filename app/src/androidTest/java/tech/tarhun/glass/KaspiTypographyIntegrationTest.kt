package tech.tarhun.glass

import android.Manifest
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.SizeF
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextClock
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import tech.tarhun.glass.demo.DemoSize
import tech.tarhun.glass.demo.DemoWidgets
import tech.tarhun.glass.demo.R as DemoR
import tech.tarhun.glass.engine.GlassFonts
import tech.tarhun.glass.engine.GlassPreferences
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassTextStyle
import tech.tarhun.glass.engine.GlassTheme
import tech.tarhun.glass.engine.GlassTypography
import tech.tarhun.glass.engine.R as EngineR
import tech.tarhun.glass.kaspi.KaspiBalance
import tech.tarhun.glass.kaspi.KaspiOptions
import tech.tarhun.glass.kaspi.KaspiWidgetProvider
import tech.tarhun.glass.kaspi.KaspiWidgets
import tech.tarhun.glass.kaspi.R as KaspiR
import tech.tarhun.glass.kaspi.kaspiLayout
import java.io.File
import kotlin.math.roundToInt

@RunWith(AndroidJUnit4::class)
class KaspiTypographyIntegrationTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val manager = AppWidgetManager.getInstance(context)
    private val customStyle = GlassStyle(
        theme = GlassTheme.LIGHT,
        typography = GlassTypography(
            GlassTextStyle("jetbrainsmono", 700, size = 110, tracking = 30),
            GlassTextStyle("outfit", 500, tracking = -15),
        ),
    )

    @Test
    fun bundledFontsAndFallbackCoverRussianKazakhAndTenge() {
        val fonts = GlassFonts.catalog(context).filterNot { it.imported }
        assertEquals(15, fonts.size)
        for (font in fonts) {
            val paint = Paint().apply { typeface = GlassFonts.typeface(context, GlassTextStyle(font.id)) }
            for (letter in "ЁёЖжӘәҒғҚқҢңӨөҰұҮүҺһІі₸") {
                assertTrue("${font.name} $letter", paint.hasGlyph(letter.toString()))
            }
            assertTrue("${font.name} clock layout",
                GlassFonts.clockLayout(context, GlassTextStyle(font.id)) != 0)
        }
    }

    @Test
    fun localTtfImportValidatesAndDeduplicates() {
        val source = File.createTempFile("test-typeface-", ".ttf", context.cacheDir)
        val invalid = File.createTempFile("invalid-font-", ".ttf", context.cacheDir)
        try {
            context.resources.openRawResource(EngineR.font.tarhun_inter_r_100).use { input ->
                source.outputStream().use { input.copyTo(it) }
            }
            val id = GlassFonts.importFont(context, Uri.fromFile(source))
            assertEquals(id, GlassFonts.importFont(context, Uri.fromFile(source)))
            assertTrue(GlassFonts.catalog(context).any { it.id == id && it.imported })
            assertTrue(Paint().apply { typeface = GlassFonts.typeface(context, GlassTextStyle(id)) }.hasGlyph("₸"))
            invalid.writeText("Not a TTF font")
            assertTrue(runCatching { GlassFonts.importFont(context, Uri.fromFile(invalid)) }
                .exceptionOrNull() is IllegalArgumentException)
        } finally {
            source.delete()
            invalid.delete()
        }
    }

    @Test
    fun kaspiBitmapDrawsCustomTextAndReappliesHiddenState() = onMain {
        val size = SizeF(232f, 126f)
        val parent = FrameLayout(context)
        val amount = KaspiBalance(amount = 12_345_670, updatedAt = 1_735_732_800_000)
        val options = KaspiOptions()
        val views = kaspiLayout(context, customStyle, options, amount, size)
        val rendered = views.apply(context, parent)
        val image = rendered.findViewById<ImageView>(KaspiR.id.kaspi_amount_image)
        assertEquals(View.VISIBLE, image.visibility)
        assertTrue(image.drawable is BitmapDrawable)
        assertTrue(image.contentDescription.toString().contains("123 456,7"))
        assertTrue(image.contentDescription.toString().contains("₸"))
        assertEquals("", rendered.findViewById<TextView>(KaspiR.id.kaspi_amount).text.toString())
        kaspiLayout(context, customStyle, options, amount.copy(hidden = true), size).reapply(context, rendered)
        val native = rendered.findViewById<FrameLayout>(KaspiR.id.kaspi_amount_native)
            .findViewById<TextView>(EngineR.id.tarhun_widget_text)
        val maskedDescription = native?.contentDescription ?: image.contentDescription
        assertEquals("Баланс скрыт. Изменить вручную", maskedDescription.toString())
        assertFalse(maskedDescription.toString().contains("123"))
    }

    @Test
    fun nativeTextAndFallbackRenderAllFamiliesAtWidgetSizes() = onMain {
        val fonts = GlassFonts.catalog(context).filterNot { it.imported }
        val value = KaspiBalance(amount = 12_345_670, updatedAt = 1_735_732_800_000)
        for (density in listOf(160, 280, 480)) {
            val display = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
                densityDpi = density
                fontScale = 1f
            })
            for (size in listOf(SizeF(150f, 110f), SizeF(232f, 126f), SizeF(350f, 180f))) {
                for (family in fonts) {
                    val typography = GlassTypography(GlassTextStyle(family.id), GlassTextStyle(family.id))
                    val root = kaspiLayout(display, customStyle.copy(typography = typography), KaspiOptions(), value, size)
                        .apply(display, FrameLayout(display))
                    val native = root.findViewById<FrameLayout>(KaspiR.id.kaspi_amount_native)
                        .findViewById<TextView>(EngineR.id.tarhun_widget_text)
                    val image = root.findViewById<ImageView>(KaspiR.id.kaspi_amount_image)
                    val system = root.findViewById<TextView>(KaspiR.id.kaspi_amount)
                    val description = when {
                        native != null -> native.contentDescription
                        image.visibility == View.VISIBLE -> image.contentDescription
                        else -> system.contentDescription
                    }.toString()
                    assertTrue("${family.name} at $size and $density dpi",
                        description.contains("123 456,7") && description.contains("₸"))
                    if (family.id == "inter") {
                        assertNotNull(native)
                        assertEquals(View.GONE, image.visibility)
                    }
                }
            }
        }
    }

    @Test
    fun rasterPreservesPixelDensityWithoutUpscaling() = onMain {
        val value = KaspiBalance(amount = 12_345_670)
        val size = SizeF(232f, 126f)
        val widths = listOf(160, 280, 480).map { density ->
            val target = context.createConfigurationContext(Configuration(context.resources.configuration).apply {
                densityDpi = density
                fontScale = 1f
            })
            // JetBrains Mono needs the bundled fallback for ₸.
            val root = kaspiLayout(target, customStyle, KaspiOptions(), value, size)
                .apply(target, FrameLayout(target))
            val image = root.findViewById<ImageView>(KaspiR.id.kaspi_amount_image)
            val drawable = image.drawable as BitmapDrawable
            val bitmap = drawable.bitmap
            assertEquals(Bitmap.Config.ARGB_8888, bitmap.config)
            assertEquals(Bitmap.DENSITY_NONE, bitmap.density)
            assertEquals(bitmap.width, drawable.intrinsicWidth)
            assertEquals(bitmap.height, drawable.intrinsicHeight)
            assertEquals(ImageView.ScaleType.CENTER_INSIDE, image.scaleType)
            image.measure(
                View.MeasureSpec.makeMeasureSpec(bitmap.width + 12, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(bitmap.height + 12, View.MeasureSpec.EXACTLY),
            )
            image.layout(0, 0, image.measuredWidth, image.measuredHeight)
            val matrix = FloatArray(9).also(image.imageMatrix::getValues)
            assertEquals(1f, matrix[android.graphics.Matrix.MSCALE_X], 0f)
            assertEquals(1f, matrix[android.graphics.Matrix.MSCALE_Y], 0f)
            bitmap.width
        }
        assertTrue(widths.zipWithNext().all { (a, b) -> a < b })
        assertTrue("High-density source should exceed the old 380px cap: $widths", widths.last() > 380)
    }

    @Test
    fun nativeKaspiTypefaceClearsWhenSwitchingToHiddenFallback() = onMain {
        val size = SizeF(240f, 125f)
        val options = KaspiOptions()
        val balance = KaspiBalance(amount = 12_345_670)
        val inter = customStyle.copy(typography = GlassTypography(GlassTextStyle("inter", 700)))
        val root = kaspiLayout(context, inter, options, balance, size).apply(context, FrameLayout(context))
        val container = root.findViewById<FrameLayout>(KaspiR.id.kaspi_amount_native)
        val text = container.findViewById<TextView>(EngineR.id.tarhun_widget_text)
        assertEquals(700, text.typeface.weight)
        assertTrue(text.text.contains("₸"))
        kaspiLayout(context, GlassStyle(), options, balance.copy(hidden = true), size).reapply(context, root)
        assertEquals(0, container.childCount)
        assertEquals("••••", root.findViewById<TextView>(KaspiR.id.kaspi_amount).text.toString())
    }

    @Test
    fun hostUsesLiveTextClockWithPackagedFont() = runBlocking {
        val host = AppWidgetHost(context, 715)
        val id = host.allocateAppWidgetId()
        try {
            bind(id, DemoSize.WIDE.component(context))
            assertTrue(DemoWidgets(context).save(id, customStyle))
            onMain {
                val view = host.createView(context, id, manager.getAppWidgetInfo(id))
                val time = view.findViewById<View>(DemoR.id.demo_time_font)
                    .findViewById<TextClock>(EngineR.id.tarhun_live_clock)
                val date = view.findViewById<View>(DemoR.id.demo_date_font)
                    .findViewById<TextClock>(EngineR.id.tarhun_live_clock)
                assertNotNull(time)
                assertEquals(700, time.typeface.weight)
                assertEquals(30, (time.letterSpacing * 1000).roundToInt())
                assertEquals("EEE d MMM", date.format24Hour.toString())
            }
        } finally {
            host.deleteHost()
            GlassPreferences(context).removeWidgets(intArrayOf(id))
        }
    }

    @Test
    fun twoRealKaspiInstancesShareBalanceButKeepIndividualSettings() = runBlocking {
        val provider = ComponentName(context, KaspiWidgetProvider::class.java)
        val metadata = manager.getInstalledProvidersForPackage(context.packageName, null)
            .single { it.provider == provider }
        assertEquals(3, metadata.targetCellWidth)
        assertEquals(2, metadata.targetCellHeight)
        assertEquals(0, metadata.updatePeriodMillis)
        val host = AppWidgetHost(context, 716)
        val ids = IntArray(2) { host.allocateAppWidgetId() }
        val widgets = KaspiWidgets(context)
        try {
            ids.forEach { bind(it, provider) }
            assertTrue(widgets.save(ids[0], customStyle, KaspiOptions(showUpdated = false)))
            assertTrue(widgets.save(ids[1], GlassStyle(), KaspiOptions(expanded = false, scale = 85)))
            widgets.saveAmount(10_050)
            if (widgets.balance.first().hidden) widgets.toggle()
            assertEquals(10_050L, widgets.balance.first().amount)
            assertEquals(false, widgets.options(ids[0]).showUpdated)
            assertEquals(85, widgets.options(ids[1]).scale)
            assertEquals(customStyle, widgets.installedStyles()[ids[0]])
            onMain {
                val first = host.createView(context, ids[0], manager.getAppWidgetInfo(ids[0]))
                val second = host.createView(context, ids[1], manager.getAppWidgetInfo(ids[1]))
                assertTrue(first.findViewById<ImageView>(KaspiR.id.kaspi_amount_image)
                    .contentDescription.toString().contains("100,5"))
                assertTrue(second.findViewById<TextView>(KaspiR.id.kaspi_amount).text.toString().contains("100,5"))
            }
            widgets.toggle()
            assertTrue(widgets.balance.first().hidden)
        } finally {
            host.deleteHost()
            GlassPreferences(context).removeWidgets(ids, "kaspi")
        }
    }

    private fun bind(id: Int, provider: ComponentName) {
        instrumentation.uiAutomation.adoptShellPermissionIdentity(Manifest.permission.BIND_APPWIDGET)
        try {
            assertTrue(manager.bindAppWidgetIdIfAllowed(id, provider))
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
    }

    private fun onMain(block: () -> Unit) {
        var result: Result<Unit>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        requireNotNull(result).getOrThrow()
    }
}
