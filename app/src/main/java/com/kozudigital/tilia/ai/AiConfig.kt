package com.kozudigital.tilia.ai

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Persistent configuration for the AI insights layer.
 *
 * Non-sensitive values (base URL, model id) live in DataStore Preferences.
 * The API key is stored separately in [EncryptedSharedPreferences] so it is
 * encrypted at rest under the Android Keystore-backed master key.
 */
/**
 * Which LLM backend [InsightEngineFacade] should route [generate][com.kozudigital.tilia.ai.InsightEngineFacade.generate]
 * to. Persisted in DataStore so returning users keep their preference.
 *
 * - [CLOUD]: OpenRouter / OpenAI-compatible HTTP call. Requires an API key.
 * - [ON_DEVICE]: Google ML Kit GenAI Prompt API (Gemini Nano via AICore).
 *   Free at the point of use, private-by-design, works offline once the
 *   model is downloaded. Pixel 8/9/10 family only today.
 */
enum class AiBackend { CLOUD, ON_DEVICE }

data class AiConfig(
    val backend: AiBackend = DEFAULT_BACKEND,
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val apiKey: String = "",
    /** Referer sent to OpenRouter — helps your usage show up in their dashboard. */
    val referer: String = DEFAULT_REFERER,
    val appTitle: String = DEFAULT_APP_TITLE,
    val temperature: Double = 0.4,
    val maxTokens: Int = 1024,
) {
    /**
     * Whether the selected backend has everything it needs to run. The cloud
     * backend needs an API key; on-device is self-contained once the Nano
     * weights are present (availability is polled separately via
     * [OnDeviceInsightEngine.availability]).
     */
    fun hasCredentials(): Boolean = when (backend) {
        AiBackend.CLOUD -> apiKey.isNotBlank()
        AiBackend.ON_DEVICE -> true
    }

    companion object {
        // Default to Cloud. On-device Gemini Nano works end-to-end once
        // AICore has provisioned the Prompt API feature (can take hours after
        // first boot on Pixel 10 + Android 16), so shipping ON_DEVICE as the
        // default made fresh installs appear broken. Users can flip to
        // On-Device in Settings when their device is ready.
        val DEFAULT_BACKEND: AiBackend = AiBackend.CLOUD
        const val DEFAULT_BASE_URL = "https://openrouter.ai/api/"
        const val DEFAULT_MODEL = "anthropic/claude-sonnet-4-6"
        const val DEFAULT_REFERER = "https://paion.health"
        const val DEFAULT_APP_TITLE = "Paion Health"
    }
}

internal val Context.aiConfigDataStore: androidx.datastore.core.DataStore<Preferences>
        by preferencesDataStore(name = "ai_config_prefs")

internal object AiConfigKeys {
    val BACKEND = stringPreferencesKey("backend") // "CLOUD" | "ON_DEVICE"
    val BASE_URL = stringPreferencesKey("base_url")
    val MODEL = stringPreferencesKey("model")
    val REFERER = stringPreferencesKey("referer")
    val APP_TITLE = stringPreferencesKey("app_title")
    val TEMPERATURE = stringPreferencesKey("temperature")
    val MAX_TOKENS = stringPreferencesKey("max_tokens")
    val ONBOARDED = booleanPreferencesKey("onboarded")

    const val SECURE_PREFS_FILE = "ai_secure_prefs"
    const val API_KEY = "api_key"
}

/** Wraps an [EncryptedSharedPreferences] instance for the API key. */
internal class SecureKeyStore(context: Context) {
    private val prefs: SharedPreferences

    init {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        prefs = EncryptedSharedPreferences.create(
            context,
            AiConfigKeys.SECURE_PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    fun getApiKey(): String = prefs.getString(AiConfigKeys.API_KEY, "").orEmpty()

    fun setApiKey(value: String) {
        prefs.edit().putString(AiConfigKeys.API_KEY, value).apply()
    }

    fun clear() {
        prefs.edit().remove(AiConfigKeys.API_KEY).apply()
    }
}
