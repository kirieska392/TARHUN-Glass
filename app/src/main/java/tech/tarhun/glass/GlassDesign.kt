package tech.tarhun.glass

import androidx.activity.compose.LocalActivity
import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import tech.tarhun.glass.demo.DemoSize
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassSurface
import tech.tarhun.glass.engine.GlassTheme
import java.util.Date

private val dark = darkColorScheme(
    primary = Color(0xFFB1F2D3),
    onPrimary = Color(0xFF102F25),
    primaryContainer = Color(0xFF244137),
    onPrimaryContainer = Color(0xFFC4F9E0),
    secondary = Color(0xFFA8CCBA),
    onSecondary = Color(0xFF19362B),
    secondaryContainer = Color(0xFF2B493B),
    onSecondaryContainer = Color(0xFFD5EFE0),
    background = Color(0xFF101614),
    onBackground = Color(0xFFEAF5EF),
    surface = Color(0xFF161F1B),
    onSurface = Color(0xFFEAF5EF),
    surfaceVariant = Color(0xFF1D2924),
    onSurfaceVariant = Color(0xFFADC2B8),
    outline = Color(0xFF72877D),
    outlineVariant = Color(0xFF35473E),
)

private val light = lightColorScheme(
    primary = Color(0xFF1E6450),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD0F0E0),
    onPrimaryContainer = Color(0xFF153E31),
    secondary = Color(0xFF466658),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFD5EBDD),
    onSecondaryContainer = Color(0xFF203C30),
    background = Color(0xFFF4F8F4),
    onBackground = Color(0xFF12231C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF12231C),
    surfaceVariant = Color(0xFFE7F0E9),
    onSurfaceVariant = Color(0xFF43584E),
    outline = Color(0xFF62796E),
    outlineVariant = Color(0xFFC7D8CF),
)

@Composable
internal fun TarhunTheme(theme: GlassTheme, content: @Composable () -> Unit) {
    val isDark = when (theme) {
        GlassTheme.SYSTEM -> isSystemInDarkTheme()
        GlassTheme.LIGHT -> false
        GlassTheme.DARK -> true
    }
    val window = LocalActivity.current?.window
    SideEffect {
        window?.let {
            val insets = WindowCompat.getInsetsController(it, it.decorView)
            insets.isAppearanceLightStatusBars = !isDark
            insets.isAppearanceLightNavigationBars = !isDark
        }
    }
    MaterialTheme(colorScheme = if (isDark) dark else light, content = content)
}

@Composable
internal fun GlassMark(modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val mark = Path().apply {
            moveTo(w * .5f, 0f)
            quadraticTo(w * .59f, h * .40f, w, h * .5f)
            quadraticTo(w * .59f, h * .60f, w * .5f, h)
            quadraticTo(w * .41f, h * .60f, 0f, h * .5f)
            quadraticTo(w * .41f, h * .40f, w * .5f, 0f)
            close()
        }
        drawPath(mark, tint)
    }
}

@Composable
internal fun Wordmark() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(13.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            GlassMark(Modifier.size(17.dp))
        }
        Text("TARHUN", fontWeight = FontWeight.Bold, letterSpacing = 1.8.sp, fontSize = 13.sp)
        Text("Glass", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
    }
}

