package tech.tarhun.glass.school

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import tech.tarhun.glass.engine.GlassMode
import tech.tarhun.glass.engine.GlassRemoteViews
import tech.tarhun.glass.engine.GlassStyle
import tech.tarhun.glass.engine.GlassTint
import tech.tarhun.glass.engine.GlassWidgetText
import tech.tarhun.glass.engine.WidgetTextSlot
import tech.tarhun.glass.engine.applyCountdown
import tech.tarhun.glass.engine.resolveGlassMode
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

enum class SchoolProgress(val label: String, internal val layout: Int) {
    MINT("Мятный", R.layout.school_progress_mint),
    LAVENDER("Сиреневый", R.layout.school_progress_lavender),
    AMBER("Янтарный", R.layout.school_progress_amber),
    BLUE("Синий", R.layout.school_progress_blue),
}

data class SchoolOptions(val color: SchoolProgress = SchoolProgress.MINT, val stateTint: Boolean = false) {
    fun encode() = "${color.name}|$stateTint"
    companion object {
        fun decode(value: String?): SchoolOptions {
            val parts = value?.split('|').orEmpty()
            return SchoolOptions(SchoolProgress.entries.firstOrNull { it.name == parts.firstOrNull() }
                ?: SchoolProgress.MINT, parts.getOrNull(1) == "true")
        }
    }
}

val SchoolTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

fun SchoolState.subjectLine(): String = current?.subject
    ?: if (phase == SchoolPhase.BEFORE) next?.subject ?: phase.label else phase.label

private fun SchoolPhase.tint() = when (this) {
    SchoolPhase.LESSON -> GlassTint.MINT
    SchoolPhase.BREAK -> GlassTint.AMBER
    SchoolPhase.BEFORE, SchoolPhase.VACATION -> GlassTint.LAVENDER
    else -> GlassTint.NEUTRAL
}

internal fun renderSchool(
    context: Context, style: GlassStyle, options: SchoolOptions, state: SchoolState,
    now: Instant, elapsed: Long, samsung: Boolean, id: Int, host: Bundle, format: SchoolSize,
): RemoteViews {
    val reported = if (Build.VERSION.SDK_INT >= 33) host.getParcelableArrayList(
        AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java,
    ) else @Suppress("DEPRECATION") host.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
    val sizes = reported.orEmpty().filter { it.width.isFinite() && it.height.isFinite() && it.width > 0 && it.height > 0 }
        .distinct().sortedBy { it.width * it.height }.let { if (it.size > 4) it.take(2) + it.takeLast(2) else it }
        .ifEmpty {
            listOf(SizeF(
                host.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 }?.toFloat() ?: format.preview.width,
                host.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT).takeIf { it > 0 }?.toFloat() ?: format.preview.height,
            ))
        }
    val layouts = sizes.associateWith { schoolLayout(context, style, options, state, it, now, elapsed, samsung, id) }
    return if (layouts.size == 1) layouts.values.first() else RemoteViews(layouts)
}

fun schoolLayout(
    context: Context, style: GlassStyle, options: SchoolOptions, state: SchoolState,
    size: SizeF, now: Instant, elapsed: Long, samsung: Boolean = false, id: Int? = null,
): RemoteViews {
    val mode = resolveGlassMode(style.requestLauncherBlur, samsung)
    val surface = GlassRemoteViews(if (options.stateTint) style.copy(tint = state.phase.tint()) else style, mode)
    val experiment = mode == GlassMode.SAMSUNG_EXPERIMENT
    val standard = size.height >= 86f
    val wide = standard && size.width >= 210f
    val narrowHeight = size.height < 104f
    val contentWidth = (size.width - 20f).coerceAtLeast(24f)
    val locale = context.resources.configuration.locales[0]
    val weekday = state.date.dayOfWeek.getDisplayName(if (wide) TextStyle.FULL else TextStyle.SHORT, locale)
    val heading = if (wide && state.index != null) "$weekday · урок ${state.index} из ${state.lessons.size}" else weekday
    val detail = state.current?.bell?.let { "${it.start.format(SchoolTimeFormat)}–${it.end.format(SchoolTimeFormat)}" }
        ?: state.phase.label
    val primary = style.typography.value.normalized()
    val supporting = style.typography.supporting.normalized()
    val remainingMs = state.countdownEnd?.let { Duration.between(now, it).toMillis() }?.takeIf { it > 0 }
    val action = id?.let {
        PendingIntent.getActivity(context, it, SchoolWidgets.todayIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }
    return RemoteViews(context.packageName, if (experiment) R.layout.school_widget_experiment else R.layout.school_widget).apply {
        surface.applyBackground(this, if (experiment) android.R.id.background else R.id.school_fill)
        fun text(slot: WidgetTextSlot, value: String, main: Boolean = false, visible: Boolean, maxHeight: Float) {
            val choice = if (main) primary else supporting
            val base = if (main) if (wide && !narrowHeight) 19f else 14f else if (wide && !narrowHeight) 11f else 9f
            GlassWidgetText.apply(context, this, slot, value, value, choice, base,
                (base * choice.size / 100f).coerceAtMost(maxHeight * .85f),
                contentWidth, maxHeight,
                if (main) surface.day.text else surface.day.secondary,
                if (main) surface.night.text else surface.night.secondary,
                visible = visible, action = action)
        }
        text(Heading, heading, visible = standard, maxHeight = if (narrowHeight) 11f else 13f)
        text(Subject, state.subjectLine(), main = true, visible = true, maxHeight = if (standard && !narrowHeight) 22f else 16f)
        val timerSp = ((if (wide) 25f else if (standard) 20f else 16f) * primary.size / 100f)
            .coerceAtMost(if (standard && !narrowHeight) 28f else if (standard) 21f else 17f)
        surface.applyCountdown(context, this, R.id.school_timer, primary, timerSp,
            remainingMs?.let { elapsed + it })
        text(Detail, detail, visible = wide, maxHeight = if (narrowHeight) 11f else 13f)
        text(Next, state.next?.let { "Далее · ${it.subject}" }.orEmpty(),
            visible = standard && state.next != null && state.phase != SchoolPhase.BEFORE, maxHeight = if (narrowHeight) 11f else 14f)
        removeAllViews(R.id.school_progress)
        val progress = state.progress
        setViewVisibility(R.id.school_progress, if (standard && progress != null) View.VISIBLE else View.GONE)
        if (standard && progress != null) {
            addView(R.id.school_progress, RemoteViews(context.packageName, options.color.layout).apply {
                setProgressBar(R.id.school_progress_value, 100, progress, false)
                setContentDescription(R.id.school_progress_value, "Прогресс урока · $progress%")
            })
        }
        action?.let { setOnClickPendingIntent(R.id.school_root, it) }
    }
}

private val Heading = WidgetTextSlot(R.id.school_heading, R.id.school_heading_image, R.id.school_heading_native)
private val Subject = WidgetTextSlot(R.id.school_subject, R.id.school_subject_image, R.id.school_subject_native)
private val Detail = WidgetTextSlot(R.id.school_detail, R.id.school_detail_image, R.id.school_detail_native)
private val Next = WidgetTextSlot(R.id.school_next, R.id.school_next_image, R.id.school_next_native)
