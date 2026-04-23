package com.kozudigital.tilia.ai

import android.content.Context
import androidx.datastore.preferences.core.edit
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Reads/writes [AiConfig]. The non-secret parts are backed by DataStore
 * (reactive Flow), and the API key is read lazily from [SecureKeyStore]
 * whenever the config is observed.
 */
@Singleton
class AiConfigRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val secureKeyStore = SecureKeyStore(context)

    val configFlow: Flow<AiConfig> = context.aiConfigDataStore.data.map { prefs ->
        AiConfig(
            backend = prefs[AiConfigKeys.BACKEND]
                ?.let { runCatching { AiBackend.valueOf(it) }.getOrNull() }
                ?: AiConfig.DEFAULT_BACKEND,
            baseUrl = prefs[AiConfigKeys.BASE_URL] ?: AiConfig.DEFAULT_BASE_URL,
            model = prefs[AiConfigKeys.MODEL] ?: AiConfig.DEFAULT_MODEL,
            referer = prefs[AiConfigKeys.REFERER] ?: AiConfig.DEFAULT_REFERER,
            appTitle = prefs[AiConfigKeys.APP_TITLE] ?: AiConfig.DEFAULT_APP_TITLE,
            temperature = prefs[AiConfigKeys.TEMPERATURE]?.toDoubleOrNull() ?: 0.4,
            maxTokens = prefs[AiConfigKeys.MAX_TOKENS]?.toIntOrNull() ?: 1024,
            apiKey = secureKeyStore.getApiKey(),
        )
    }

    suspend fun current(): AiConfig = configFlow.first()

    suspend fun update(transform: (AiConfig) -> AiConfig) {
        val existing = current()
        val next = transform(existing)
        context.aiConfigDataStore.edit { prefs ->
            prefs[AiConfigKeys.BACKEND] = next.backend.name
            prefs[AiConfigKeys.BASE_URL] = next.baseUrl
            prefs[AiConfigKeys.MODEL] = next.model
            prefs[AiConfigKeys.REFERER] = next.referer
            prefs[AiConfigKeys.APP_TITLE] = next.appTitle
            prefs[AiConfigKeys.TEMPERATURE] = next.temperature.toString()
            prefs[AiConfigKeys.MAX_TOKENS] = next.maxTokens.toString()
        }
        if (next.apiKey != existing.apiKey) {
            secureKeyStore.setApiKey(next.apiKey)
        }
    }

    /** Convenience for the Settings backend picker. */
    suspend fun setBackend(backend: AiBackend) {
        update { it.copy(backend = backend) }
    }

    suspend fun setApiKey(key: String) {
        secureKeyStore.setApiKey(key)
    }

    suspend fun clearApiKey() {
        secureKeyStore.clear()
    }

    /**
     * Persistent flag flipped when the user finishes onboarding. Used by the
     * app root to pick the start destination without forcing returning users
     * back through the onboarding flow on every launch.
     */
    val onboardedFlow: Flow<Boolean> = context.aiConfigDataStore.data.map { prefs ->
        prefs[AiConfigKeys.ONBOARDED] ?: false
    }

    suspend fun isOnboarded(): Boolean = onboardedFlow.first()

    suspend fun setOnboarded(value: Boolean) {
        context.aiConfigDataStore.edit { prefs ->
            prefs[AiConfigKeys.ONBOARDED] = value
        }
    }
}