@Composable
internal fun SectionHeader(title: String, description: String) {
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.SemiBold)
        Text(description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(24.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
internal fun GlassPreview(style: GlassStyle, form: DemoSize, compact: Boolean = false) {
    val isDark = isSystemInDarkTheme()
    val palette = GlassSurface.palette(style, isDark)
    val sceneShape = RoundedCornerShape(26.dp)
    Box(
        Modifier.fillMaxWidth().height(if (compact) 170.dp else 200.dp)
            .clip(sceneShape).background(Color(0xFF112720))
            .border(1.dp, Color(0x665AC5A6), sceneShape),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.linearGradient(
                listOf(Color(0xFF071513), Color(0xFF193C35), Color(0xFF0D2729)),
                start = Offset.Zero,
                end = Offset(w, h),
            ))
            drawCircle(
                Brush.radialGradient(
                    listOf(Color(0xFF85D4A9), Color(0xFF2F7869), Color.Transparent),
                    Offset(w * .8f, h * .19f), w * .65f,
                ),
                radius = w * .65f,
                center = Offset(w * .8f, h * .19f),
            )
            val crest = Path().apply {
                moveTo(0f, h * .93f)
                cubicTo(w * .30f, h * .94f, w * .21f, h * .19f, w * .71f, h * .36f)
                cubicTo(w * .86f, h * .42f, w * .89f, h * .2f, w, h * .14f)
                lineTo(w, h)
                lineTo(0f, h)
                close()
            }
            drawPath(crest, Brush.linearGradient(
                listOf(Color(0xFF102322), Color(0xFF296C5D), Color(0xFF9FD8A6), Color(0xFF24534E)),
                Offset(w * .08f, h), Offset(w, h * .13f),
            ))
            drawOval(
                Brush.radialGradient(
                    listOf(Color(0x5555D4BC), Color.Transparent),
                    Offset(w * .18f, h * .86f), w * .31f,
                ),
                topLeft = Offset(-w * .13f, h * .22f),
                size = androidx.compose.ui.geometry.Size(w * .64f, h * 1.2f),
            )
        }
        Text(
            "ПРЕДПРОСМОТР",
            Modifier.align(Alignment.TopStart).padding(15.dp),
            color = Color(0xFFF1FFF6),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.6.sp,
        )
        val tileWidth = when (form) {
            DemoSize.STRIP -> 153.dp
            DemoSize.SQUARE -> if (compact) 110.dp else 135.dp
            DemoSize.WIDE -> if (compact) 185.dp else 245.dp
        }
        val shape = RoundedCornerShape(GlassSurface.RadiusDp.dp)
        val (time, date) = previewClock()
        Box(
            Modifier.align(Alignment.Center).padding(top = 20.dp).widthIn(max = tileWidth)
                .fillMaxWidth(.84f).aspectRatio(form.columns.toFloat() / form.rows)
                .clip(shape).background(Color(palette.fill))
                .background(Brush.verticalGradient(listOf(Color(0x43FFFFFF), Color(0x0FFFFFFF), Color(0x02000000))))
                .border(1.dp, Color(0x44FFFFFF), shape).padding(horizontal = 13.dp),
        ) {
            Column(Modifier.align(Alignment.CenterStart)) {
                val timeSize = when (form) {
                    DemoSize.STRIP -> 25.sp
                    DemoSize.SQUARE -> 34.sp
                    DemoSize.WIDE -> 38.sp
                }
                if (style.typography.value == tech.tarhun.glass.engine.GlassTextStyle()) {
                    Text(time, color = Color(palette.text), fontSize = timeSize, lineHeight = timeSize,
                        fontWeight = FontWeight.Light, maxLines = 1)
                } else {
                    TypographyText(time, style.typography.value, timeSize.value.toInt(), Color(palette.text))
                }
                Spacer(Modifier.height(3.dp))
                TypographyText(date, style.typography.supporting, 11, Color(palette.secondary))
            }
            if (form == DemoSize.WIDE) {
                GlassMark(Modifier.align(Alignment.TopEnd).padding(top = 10.dp).size(13.dp), Color(palette.accent))
            }
        }
        Text(form.label, Modifier.align(Alignment.BottomEnd).padding(14.dp),
            color = Color(0xFFE2F6EB), fontFamily = FontFamily.Monospace, fontSize = 11.sp)
    }
}

@Composable
private fun previewClock(): Pair<String, String> {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val now by produceState(System.currentTimeMillis(), lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = System.currentTimeMillis()
                delay(60_000L - value % 60_000L + 10)
            }
        }
    }
    val date = Date(now)
    return DateFormat.getTimeFormat(context).format(date) to DateFormat.getMediumDateFormat(context).format(date)
}
