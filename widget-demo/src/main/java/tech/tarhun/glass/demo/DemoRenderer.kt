package tech.tarhun.glass.demo

import android.content.ComponentName
import android.content.Context
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import tech.tarhun.glass.engine.GlassMode
import tech.tarhun.glass.engine.GlassRemoteViews
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.LauncherCapabilities
import tech.tarhun.glass.engine.resolveGlassMode

internal fun renderDemo(
    context: Context,
    id: Int,
    style: GlassStyle,
    capabilities: LauncherCapabilities,
    configure: ComponentName?,
): RemoteViews {
    val mode = resolveGlassMode(style.requestLauncherBlur, capabilities.samsungHome)
    val glass = GlassRemoteViews(style, mode)
    val samsung = glass.mode == GlassMode.SAMSUNG_EXPERIMENT
    val layout = if (samsung) R.layout.demo_widget_experiment else R.layout.demo_widget
    val fill = if (samsung) android.R.id.background else R.id.glass_fill
    val openSettings = configure?.let { editIntent(context, id, it) }
    val variants = linkedMapOf<SizeF, RemoteViews>()
    for (variant in DemoLayout.entries) {
        variants[variant.minimum] = RemoteViews(context.packageName, layout).apply {
            glass.applyBackground(this, fill)
            glass.applyText(this, R.id.demo_time, glass.day.text, glass.night.text)
            glass.applyText(this, R.id.demo_date, glass.day.secondary, glass.night.secondary)
            glass.applyText(this, R.id.demo_mark, glass.day.accent, glass.night.accent)
            setTextViewTextSize(R.id.demo_time, TypedValue.COMPLEX_UNIT_SP, variant.timeSp)
            setViewVisibility(R.id.demo_mark, if (variant == DemoLayout.WIDE) View.VISIBLE else View.GONE)
            openSettings?.let { setOnClickPendingIntent(R.id.demo_root, it) }
        }
    }
    return RemoteViews(variants)
}

private enum class DemoLayout(val minimum: SizeF, val timeSp: Float) {
    STRIP(SizeF(90f, 42f), 22f),
    SQUARE(SizeF(106f, 92f), 34f),
    WIDE(SizeF(205f, 92f), 40f),
}
