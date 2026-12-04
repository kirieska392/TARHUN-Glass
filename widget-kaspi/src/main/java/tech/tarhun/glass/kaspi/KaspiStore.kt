package tech.tarhun.glass.kaspi

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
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

    suspend fun snapshot() = store.data.first().let(::readBalance)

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

    private fun readBalance(settings: Preferences) =
        KaspiBalance(settings[Amount], settings[Updated], settings[Hidden] ?: false)

    private companion object {
        val Amount = longPreferencesKey("balance_minor_units")
        val Updated = longPreferencesKey("updated_at")
        val Hidden = booleanPreferencesKey("hidden")
    }
}

internal fun KaspiOptions.encode() = "$expanded|$showUpdated|${scale.coerceIn(80, 130)}"

internal fun decodeKaspiOptions(value: String?): KaspiOptions {
    val fields = value?.split('|').orEmpty()
    return KaspiOptions(
        expanded = fields.getOrNull(0)?.toBooleanStrictOrNull() ?: true,
        showUpdated = fields.getOrNull(1)?.toBooleanStrictOrNull() ?: true,
        scale = fields.getOrNull(2)?.toIntOrNull()?.coerceIn(80, 130) ?: 100,
    )
}
