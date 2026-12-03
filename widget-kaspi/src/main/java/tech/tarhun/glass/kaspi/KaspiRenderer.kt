package tech.tarhun.glass.kaspi

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.text.format.DateFormat
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import tech.tarhun.glass.engine.GlassMode
import tech.tarhun.glass.engine.GlassWidgetText
import tech.tarhun.glass.engine.WidgetTextSlot
import tech.tarhun.glass.engine.GlassRemoteViews
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.resolveGlassMode
import java.util.Date
import kotlin.math.roundToInt

internal fun renderKaspi(
    context: Context,
    style: GlassStyle,
    options: KaspiOptions,
    balance: KaspiBalance,
    samsungHome: Boolean,
    id: Int,
    host: Bundle,
): RemoteViews {
    val sizes = hostSizes(host)
    return if (sizes.size == 1) kaspiLayout(context, style, options, balance, sizes.first(), samsungHome, id)
    else RemoteViews(sizes.associateWith { kaspiLayout(context, style, options, balance, it, samsungHome, id) })
}

@Suppress("DEPRECATION")
private fun hostSizes(host: Bundle): List<SizeF> {
    val key = AppWidgetManager.OPTION_APPWIDGET_SIZES
    val reported = if (Build.VERSION.SDK_INT >= 33) host.getParcelableArrayList(key, SizeF::class.java)
        else host.getParcelableArrayList<SizeF>(key)
    return reported.orEmpty().filter { it.width.isFinite() && it.height.isFinite() && it.width > 0 && it.height > 0 }
        .distinct().sortedBy { it.width * it.height }.take(4)
        .ifEmpty {
            listOf(SizeF(
                host.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 }?.toFloat() ?: 185f,
                host.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 }?.toFloat() ?: 110f,
            ))
        }
}

