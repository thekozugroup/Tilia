package com.kozudigital.tilia.ai

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kozudigital.tilia.domain.contract.OpenRouterCatalog as OpenRouterCatalogContract
import com.kozudigital.tilia.domain.contract.OpenRouterModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * DataStore used to cache the OpenRouter model catalog between launches.
 * 24h TTL — well below the rate the catalog evolves in practice.
 */
private val Context.openRouterCatalogStore: DataStore<Preferences>
        by preferencesDataStore(name = "openrouter_catalog")

private object CatalogKeys {
    val PAYLOAD = stringPreferencesKey("payload")
    val FETCHED_AT = longPreferencesKey("fetched_at")
}

/**
 * Network DTOs for https://openrouter.ai/api/v1/models. Extra fields are
 * ignored so forward-compatible changes don't break parsing.
 */
@Serializable
data class OpenRouterModelsResponse(
    val data: List<OpenRouterModelDto> = emptyList(),
)

@Serializable
data class OpenRouterModelDto(
    val id: String,
    val name: String? = null,
    @SerialName("context_length") val contextLength: Int? = null,
    val pricing: OpenRouterPricingDto? = null,
)

@Serializable
data class OpenRouterPricingDto(
    val prompt: String? = null,
    val completion: String? = null,
)

@Singleton
class OpenRouterCatalogImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val api: OpenAiApi,
    private val json: Json,
) : OpenRouterCatalogContract {

    override suspend fun listModels(): Result<List<OpenRouterModel>> = runCatching {
        val prefs = context.openRouterCatalogStore.data.first()
        val cached = prefs[CatalogKeys.PAYLOAD]
        val fetchedAt = prefs[CatalogKeys.FETCHED_AT] ?: 0L
        val ageMs = System.currentTimeMillis() - fetchedAt
        if (!cached.isNullOrBlank() && ageMs < CACHE_TTL_MS) {
            return@runCatching parse(cached)
        }

        val resp = api.listModels()
        if (!resp.isSuccessful) {
            // On failure, serve stale cache if we have one.
            if (!cached.isNullOrBlank()) return@runCatching parse(cached)
            throw IllegalStateException("OpenRouter /models HTTP ${resp.code()}")
        }
        val body = resp.body() ?: throw IllegalStateException("Empty /models body")
        val raw = json.encodeToString(OpenRouterModelsResponse.serializer(), body)
        context.openRouterCatalogStore.edit { p ->
            p[CatalogKeys.PAYLOAD] = raw
            p[CatalogKeys.FETCHED_AT] = System.currentTimeMillis()
        }
        body.data.map { it.toDomain() }
    }

    private fun parse(raw: String): List<OpenRouterModel> =
        json.decodeFromString(OpenRouterModelsResponse.serializer(), raw).data.map { it.toDomain() }

    private fun OpenRouterModelDto.toDomain() = OpenRouterModel(
        id = id,
        name = name ?: id,
        contextLength = contextLength,
        // OpenRouter returns pricing as dollars-per-token strings; convert to per-1k.
        pricingPer1kInput = pricing?.prompt?.toDoubleOrNull()?.let { it * 1_000 },
        pricingPer1kOutput = pricing?.completion?.toDoubleOrNull()?.let { it * 1_000 },
    )

    companion object {
        val CACHE_TTL_MS: Long = TimeUnit.HOURS.toMillis(24)
    }
}
