package tech.tarhun.glass.engine

import android.widget.RemoteViews

class GlassRemoteViews(style: GlassStyle, val mode: GlassMode) {
    val day = GlassSurface.palette(style, nightMode = false)
    val night = GlassSurface.palette(style, nightMode = true)

    fun applyBackground(views: RemoteViews, surfaceId: Int) {
        views.setColorInt(surfaceId, "setBackgroundColor", day.fill, night.fill)
    }

    fun applyText(views: RemoteViews, viewId: Int, dayColor: Int, nightColor: Int) {
        views.setColorInt(viewId, "setTextColor", dayColor, nightColor)
    }
}
