package com.kozudigital.tilia.di

import android.content.Context
import com.kozudigital.tilia.ai.DataQueryService
import com.kozudigital.tilia.data.db.AnalysisArtifactDao
import com.kozudigital.tilia.data.db.AnalysisSnapshotDao
import com.kozudigital.tilia.data.db.DataQueryServiceImpl
import com.kozudigital.tilia.data.db.InsightDao
import com.kozudigital.tilia.data.db.MetricReadingDao
import com.kozudigital.tilia.data.db.PaionDatabase
import com.kozudigital.tilia.data.db.SyncStateDao
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataModule {

    @Provides
    @Singleton
    fun providePaionDatabase(@ApplicationContext context: Context): PaionDatabase =
        PaionDatabase.build(context)

    @Provides
    fun provideInsightDao(db: PaionDatabase): InsightDao = db.insightDao()

    @Provides
    fun provideMetricReadingDao(db: PaionDatabase): MetricReadingDao = db.metricReadingDao()

    @Provides
    fun provideAnalysisArtifactDao(db: PaionDatabase): AnalysisArtifactDao =
        db.analysisArtifactDao()

    @Provides
    fun provideSyncStateDao(db: PaionDatabase): SyncStateDao = db.syncStateDao()

    @Provides
    fun provideAnalysisSnapshotDao(db: PaionDatabase): AnalysisSnapshotDao =
        db.analysisSnapshotDao()

}

/**
 * Binds the Room-backed [DataQueryService] impl to the ai-layer interface.
 * Separate abstract module because @Binds cannot live in an `object` module.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class DataServiceBindingsModule {
    @Binds
    @Singleton
    abstract fun bindDataQueryService(impl: DataQueryServiceImpl): DataQueryService
}
