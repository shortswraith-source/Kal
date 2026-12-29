package com.example.core

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ironVeilStore: DataStore<Preferences> by preferencesDataStore(name = "iron_veil_prefs")

class PreferencesStore(private val context: Context) {
    private object Keys {
        val QUALITY = stringPreferencesKey("quality")
        val SHADOWS = booleanPreferencesKey("shadows")
        val REFLECTIONS = booleanPreferencesKey("reflections")
        val BLOOM = booleanPreferencesKey("bloom")
        val VOLUMETRICS = booleanPreferencesKey("volumetrics")
        val MOTION_BLUR = booleanPreferencesKey("motion_blur")
        val LOCK_60 = booleanPreferencesKey("lock_60")
        val SENSITIVITY = floatPreferencesKey("sensitivity")
        val AUDIO_VOL = floatPreferencesKey("audio_vol")
        val BASE_FOV = floatPreferencesKey("base_fov")
        val AUTO_FIRE = booleanPreferencesKey("auto_fire")
        val OPERATOR = stringPreferencesKey("operator")
        val PRIMARY_WEAPON = stringPreferencesKey("primary_weapon")
        val ATTACHMENT = stringPreferencesKey("attachment")
        val BEST_KILLS = intPreferencesKey("best_kills")
        val BEST_WAVE = intPreferencesKey("best_wave")
    }

    val settingsFlow: Flow<GameSettings> = context.ironVeilStore.data.map { p ->
        val quality = p[Keys.QUALITY]?.let { name ->
            GraphicsQuality.entries.firstOrNull { it.name == name }
        } ?: GraphicsQuality.HIGH
        GameSettings(
            quality = quality,
            shadowsEnabled = p[Keys.SHADOWS] ?: quality.shadowsEnabled,
            reflectionsEnabled = p[Keys.REFLECTIONS] ?: quality.reflectionsEnabled,
            bloomEnabled = p[Keys.BLOOM] ?: quality.bloomEnabled,
            volumetricsEnabled = p[Keys.VOLUMETRICS] ?: quality.volumetricsEnabled,
            motionBlurEnabled = p[Keys.MOTION_BLUR] ?: true,
            lock60Fps = p[Keys.LOCK_60] ?: true,
            sensitivity = p[Keys.SENSITIVITY] ?: 1.0f,
            audioVolume = p[Keys.AUDIO_VOL] ?: 0.85f,
            baseFov = p[Keys.BASE_FOV] ?: 72f,
            autoFireOnTarget = p[Keys.AUTO_FIRE] ?: false
        )
    }

    val loadoutFlow: Flow<PlayerLoadout> = context.ironVeilStore.data.map { p ->
        val op = p[Keys.OPERATOR]?.let { n -> OperatorId.entries.firstOrNull { it.name == n } } ?: OperatorId.MAYA
        val wp = p[Keys.PRIMARY_WEAPON]?.let { n -> WeaponId.entries.firstOrNull { it.name == n } } ?: WeaponId.M4A1
        val att = p[Keys.ATTACHMENT]?.let { n -> OpticAttachment.entries.firstOrNull { it.name == n } } ?: OpticAttachment.HOLO
        PlayerLoadout(operator = op, primaryWeapon = wp, attachment = att)
    }

    val bestKillsFlow: Flow<Int> = context.ironVeilStore.data.map { it[Keys.BEST_KILLS] ?: 0 }
    val bestWaveFlow: Flow<Int> = context.ironVeilStore.data.map { it[Keys.BEST_WAVE] ?: 1 }

    suspend fun saveSettings(s: GameSettings) {
        context.ironVeilStore.edit { p ->
            p[Keys.QUALITY] = s.quality.name
            p[Keys.SHADOWS] = s.shadowsEnabled
            p[Keys.REFLECTIONS] = s.reflectionsEnabled
            p[Keys.BLOOM] = s.bloomEnabled
            p[Keys.VOLUMETRICS] = s.volumetricsEnabled
            p[Keys.MOTION_BLUR] = s.motionBlurEnabled
            p[Keys.LOCK_60] = s.lock60Fps
            p[Keys.SENSITIVITY] = s.sensitivity
            p[Keys.AUDIO_VOL] = s.audioVolume
            p[Keys.BASE_FOV] = s.baseFov
            p[Keys.AUTO_FIRE] = s.autoFireOnTarget
        }
    }

    suspend fun saveLoadout(l: PlayerLoadout) {
        context.ironVeilStore.edit { p ->
            p[Keys.OPERATOR] = l.operator.name
            p[Keys.PRIMARY_WEAPON] = l.primaryWeapon.name
            p[Keys.ATTACHMENT] = l.attachment.name
        }
    }

    suspend fun recordMatchStats(kills: Int, wave: Int) {
        context.ironVeilStore.edit { p ->
            if (kills > (p[Keys.BEST_KILLS] ?: 0)) p[Keys.BEST_KILLS] = kills
            if (wave > (p[Keys.BEST_WAVE] ?: 1)) p[Keys.BEST_WAVE] = wave
        }
    }
}
