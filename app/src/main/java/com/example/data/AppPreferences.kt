package com.example.data

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "beamdrop_prefs")

enum class ThemeMode(val label: String) {
    DARK("Dark"),
    LIGHT("Light"),
    SYSTEM("System");

    companion object {
        fun fromName(name: String?): ThemeMode = entries.find { it.name == name } ?: DARK
    }
}

data class UserSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val deviceName: String = defaultDeviceName(),
    val chunkSizeKb: Int = 512,
    val autoAcceptQrPeers: Boolean = true,
    val autoResumeInterrupted: Boolean = true,
    val alwaysVerifySas: Boolean = false,
    val adImpressionsCount: Int = 0,
    val hasCompletedOnboarding: Boolean = false
)

fun defaultDeviceName(): String {
    val model = Build.MODEL?.trim().orEmpty()
    val manufacturer = Build.MANUFACTURER?.replaceFirstChar { it.uppercase() }.orEmpty()
    return when {
        model.isNotBlank() && model.startsWith(manufacturer, ignoreCase = true) -> model.take(24)
        model.isNotBlank() -> "$manufacturer $model".trim().take(24)
        else -> "BeamDrop Device"
    }
}

class AppPreferences(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val CHUNK_SIZE_KB = intPreferencesKey("chunk_size_kb")
        val AUTO_ACCEPT_QR = booleanPreferencesKey("auto_accept_qr")
        val AUTO_RESUME = booleanPreferencesKey("auto_resume")
        val ALWAYS_VERIFY_SAS = booleanPreferencesKey("always_verify_sas")
        val AD_IMPRESSIONS = intPreferencesKey("ad_impressions")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    }

    val settings: Flow<UserSettings> = context.dataStore.data.map { prefs ->
        UserSettings(
            themeMode = ThemeMode.fromName(prefs[Keys.THEME_MODE]),
            deviceName = prefs[Keys.DEVICE_NAME]?.takeIf { it.isNotBlank() } ?: defaultDeviceName(),
            chunkSizeKb = prefs[Keys.CHUNK_SIZE_KB] ?: 512,
            autoAcceptQrPeers = prefs[Keys.AUTO_ACCEPT_QR] ?: true,
            autoResumeInterrupted = prefs[Keys.AUTO_RESUME] ?: true,
            alwaysVerifySas = prefs[Keys.ALWAYS_VERIFY_SAS] ?: false,
            adImpressionsCount = prefs[Keys.AD_IMPRESSIONS] ?: 0,
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_DONE] ?: false
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDeviceName(name: String) {
        val sanitized = name.trim().take(28).ifBlank { defaultDeviceName() }
        context.dataStore.edit { it[Keys.DEVICE_NAME] = sanitized }
    }

    suspend fun setChunkSizeKb(kb: Int) {
        context.dataStore.edit { it[Keys.CHUNK_SIZE_KB] = kb.coerceIn(64, 2048) }
    }

    suspend fun setAutoAcceptQr(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_ACCEPT_QR] = enabled }
    }

    suspend fun setAutoResume(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_RESUME] = enabled }
    }

    suspend fun setAlwaysVerifySas(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ALWAYS_VERIFY_SAS] = enabled }
    }

    suspend fun incrementAdImpressions() {
        context.dataStore.edit { prefs ->
            prefs[Keys.AD_IMPRESSIONS] = (prefs[Keys.AD_IMPRESSIONS] ?: 0) + 1
        }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_DONE] = completed }
    }
}
