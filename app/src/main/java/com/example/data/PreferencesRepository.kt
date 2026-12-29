package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "glass_whiteboard_prefs")

data class UserPreferences(
    val isDarkMode: Boolean = false, // Light mode is default on first launch
    val paletteIndex: Int = 0,
    val musicVolume: Float = 0.65f,
    val isMusicMuted: Boolean = false,
    val isMusicCached: Boolean = false,
    val hasSeenWelcome: Boolean = false
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val DARK_MODE = booleanPreferencesKey("dark_mode")
        val PALETTE_INDEX = intPreferencesKey("palette_index")
        val MUSIC_VOLUME = floatPreferencesKey("music_volume")
        val MUSIC_MUTED = booleanPreferencesKey("music_muted")
        val MUSIC_CACHED = booleanPreferencesKey("music_cached")
        val HAS_SEEN_WELCOME = booleanPreferencesKey("has_seen_welcome")
    }

    val preferencesFlow: Flow<UserPreferences> = context.dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            val rawVol = prefs[Keys.MUSIC_VOLUME] ?: 0.65f
            UserPreferences(
                isDarkMode = prefs[Keys.DARK_MODE] ?: false,
                paletteIndex = (prefs[Keys.PALETTE_INDEX] ?: 0).coerceIn(0, 4),
                musicVolume = (if (rawVol.isFinite()) rawVol else 0.65f).coerceIn(0f, 1f),
                isMusicMuted = prefs[Keys.MUSIC_MUTED] ?: false,
                isMusicCached = prefs[Keys.MUSIC_CACHED] ?: false,
                hasSeenWelcome = prefs[Keys.HAS_SEEN_WELCOME] ?: false
            )
        }

    suspend fun setDarkMode(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DARK_MODE] = enabled }
    }

    suspend fun setPaletteIndex(index: Int) {
        context.dataStore.edit { it[Keys.PALETTE_INDEX] = index.coerceIn(0, 4) }
    }

    suspend fun setMusicVolume(volume: Float) {
        val safeVol = (if (volume.isFinite()) volume else 0.65f).coerceIn(0f, 1f)
        context.dataStore.edit { it[Keys.MUSIC_VOLUME] = safeVol }
    }

    suspend fun setMusicMuted(muted: Boolean) {
        context.dataStore.edit { it[Keys.MUSIC_MUTED] = muted }
    }

    suspend fun setMusicCached(cached: Boolean) {
        context.dataStore.edit { it[Keys.MUSIC_CACHED] = cached }
    }

    suspend fun markWelcomeSeen() {
        context.dataStore.edit { it[Keys.HAS_SEEN_WELCOME] = true }
    }
}