fun kaspiLayout(
    context: Context,
    style: GlassStyle,
    options: KaspiOptions,
    balance: KaspiBalance,
    size: SizeF,
    samsungHome: Boolean = false,
    id: Int? = null,
): RemoteViews {
    val mode = resolveGlassMode(style.requestLauncherBlur, samsungHome)
    val glass = GlassRemoteViews(style, mode)
    val experimental = mode == GlassMode.SAMSUNG_EXPERIMENT
    val layout = if (experimental) R.layout.kaspi_widget_experiment else R.layout.kaspi_widget
    val expanded = options.expanded && size.width >= 198f && size.height >= 104f
    val amount = when {
        balance.hidden -> context.getString(R.string.kaspi_hidden)
        balance.amount != null -> Tenge.format(balance.amount)
        else -> context.getString(R.string.kaspi_empty)
    }
    val amountDescription = when {
        balance.hidden -> context.getString(R.string.kaspi_hidden_description)
        balance.amount == null -> context.getString(R.string.kaspi_edit_balance)
        else -> context.getString(R.string.kaspi_amount_description, amount)
    }
    val timestamp = balance.updatedAt?.let { updatedLabel(context, it, size.width >= if (expanded) 232f else 152f) }
        ?: context.getString(R.string.kaspi_no_update)
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    val edit = id?.let { PendingIntent.getActivity(context, it, KaspiWidgets.configIntent(context, it, editAmount = true), flags) }
    val settings = id?.let { PendingIntent.getActivity(context, it, KaspiWidgets.configIntent(context, it), flags) }
    return RemoteViews(context.packageName, layout).apply {
        glass.applyBackground(this, if (experimental) android.R.id.background else R.id.kaspi_fill)
        val padding = if (expanded) 15 else 9
        val pixels = (padding * context.resources.displayMetrics.density).roundToInt()
        setViewPadding(R.id.kaspi_content, pixels, 0, pixels, 0)
        val label = context.getString(if (expanded) R.string.kaspi_balance_expanded else R.string.kaspi_balance)
        val primary = style.typography.value
        val supporting = style.typography.supporting
        val baseAmount = (if (expanded) 37f else 29f) * options.scale / 100
        val contentWidth = size.width - padding * 2
        GlassWidgetText.apply(
            context, this, WidgetTextSlot(R.id.kaspi_amount, R.id.kaspi_amount_image, R.id.kaspi_amount_native),
            amount, amountDescription, primary, baseAmount,
            fitAmount(context, amount, baseAmount * primary.size / 100, contentWidth, size.height - 67),
            contentWidth, size.height - 67, glass.day.text, glass.night.text, action = edit,
        )
        GlassWidgetText.apply(
            context, this, WidgetTextSlot(R.id.kaspi_label, R.id.kaspi_label_image, R.id.kaspi_label_native),
            label, label, supporting, 13f, 13f * supporting.size / 100,
            contentWidth - 44, 29f, glass.day.secondary, glass.night.secondary, action = settings,
        )
        GlassWidgetText.apply(
            context, this, WidgetTextSlot(R.id.kaspi_time, R.id.kaspi_time_image, R.id.kaspi_time_native),
            timestamp, timestamp, supporting, 11f, 11f * supporting.size / 100,
            contentWidth - if (expanded) 112 else 38, 32f, glass.day.secondary, glass.night.secondary,
            visible = options.showUpdated,
        )
        setViewVisibility(R.id.kaspi_edit, if (expanded) View.VISIBLE else View.GONE)
        setViewVisibility(R.id.kaspi_kaspi_label, if (expanded) View.VISIBLE else View.GONE)
        glass.applyText(this, R.id.kaspi_kaspi_label, glass.day.secondary, glass.night.secondary)
        setContentDescription(R.id.kaspi_visibility,
            context.getString(if (balance.hidden) R.string.kaspi_show_balance else R.string.kaspi_hide_balance))
        for ((view, drawable) in listOf(
            R.id.kaspi_visibility to if (balance.hidden) R.drawable.kaspi_ic_eye_off else R.drawable.kaspi_ic_eye,
            R.id.kaspi_edit to R.drawable.kaspi_ic_edit,
            R.id.kaspi_kaspi to R.drawable.kaspi_ic_arrow,
        )) {
            setIcon(view, "setImageIcon", Icon.createWithResource(context, drawable).setTint(glass.day.text),
                Icon.createWithResource(context, drawable).setTint(glass.night.text))
        }
        if (id != null) bindActions(context, id, requireNotNull(edit), requireNotNull(settings))
    }
}

private fun RemoteViews.bindActions(context: Context, id: Int, edit: PendingIntent, settings: PendingIntent) {
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    val toggle = Intent(context, KaspiWidgetProvider::class.java).setAction(KaspiWidgets.TOGGLE)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
    val open = PendingIntent.getActivity(context, id, Intent(context, OpenKaspiActivity::class.java), flags)
    setOnClickPendingIntent(R.id.kaspi_amount, edit)
    setOnClickPendingIntent(R.id.kaspi_amount_image, edit)
    setOnClickPendingIntent(R.id.kaspi_edit, edit)
    setOnClickPendingIntent(R.id.kaspi_label, settings)
    setOnClickPendingIntent(R.id.kaspi_label_image, settings)
    setOnClickPendingIntent(R.id.kaspi_visibility, PendingIntent.getBroadcast(context, id, toggle, flags))
    setOnClickPendingIntent(R.id.kaspi_kaspi, open)
    setOnClickPendingIntent(R.id.kaspi_kaspi_label, open)
}

fun updatedLabel(context: Context, value: Long, includeDate: Boolean = true): String {
    val date = Date(value)
    val time = DateFormat.getTimeFormat(context).format(date)
    return if (includeDate) "${DateFormat.getDateFormat(context).format(date)} · $time" else time
}

private fun fitAmount(context: Context, amount: String, maxSp: Float, width: Float, height: Float): Float {
    val metrics = context.resources.displayMetrics
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) }
    var sp = maxSp
    while (sp > 10f) {
        paint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, metrics)
        if (paint.measureText(amount) <= width * metrics.density &&
            paint.fontMetrics.descent - paint.fontMetrics.ascent <= height * metrics.density) break
        sp -= .5f
    }
    return sp.coerceAtLeast(10f)
}
