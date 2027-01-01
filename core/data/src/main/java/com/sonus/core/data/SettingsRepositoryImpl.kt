package com.sonus.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.sonus.core.model.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore("sonus_settings")

/**
 * [SettingsRepository] over Preferences DataStore (ARCHITECTURE.md §7).
 * Keys are namespaced strings so new settings never collide with old ones;
 * removing a setting = stop reading it (DataStore tolerates orphan keys).
 */
class SettingsRepositoryImpl(context: Context) : SettingsRepository {

    private val store = context.applicationContext.settingsDataStore

    override val selectedVoiceId: Flow<String?> =
        store.data.map { it[KEY_VOICE_ID] }

    override val speechRate: Flow<Float> =
        store.data.map { it[KEY_RATE] ?: 1.0f }

    override suspend fun setSelectedVoiceId(id: String) {
        store.edit { it[KEY_VOICE_ID] = id }
    }

    override suspend fun setSpeechRate(rate: Float) {
        store.edit { it[KEY_RATE] = rate.coerceIn(0.5f, 2.0f) }
    }

    private companion object {
        val KEY_VOICE_ID = stringPreferencesKey("selected_voice_id")
        val KEY_RATE = floatPreferencesKey("speech_rate")
    }
}
