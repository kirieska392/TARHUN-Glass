package tech.tarhun.glass.engine

import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

fun GlassRemoteViews.applyClock(
    context: Context,
    views: RemoteViews,
    fallback: Int,
    container: Int,
    style: GlassTextStyle,
    baseSp: Float,
    supporting: Boolean = false,
) {
    val customFace = style.family != "system" || style.weight != 400 || style.italic
    val layout = if (customFace) GlassFonts.clockLayout(context, style) else 0
    val dayColor = if (supporting) day.secondary else day.text
    val nightColor = if (supporting) night.secondary else night.text
    val size = baseSp * style.size / 100
    if (layout == 0) {
        views.setViewVisibility(fallback, View.VISIBLE)
        views.setViewVisibility(container, View.GONE)
        applyText(views, fallback, dayColor, nightColor)
        views.setTextViewTextSize(fallback, TypedValue.COMPLEX_UNIT_SP, size)
        views.setFloat(fallback, "setLetterSpacing", style.tracking / 1000f)
        return
    }
    views.setViewVisibility(fallback, View.GONE)
    views.setViewVisibility(container, View.VISIBLE)
    views.removeAllViews(container)
    views.addView(container, RemoteViews(context.packageName, layout).apply {
        val view = R.id.tarhun_live_clock
        applyText(this, view, dayColor, nightColor)
        setTextViewTextSize(view, TypedValue.COMPLEX_UNIT_SP, size)
        setFloat(view, "setLetterSpacing", style.tracking / 1000f)
        if (supporting) {
            setCharSequence(view, "setFormat12Hour", "EEE d MMM")
            setCharSequence(view, "setFormat24Hour", "EEE d MMM")
        }
    })
}
