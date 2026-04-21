package com.paion.health.di

import com.paion.health.ai.InsightEngineFacade
import com.paion.health.ai.OpenRouterCatalogImpl
import com.paion.health.data.health.AnalysisOrchestratorImpl
import com.paion.health.data.health.HealthSyncRepositoryImpl
import com.paion.health.domain.contract.AnalysisOrchestrator
import com.paion.health.domain.contract.HealthSyncRepository
import com.paion.health.domain.contract.InsightEngine
import com.paion.health.domain.contract.OpenRouterCatalog
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt bindings that connect UI-facing [com.paion.health.domain.contract] interfaces
 * to their concrete implementations in the data/ai layers. The UI never depends on
 * the concrete classes — only on these contracts.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class ContractBindingsModule {

    @Binds
    @Singleton
    abstract fun bindHealthSyncRepository(
        impl: HealthSyncRepositoryImpl,
    ): HealthSyncRepository

    @Binds
    @Singleton
    abstract fun bindAnalysisOrchestrator(
        impl: AnalysisOrchestratorImpl,
    ): AnalysisOrchestrator

    @Binds
    @Singleton
    abstract fun bindInsightEngine(
        impl: InsightEngineFacade,
    ): InsightEngine

    @Binds
    @Singleton
    abstract fun bindOpenRouterCatalog(
        impl: OpenRouterCatalogImpl,
    ): OpenRouterCatalog
}

