package com.kozudigital.tilia.data.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt module for the Health Connect data layer.
 *
 * [HealthConnectManager], [HealthSyncRepositoryImpl], and [AnalysisOrchestratorImpl]
 * are all @Inject-constructed; Hilt resolves them without explicit @Provides.
 * Contract bindings live in [com.kozudigital.tilia.di.ContractBindingsModule].
 */
@Module
@InstallIn(SingletonComponent::class)
object HealthConnectModule {

    @Provides
    @Singleton
    fun provideHealthConnectClient(@ApplicationContext ctx: Context): HealthConnectClient? =
        runCatching { HealthConnectClient.getOrCreate(ctx) }.getOrNull()
}
