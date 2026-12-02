package tech.tarhun.glass.kaspi

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

data class KaspiBalance(val amount: Long? = null, val updatedAt: Long? = null, val hidden: Boolean = false)

data class KaspiOptions(
    val expanded: Boolean = true,
    val showUpdated: Boolean = true,
    val scale: Int = 100,
)

private val Context.kaspiStore by preferencesDataStore("kaspi_glass")

internal class KaspiStore(context: Context) {
    private val store = context.applicationContext.kaspiStore
    val balance = store.data.map(::readBalance)

    suspend fun snapshot(ids: Iterable<Int>): Pair<KaspiBalance, Map<Int, KaspiOptions>> {
        val settings = store.data.first()
        return readBalance(settings) to ids.associateWith { readOptions(settings[key(it)]) }
    }

    suspend fun saveAmount(amount: Long) {
        require(amount in -999_999_999_999L..999_999_999_999L)
        store.edit {
            it[Amount] = amount
            it[Updated] = System.currentTimeMillis()
        }
    }

    suspend fun toggle() {
        store.edit { it[Hidden] = !(it[Hidden] ?: false) }
    }

    suspend fun saveOptions(id: Int, options: KaspiOptions) {
        store.edit {
            it[key(id)] = "${options.expanded}|${options.showUpdated}|${options.scale.coerceIn(80, 130)}"
        }
    }

    suspend fun remove(ids: IntArray) {
        store.edit { values -> ids.forEach { values.remove(key(it)) } }
    }

    suspend fun restore(oldIds: IntArray, newIds: IntArray) {
        store.edit { settings ->
            val copies = oldIds.zip(newIds).map { (old, new) -> new to settings[key(old)] }
            oldIds.forEach { settings.remove(key(it)) }
            copies.forEach { (new, value) -> if (value != null) settings[key(new)] = value }
        }
    }

    private fun readBalance(settings: Preferences) =
        KaspiBalance(settings[Amount], settings[Updated], settings[Hidden] ?: false)

    private fun readOptions(value: String?): KaspiOptions {
        val parts = value?.split('|').orEmpty()
        return KaspiOptions(
            expanded = parts.getOrNull(0)?.toBooleanStrictOrNull() ?: true,
            showUpdated = parts.getOrNull(1)?.toBooleanStrictOrNull() ?: true,
            scale = parts.getOrNull(2)?.toIntOrNull()?.coerceIn(80, 130) ?: 100,
        )
    }

    private companion object {
        val Amount = longPreferencesKey("balance_minor_units")
        val Updated = longPreferencesKey("updated_at")
        val Hidden = booleanPreferencesKey("hidden")
        fun key(id: Int) = stringPreferencesKey("kaspi_widget_${id}_options")
    }
}
