package tech.tarhun.glass.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class GlassStyleTest {
    @Test
    fun systemStyleResolvesAgainstHostTheme() {
        val default = GlassStyle()
        assertNotEquals(GlassSurface.palette(default, false), GlassSurface.palette(default, true))
        for (theme in listOf(GlassTheme.DARK, GlassTheme.LIGHT)) {
            val style = default.copy(theme = theme)
            assertEquals(GlassSurface.palette(style, false), GlassSurface.palette(style, true))
        }
    }

    @Test
    fun fillAlwaysUsesAnInteriorAlpha() {
        val low = GlassSurface.palette(GlassStyle(opacity = -10), false)
        val high = GlassSurface.palette(GlassStyle(opacity = 1000), true)
        assertEquals(51, low.fill ushr 24)
        assertEquals(235, high.fill ushr 24)
    }

    @Test
    fun launcherExperimentRequiresTwoConditions() {
        assertEquals(GlassMode.FROSTED, resolveGlassMode(requested = false, samsungHome = false))
        assertEquals(GlassMode.FROSTED, resolveGlassMode(requested = true, samsungHome = false))
        assertEquals(GlassMode.FROSTED, resolveGlassMode(requested = false, samsungHome = true))
        assertEquals(GlassMode.SAMSUNG_EXPERIMENT, resolveGlassMode(requested = true, samsungHome = true))
    }

    @Test
    fun decodingPreservesValidFieldsAndDefaultsMissingFields() {
        val full = GlassStyle(GlassTheme.LIGHT, GlassTint.LAVENDER, 63, true)
        assertEquals(full, GlassStyleCodec.decode(GlassStyleCodec.encode(full)))
        assertEquals(GlassStyle(), GlassStyleCodec.decode(null))
        assertEquals(GlassStyle(GlassTheme.DARK, opacity = 20), GlassStyleCodec.decode("DARK|retired|-7"))
        assertEquals(GlassStyle(), GlassStyleCodec.decode("bad|bad|NaN|maybe"))
    }
}
