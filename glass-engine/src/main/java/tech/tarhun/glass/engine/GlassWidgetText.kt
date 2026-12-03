package tech.tarhun.glass.engine

import android.app.PendingIntent
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Icon
import android.text.TextPaint
import android.util.LruCache
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

data class WidgetTextSlot(val textView: Int, val imageView: Int, val nativeContainer: Int)

object GlassWidgetText {
    private data class RasterKey(
        val text: String, val style: GlassTextStyle, val baseSp: Float,
        val width: Int, val height: Int, val densityDpi: Int, val fontScale: Float,
        val locales: String, val color: Int,
    )

    private val images = object : LruCache<RasterKey, Bitmap>(3 * 1024 * 1024) {
        override fun sizeOf(key: RasterKey, value: Bitmap) = value.allocationByteCount
    }

    fun apply(
        context: Context,
        views: RemoteViews,
        slot: WidgetTextSlot,
        text: String,
        description: String,
        raw: GlassTextStyle,
        baseSp: Float,
        nativeSp: Float,
        widthDp: Float,
        heightDp: Float,
        dayColor: Int,
        nightColor: Int,
        visible: Boolean = true,
        action: PendingIntent? = null,
    ) {
        val style = raw.normalized()
        val customFace = style.family != "system" || style.weight != 400 || style.italic
        val layout = if (visible && customFace) GlassFonts.textLayout(context, style, text) else 0
        val raster = visible && customFace && layout == 0
        val day = if (raster) bitmap(context, text, style, baseSp, widthDp, heightDp, dayColor) else null
        val night = if (day == null) null else if (dayColor == nightColor) day
            else bitmap(context, text, style, baseSp, widthDp, heightDp, nightColor)
        val hasImages = day != null && night != null
        val fallback = layout == 0 && !hasImages

        views.removeAllViews(slot.nativeContainer)
        views.setViewVisibility(slot.nativeContainer, if (layout != 0) View.VISIBLE else View.GONE)
        views.setViewVisibility(slot.textView, if (fallback && visible) View.VISIBLE else View.GONE)
        views.setViewVisibility(slot.imageView, if (hasImages) View.VISIBLE else View.GONE)
        views.setTextViewText(slot.textView, "")
        views.setContentDescription(slot.textView, null)
        views.setContentDescription(slot.imageView, null)
        if (!hasImages) views.setImageViewBitmap(slot.imageView, null)

        when {
            layout != 0 -> {
                val fitted = fit(context, text, style, baseSp, widthDp, heightDp)
                val sp = fitted?.sp ?: nativeSp
                views.addView(slot.nativeContainer, RemoteViews(context.packageName, layout).apply {
                    writeText(R.id.tarhun_widget_text, text, description, style, sp, dayColor, nightColor)
                    action?.let { setOnClickPendingIntent(R.id.tarhun_widget_text, it) }
                })
            }
            day != null && night != null -> {
                views.setIcon(slot.imageView, "setImageIcon", Icon.createWithBitmap(day), Icon.createWithBitmap(night))
                views.setContentDescription(slot.imageView, description)
            }
            fallback && visible -> views.writeText(
                slot.textView, text, description, style, nativeSp, dayColor, nightColor,
            )
        }
    }

    private fun RemoteViews.writeText(
        id: Int, text: String, description: String, style: GlassTextStyle, sp: Float, day: Int, night: Int,
    ) {
        setTextViewText(id, text)
        setContentDescription(id, description.takeIf(String::isNotEmpty))
        setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sp)
        setFloat(id, "setLetterSpacing", style.tracking / 1000f)
        setColorInt(id, "setTextColor", day, night)
    }

    private data class FittedText(
        val paint: TextPaint, val parts: List<String>, val step: Float, val sp: Float,
        val width: Int, val height: Int, val left: Float, val baseline: Float,
    )

    // These limits bound memory by fitting the font first. The bitmap itself always maps 1:1 to pixels.
    private const val MaxAmountPixels = 96_000
    private const val MaxCaptionPixels = 24_000

    private fun fit(
        context: Context, text: String, style: GlassTextStyle, baseSp: Float,
        widthDp: Float, heightDp: Float, maxPixels: Int = Int.MAX_VALUE,
    ): FittedText? {
        if (text.isEmpty() || !widthDp.isFinite() || !heightDp.isFinite() || widthDp <= 0 || heightDp <= 0) return null
        val metrics = context.resources.displayMetrics
        val width = floor(widthDp * metrics.density).toInt()
        val height = floor(heightDp * metrics.density).toInt()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = GlassFonts.typeface(context, style)
            textLocales = context.resources.configuration.locales
        }
        val parts = if (style.tracking == 0) listOf(text) else graphemes(text)
        val bounds = Rect()
        var sp = baseSp * style.size / 100f
        while (sp >= 8f) {
            // TypedValue also handles Android's nonlinear conversion at large font scales.
            paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
            val step = paint.textSize * style.tracking / 1000
            val fm = paint.fontMetrics
            var end = 0f
            var left = 0f
            var right = 0f
            var top = fm.ascent
            var bottom = fm.descent
            for (part in parts) {
                paint.getTextBounds(part, 0, part.length, bounds)
                left = minOf(left, end + bounds.left)
                right = maxOf(right, end + bounds.right)
                top = minOf(top, bounds.top.toFloat())
                bottom = maxOf(bottom, bounds.bottom.toFloat())
                end += paint.measureText(part) + step
            }
            val contentWidth = maxOf(right, end - step)
            // One pixel protects antialiased edge samples and glyph overhangs.
            val bitmapWidth = ceil(contentWidth - left).toInt() + 2
            val bitmapHeight = ceil(bottom - top).toInt() + 2
            if (bitmapWidth <= width && bitmapHeight <= height && bitmapWidth.toLong() * bitmapHeight <= maxPixels) {
                return FittedText(paint, parts, step, sp, bitmapWidth, bitmapHeight, 1f - left, 1f - top)
            }
            sp -= 0.5f
        }
        return null
    }

    private fun bitmap(
        context: Context, text: String, style: GlassTextStyle, baseSp: Float,
        widthDp: Float, heightDp: Float, color: Int,
    ): Bitmap? {
        val resources = context.resources
        val metrics = resources.displayMetrics
        val configuration = resources.configuration
        val key = RasterKey(text, style, baseSp, floor(widthDp * metrics.density).toInt(),
            floor(heightDp * metrics.density).toInt(), metrics.densityDpi, configuration.fontScale,
            configuration.locales.toLanguageTags(), color)
        images.get(key)?.let { return it }

        val maxPixels = if (baseSp >= 20f) MaxAmountPixels else MaxCaptionPixels
        val fitted = fit(context, text, style, baseSp, widthDp, heightDp, maxPixels) ?: return null
        val bitmap = Bitmap.createBitmap(fitted.width, fitted.height, Bitmap.Config.ARGB_8888)
        bitmap.density = Bitmap.DENSITY_NONE
        val canvas = Canvas(bitmap)
        fitted.paint.color = color
        var x = fitted.left
        for (part in fitted.parts) {
            canvas.drawText(part, x, fitted.baseline, fitted.paint)
            x += fitted.paint.measureText(part) + fitted.step
        }
        images.put(key, bitmap)
        return bitmap
    }

    private fun graphemes(text: String): List<String> {
        val boundaries = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(text) }
        return buildList {
            var start = boundaries.first()
            var end = boundaries.next()
            while (end != BreakIterator.DONE) {
                add(text.substring(start, end))
                start = end
                end = boundaries.next()
            }
        }
    }
}
