package tech.tarhun.glass.engine

import android.content.Context
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.glassDataStore by preferencesDataStore(
    name = "glass_preferences",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() },
)

class GlassPreferences(context: Context) {
    private val store = context.applicationContext.glassDataStore

    private val displayPreferences = store.data.catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
    }

    val defaults: Flow<GlassStyle> = displayPreferences.map(::readDefaults)
    val appTheme: Flow<GlassTheme> = displayPreferences.map { decodeTheme(it[AppTheme]) }

    suspend fun setDefaults(style: GlassStyle) {
        store.edit { it[Defaults] = GlassStyleCodec.encode(style) }
    }

    suspend fun setAppTheme(theme: GlassTheme) {
        store.edit { it[AppTheme] = theme.name }
    }

    suspend fun styles(ids: Iterable<Int>): Map<Int, GlassStyle> {
        val preferences = store.data.first()
        return ids.associateWith { readWidget(preferences, it) }
    }

    suspend fun saveWidget(id: Int, style: GlassStyle, options: Pair<String, String>? = null) {
        store.edit {
            it[widgetKey(id)] = GlassStyleCodec.encode(style)
            options?.let { (module, value) -> it[optionsKey(module, id)] = value }
        }
    }

    suspend fun widgetOptions(module: String, ids: Iterable<Int>): Map<Int, String?> {
        val values = store.data.first()
        return ids.associateWith { values[optionsKey(module, it)] }
    }

    suspend fun initializeWidget(id: Int): GlassStyle {
        val key = widgetKey(id)
        val current = store.data.first()
        current[key]?.let { return GlassStyleCodec.decode(it) }
        val values = store.edit { preferences ->
            if (preferences[key] == null) {
                preferences[key] = GlassStyleCodec.encode(readDefaults(preferences))
            }
        }
        return readWidget(values, id)
    }

    suspend fun removeWidgets(ids: IntArray, module: String? = null) {
        store.edit { preferences ->
            ids.forEach { id ->
                preferences.remove(widgetKey(id))
                module?.let { preferences.remove(optionsKey(it, id)) }
            }
        }
    }

    suspend fun restoreWidgets(oldIds: IntArray, newIds: IntArray, module: String? = null) {
        store.edit { preferences ->
            val keys = oldIds.zip(newIds).flatMap { (old, new) ->
                listOfNotNull(widgetKey(old) to widgetKey(new),
                    module?.let { optionsKey(it, old) to optionsKey(it, new) })
            }
            val saved = keys.map { (old, new) -> new to preferences[old] }
            val destinations = keys.mapTo(mutableSetOf()) { it.second }
            keys.forEach { (old, _) -> if (old !in destinations) preferences.remove(old) }
            saved.forEach { (new, value) -> if (value != null) preferences[new] = value }
        }
    }

    private fun readDefaults(preferences: Preferences) = GlassStyleCodec.decode(preferences[Defaults])

    private fun readWidget(preferences: Preferences, id: Int) =
        preferences[widgetKey(id)]?.let(GlassStyleCodec::decode) ?: readDefaults(preferences)

    private fun widgetKey(id: Int) = stringPreferencesKey("widget_${id}_style")

    private fun optionsKey(module: String, id: Int) = stringPreferencesKey("widget_${id}_${module}_options")

    private companion object {
        val Defaults = stringPreferencesKey("glass_defaults")
        val AppTheme = stringPreferencesKey("app_theme")
    }
}

object GlassStyleCodec {
    fun encode(style: GlassStyle): String = with(style.normalized()) {
        listOf(theme.name, tint.name, opacity, requestLauncherBlur, TypographyCodec.encode(typography)).joinToString("|")
    }

    fun decode(value: String?): GlassStyle {
        val parts = value?.split('|').orEmpty()
        val defaults = GlassStyle()
        return GlassStyle(
            theme = decodeTheme(parts.getOrNull(0)),
            tint = GlassTint.entries.find { it.name == parts.getOrNull(1) } ?: defaults.tint,
            opacity = parts.getOrNull(2)?.toIntOrNull() ?: defaults.opacity,
            requestLauncherBlur = parts.getOrNull(3)?.toBooleanStrictOrNull()
                ?: defaults.requestLauncherBlur,
            typography = TypographyCodec.decode(parts.getOrNull(4)),
        ).normalized()
    }
}

private fun decodeTheme(value: String?): GlassTheme =
    GlassTheme.entries.find { it.name == value } ?: GlassTheme.SYSTEM
