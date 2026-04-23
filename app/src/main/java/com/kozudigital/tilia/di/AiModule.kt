package com.kozudigital.tilia.di

import com.kozudigital.tilia.ai.AiConfigRepository
import com.kozudigital.tilia.ai.OpenAiApi
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.util.concurrent.TimeUnit
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AiModule {

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
        isLenient = true
    }

    /**
     * Interceptor attaches OpenRouter-required headers per-request from the
     * latest stored [AiConfig]. Keeping auth out of the Retrofit factory lets
     * the user rotate keys without rebuilding the client.
     */
    @Provides
    @Singleton
    fun provideAuthInterceptor(repo: AiConfigRepository): Interceptor = Interceptor { chain ->
        val cfg = runBlocking { repo.current() }
        val builder = chain.request().newBuilder()
        if (cfg.apiKey.isNotBlank()) {
            builder.header("Authorization", "Bearer ${cfg.apiKey}")
        }
        // OpenRouter-specific attribution headers (safely ignored by raw OpenAI).
        builder.header("HTTP-Referer", cfg.referer)
        builder.header("X-Title", cfg.appTitle)
        chain.proceed(builder.build())
    }

    @Provides
    @Singleton
    fun provideOkHttp(authInterceptor: Interceptor): OkHttpClient {
        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BASIC
            redactHeader("Authorization")
        }
        return OkHttpClient.Builder()
            .addInterceptor(authInterceptor)
            .addInterceptor(logging)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS) // LLM calls can be slow
            .writeTimeout(30, TimeUnit.SECONDS)
            .callTimeout(180, TimeUnit.SECONDS)
            .build()
    }

    @Provides
    @Singleton
    fun provideRetrofit(
        client: OkHttpClient,
        json: Json,
        repo: AiConfigRepository,
    ): Retrofit {
        val baseUrl = runBlocking { repo.current() }.baseUrl.let {
            if (it.endsWith("/")) it else "$it/"
        }
        val contentType = "application/json".toMediaType()
        return Retrofit.Builder()
            .baseUrl(baseUrl)
            .client(client)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
    }

    @Provides
    @Singleton
    fun provideOpenAiApi(retrofit: Retrofit): OpenAiApi =
        retrofit.create(OpenAiApi::class.java)

    // InsightEngine is constructor-injected (@Inject constructor); Hilt resolves it directly.
}
