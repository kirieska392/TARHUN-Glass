package tech.tarhun.glass.engine

import android.content.Context
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews

fun GlassRemoteViews.applyCountdown(
    context: Context,
    views: RemoteViews,
    container: Int,
    style: GlassTextStyle,
    sizeSp: Float,
    baseElapsed: Long?,
) {
    views.removeAllViews(container)
    views.setViewVisibility(container, if (baseElapsed == null) View.GONE else View.VISIBLE)
    if (baseElapsed == null) return

    val layout = GlassFonts.timerLayout(context, style)
    views.addView(container, RemoteViews(context.packageName, layout).apply {
        val id = R.id.tarhun_live_timer
        applyText(this, id, day.text, night.text)
        setTextViewTextSize(id, TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setFloat(id, "setLetterSpacing", style.tracking / 1000f)
        setChronometerCountDown(id, true)
        setChronometer(id, baseElapsed, null, true)
    })
}
