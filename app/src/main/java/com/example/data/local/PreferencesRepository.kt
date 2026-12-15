package com.example.data.local

import android.annotation.SuppressLint
import android.content.Context
import android.provider.Settings
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.ui.theme.OledThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID
import kotlin.random.Random

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "manhunt_prefs")

object CallsignGenerator {
    private val prefixes = listOf(
        "Faucon", "Lynx", "Ombre", "Spectre", "Viper", "Renard",
        "Loup", "Aigle", "Corbeau", "Panthere", "Tigre", "Fantome",
        "Eclair", "Orion", "Vortex", "Zephyr", "Nova", "Cobra",
        "Puma", "Chacal", "Mirage", "Silex", "Comete", "Atlas"
    )

    fun generate(random: Random = Random.Default): String {
        val prefix = prefixes[random.nextInt(prefixes.size)]
        val suffix = random.nextInt(10, 999)
        return "$prefix-$suffix"
    }

    fun stableUuidForDevice(androidId: String?): String {
        val clean = androidId?.trim().orEmpty()
        if (clean.isBlank() || clean.equals("9774d56d682e549c", ignoreCase = true)) {
            return UUID.randomUUID().toString()
        }
        return UUID.nameUUIDFromBytes("manhunt-gps-player:$clean".toByteArray(Charsets.UTF_8)).toString()
    }
}

data class PlayerPreferences(
    val playerId: String = "",
    val callsign: String = "Agent",
    val isCallsignCustomized: Boolean = false,
    val avatarData: String? = null,
    val hapticsEnabled: Boolean = true,
    val osmTilesEnabled: Boolean = true,
    val oledThemeMode: OledThemeMode = OledThemeMode.AUTO
)

class PreferencesRepository(private val context: Context) {

    private object Keys {
        val PLAYER_ID = stringPreferencesKey("player_id")
        val CALLSIGN = stringPreferencesKey("callsign")
        val CALLSIGN_CUSTOMIZED = booleanPreferencesKey("callsign_customized")
        val AVATAR_DATA = stringPreferencesKey("avatar_data")
        val HAPTICS = booleanPreferencesKey("haptics_enabled")
        val OSM_TILES = booleanPreferencesKey("osm_tiles_enabled")
        val OLED_THEME_MODE = stringPreferencesKey("oled_theme_mode")
    }

    val preferences: Flow<PlayerPreferences> = context.dataStore.data.map { prefs ->
        val rawAvatar = prefs[Keys.AVATAR_DATA]
        PlayerPreferences(
            playerId = prefs[Keys.PLAYER_ID] ?: "",
            callsign = prefs[Keys.CALLSIGN] ?: "Agent",
            isCallsignCustomized = prefs[Keys.CALLSIGN_CUSTOMIZED] ?: false,
            avatarData = rawAvatar?.takeIf { it.isNotBlank() },
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            osmTilesEnabled = prefs[Keys.OSM_TILES] ?: true,
            oledThemeMode = OledThemeMode.fromStorage(prefs[Keys.OLED_THEME_MODE])
        )
    }

    @SuppressLint("HardwareIds")
    suspend fun getOrCreatePlayerId(): String {
        val existing = context.dataStore.data.first()[Keys.PLAYER_ID]
        if (!existing.isNullOrBlank()) return existing
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()
        val generated = CallsignGenerator.stableUuidForDevice(androidId)
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.PLAYER_ID]
            if (current.isNullOrBlank()) {
                prefs[Keys.PLAYER_ID] = generated
            }
        }
        return context.dataStore.data.first()[Keys.PLAYER_ID] ?: generated
    }

    suspend fun getOrCreateCallsign(): String {
        val snapshot = context.dataStore.data.first()
        val existing = snapshot[Keys.CALLSIGN]?.trim().orEmpty()
        val customized = snapshot[Keys.CALLSIGN_CUSTOMIZED] ?: false
        if (existing.isNotBlank() && (customized || !existing.equals("Ombre-01", ignoreCase = true))) {
            return existing
        }
        val generated = CallsignGenerator.generate()
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.CALLSIGN]?.trim().orEmpty()
            val isCustom = prefs[Keys.CALLSIGN_CUSTOMIZED] ?: false
            if (current.isBlank() || (!isCustom && current.equals("Ombre-01", ignoreCase = true))) {
                prefs[Keys.CALLSIGN] = generated
                prefs[Keys.CALLSIGN_CUSTOMIZED] = false
            }
        }
        return context.dataStore.data.first()[Keys.CALLSIGN] ?: generated
    }

    suspend fun isCallsignCustomized(): Boolean {
        return context.dataStore.data.first()[Keys.CALLSIGN_CUSTOMIZED] ?: false
    }

    suspend fun setAuthenticatedPlayerId(userId: String) {
        val cleaned = userId.trim()
        if (cleaned.isBlank()) return
        context.dataStore.edit { prefs ->
            prefs[Keys.PLAYER_ID] = cleaned
        }
    }

    suspend fun clearAuthenticatedPlayerId() {
        context.dataStore.edit { prefs ->
            prefs.remove(Keys.PLAYER_ID)
        }
    }

    suspend fun setCallsign(callsign: String, customized: Boolean = true) {
        val cleaned = callsign.trim().take(20).ifBlank { CallsignGenerator.generate() }
        context.dataStore.edit { prefs ->
            prefs[Keys.CALLSIGN] = cleaned
            prefs[Keys.CALLSIGN_CUSTOMIZED] = customized
        }
    }

    suspend fun setAvatarData(avatarData: String?) {
        context.dataStore.edit { prefs ->
            if (avatarData.isNullOrBlank()) {
                prefs.remove(Keys.AVATAR_DATA)
            } else {
                prefs[Keys.AVATAR_DATA] = avatarData
            }
        }
    }

    suspend fun setHapticsEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun setOsmTilesEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.OSM_TILES] = enabled }
    }

    suspend fun setOledThemeMode(mode: OledThemeMode) {
        context.dataStore.edit { it[Keys.OLED_THEME_MODE] = mode.storageValue }
    }
}
