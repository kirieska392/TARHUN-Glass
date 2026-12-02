package tech.tarhun.glass.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import android.util.LruCache
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import java.text.BreakIterator
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt

data class WidgetTextSlot(val textView: Int, val imageView: Int)

object GlassWidgetText {
    private data class RasterKey(
        val text: String, val style: GlassTextStyle, val baseSp: Float,
        val width: Int, val height: Int, val density: Int, val fontScale: Float, val color: Int,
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
    ) {
        val style = raw.normalized()
        val customFace = style.family != "system" || style.weight != 400 || style.italic
        val day = if (visible && customFace) bitmap(context, text, style, baseSp, widthDp, heightDp, dayColor) else null
        val night = if (day == null) null else if (dayColor == nightColor) day
            else bitmap(context, text, style, baseSp, widthDp, heightDp, nightColor)
        if (day != null && night != null) {
            views.setTextViewText(slot.textView, "")
            views.setContentDescription(slot.textView, null)
            views.setViewVisibility(slot.textView, View.GONE)
            views.setViewVisibility(slot.imageView, View.VISIBLE)
            views.setIcon(slot.imageView, "setImageIcon", Icon.createWithBitmap(day), Icon.createWithBitmap(night))
            views.setContentDescription(slot.imageView, description)
        } else {
            views.setViewVisibility(slot.textView, if (visible) View.VISIBLE else View.INVISIBLE)
            views.setViewVisibility(slot.imageView, View.GONE)
            views.setImageViewBitmap(slot.imageView, null)
            views.setContentDescription(slot.imageView, null)
            views.setTextViewText(slot.textView, text)
            if (description.isNotEmpty()) views.setContentDescription(slot.textView, description)
            views.setTextViewTextSize(slot.textView, TypedValue.COMPLEX_UNIT_SP, nativeSp)
            views.setFloat(slot.textView, "setLetterSpacing", style.tracking / 1000f)
            views.setColorInt(slot.textView, "setTextColor", dayColor, nightColor)
        }
    }

    private fun bitmap(
        context: Context, text: String, style: GlassTextStyle, baseSp: Float,
        widthDp: Float, heightDp: Float, color: Int,
    ): Bitmap? {
        val metrics = context.resources.displayMetrics
        if (text.isEmpty() || widthDp <= 0f || heightDp <= 0f) return null
        val widthPx = (widthDp * metrics.density).coerceAtLeast(1f)
        val heightPx = (heightDp * metrics.density).coerceAtLeast(1f)
        val ratio = min(1f, min(380f / widthPx, 92f / heightPx))
        val width = (widthPx * ratio).roundToInt().coerceAtLeast(1)
        val height = (heightPx * ratio).roundToInt().coerceAtLeast(1)
        val density = (metrics.densityDpi * ratio).roundToInt().coerceAtLeast(1)
        val key = RasterKey(text, style, baseSp, width, height, density,
            context.resources.configuration.fontScale, color)
        images.get(key)?.let { return it }

        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            typeface = GlassFonts.typeface(context, style)
            this.color = color
        }
        val parts = if (style.tracking == 0) listOf(text) else graphemes(text)
        val padding = (metrics.density * ratio * 2f).coerceAtLeast(1f)
        val maxSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, baseSp * style.size / 100, metrics) * ratio
        var fontSize = maxSize
        val minSize = 8f * metrics.density * ratio
        var measuredWidth: Float
        var measuredHeight: Float
        var step: Float
        do {
            paint.textSize = fontSize
            step = fontSize * style.tracking / 1000
            measuredWidth = parts.sumOf { paint.measureText(it).toDouble() }.toFloat() + (parts.size - 1) * step
            measuredHeight = paint.fontMetrics.bottom - paint.fontMetrics.top
            if (measuredWidth + 2 * padding <= width && measuredHeight + 2 * padding <= height) break
            fontSize -= maxOf(0.5f, metrics.density * ratio / 2)
        } while (fontSize >= minSize)
        if (measuredWidth + 2 * padding > width || measuredHeight + 2 * padding > height) return null

        val bitmap = Bitmap.createBitmap(
            ceil(measuredWidth + 2 * padding).toInt().coerceIn(1, width),
            ceil(measuredHeight + 2 * padding).toInt().coerceIn(1, height),
            Bitmap.Config.ARGB_8888,
        )
        bitmap.density = density
        val canvas = Canvas(bitmap)
        var x = padding
        val baseline = padding - paint.fontMetrics.top
        for (part in parts) {
            canvas.drawText(part, x, baseline, paint)
            x += paint.measureText(part) + step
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
