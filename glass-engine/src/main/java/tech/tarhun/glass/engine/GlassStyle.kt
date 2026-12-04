package tech.tarhun.glass.engine

enum class GlassTheme { SYSTEM, LIGHT, DARK }
enum class GlassTint { MINT, NEUTRAL, LAVENDER, AMBER }

data class GlassStyle(
    val theme: GlassTheme = GlassTheme.SYSTEM,
    val tint: GlassTint = GlassTint.MINT,
    val opacity: Int = 56,
    val requestLauncherBlur: Boolean = false,
    val typography: GlassTypography = GlassTypography(),
) {
    fun normalized() = copy(opacity = opacity.coerceIn(MIN_OPACITY, MAX_OPACITY))

    companion object {
        const val MIN_OPACITY = 20
        const val MAX_OPACITY = 92
    }
}

data class GlassPalette(
    val fill: Int,
    val text: Int,
    val secondary: Int,
    val accent: Int,
)

object GlassSurface {
    const val RadiusDp = 22

    fun palette(style: GlassStyle, nightMode: Boolean): GlassPalette {
        val dark = when (style.theme) {
            GlassTheme.SYSTEM -> nightMode
            GlassTheme.LIGHT -> false
            GlassTheme.DARK -> true
        }
        val fill = when (style.tint) {
            GlassTint.MINT -> if (dark) 0x112A24 else 0xD8FFF0
            GlassTint.NEUTRAL -> if (dark) 0x242829 else 0xF2F5F3
            GlassTint.LAVENDER -> if (dark) 0x282239 else 0xEDE3FF
            GlassTint.AMBER -> if (dark) 0x302619 else 0xFFF0D6
        }
        val accent = when (style.tint) {
            GlassTint.MINT -> if (dark) 0xA7F9D6 else 0x0D483A
            GlassTint.NEUTRAL -> if (dark) 0xDDE4E1 else 0x303939
            GlassTint.LAVENDER -> if (dark) 0xE2CDFF else 0x513779
            GlassTint.AMBER -> if (dark) 0xFFDEA6 else 0x614219
        }
        val alpha = (style.normalized().opacity * 255 + 50) / 100
        return GlassPalette(
            fill = (alpha shl 24) or fill,
            text = opaque(if (dark) 0xF2FFF9 else 0x121D19),
            secondary = opaque(if (dark) 0xDCEFE7 else 0x25352F),
            accent = opaque(accent),
        )
    }

    private fun opaque(rgb: Int) = rgb or 0xFF000000.toInt()
}

enum class GlassMode { FROSTED, SAMSUNG_EXPERIMENT }

fun resolveGlassMode(requested: Boolean, samsungHome: Boolean): GlassMode =
    if (requested && samsungHome) GlassMode.SAMSUNG_EXPERIMENT else GlassMode.FROSTED
