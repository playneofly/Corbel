package com.example.data.security

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.security.KeystoreCrypto
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.corbelDataStore: DataStore<Preferences> by preferencesDataStore(name = "corbel_prefs")

/**
 * Stores ONLY AES-256-GCM ciphertext for secrets (API keys & GitHub token) in DataStore,
 * alongside non-sensitive UI preferences (theme & language).
 * Plaintext secrets are never persisted or logged.
 */
class SecretStore(
    private val context: Context,
    private val crypto: KeystoreCrypto = KeystoreCrypto()
) {
    private val githubTokenKey = stringPreferencesKey("enc_github_pat")
    private val themeModeKey = stringPreferencesKey("pref_theme_mode")
    private val languageKey = stringPreferencesKey("pref_language")
    private val defaultProviderIdKey = stringPreferencesKey("pref_default_provider_id")

    private fun providerApiKeyPref(providerId: String) =
        stringPreferencesKey("enc_provider_key_$providerId")

    suspend fun saveProviderApiKey(providerId: String, plainApiKey: String) {
        val trimmed = plainApiKey.trim()
        val key = providerApiKeyPref(providerId)
        context.corbelDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(key)
            } else {
                prefs[key] = crypto.encrypt(trimmed)
            }
        }
    }

    suspend fun getProviderApiKey(providerId: String): String? {
        val encrypted = context.corbelDataStore.data.first()[providerApiKeyPref(providerId)]
            ?: return null
        return try {
            crypto.decrypt(encrypted)
        } catch (_: Exception) {
            null
        }
    }

    fun observeProviderHasKey(providerId: String): Flow<Boolean> =
        context.corbelDataStore.data.map { prefs ->
            !prefs[providerApiKeyPref(providerId)].isNullOrBlank()
        }

    fun observeAllKeyedProviderIds(): Flow<Set<String>> =
        context.corbelDataStore.data.map { prefs ->
            prefs.asMap().keys
                .map { it.name }
                .filter { it.startsWith("enc_provider_key_") }
                .map { it.removePrefix("enc_provider_key_") }
                .toSet()
        }

    suspend fun clearProviderApiKey(providerId: String) {
        context.corbelDataStore.edit { prefs ->
            prefs.remove(providerApiKeyPref(providerId))
        }
    }

    suspend fun saveGitHubToken(plainToken: String) {
        val trimmed = plainToken.trim()
        context.corbelDataStore.edit { prefs ->
            if (trimmed.isEmpty()) {
                prefs.remove(githubTokenKey)
            } else {
                prefs[githubTokenKey] = crypto.encrypt(trimmed)
            }
        }
    }

    suspend fun getGitHubToken(): String? {
        val encrypted = context.corbelDataStore.data.first()[githubTokenKey] ?: return null
        return try {
            crypto.decrypt(encrypted)
        } catch (_: Exception) {
            null
        }
    }

    fun observeHasGitHubToken(): Flow<Boolean> =
        context.corbelDataStore.data.map { prefs ->
            !prefs[githubTokenKey].isNullOrBlank()
        }

    suspend fun clearGitHubToken() {
        context.corbelDataStore.edit { prefs ->
            prefs.remove(githubTokenKey)
        }
    }

    val themeMode: Flow<AppThemeMode> = context.corbelDataStore.data.map { prefs ->
        val raw = prefs[themeModeKey]
        AppThemeMode.entries.firstOrNull { it.name == raw } ?: AppThemeMode.DARK
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.corbelDataStore.edit { prefs -> prefs[themeModeKey] = mode.name }
    }

    val language: Flow<AppLanguage> = context.corbelDataStore.data.map { prefs ->
        val raw = prefs[languageKey]
        AppLanguage.entries.firstOrNull { it.code == raw } ?: AppLanguage.ENGLISH
    }

    suspend fun setLanguage(language: AppLanguage) {
        context.corbelDataStore.edit { prefs -> prefs[languageKey] = language.code }
    }

    val defaultProviderId: Flow<String?> = context.corbelDataStore.data.map { prefs ->
        prefs[defaultProviderIdKey]
    }

    suspend fun setDefaultProviderId(id: String) {
        context.corbelDataStore.edit { prefs -> prefs[defaultProviderIdKey] = id }
    }
}
