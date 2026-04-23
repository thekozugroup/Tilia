package com.kozudigital.tilia.di

import com.kozudigital.tilia.ai.InsightEngineFacade
import com.kozudigital.tilia.ai.OpenRouterCatalogImpl
import com.kozudigital.tilia.data.health.AnalysisOrchestratorImpl
import com.kozudigital.tilia.data.health.HealthSyncRepositoryImpl
import com.kozudigital.tilia.domain.contract.AnalysisOrchestrator
import com.kozudigital.tilia.domain.contract.HealthSyncRepository
import com.kozudigital.tilia.domain.contract.InsightEngine
import com.kozudigital.tilia.domain.contract.OpenRouterCatalog
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt bindings that connect UI-facing [com.kozudigital.tilia.domain.contract] interfaces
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

