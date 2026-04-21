package com.paion.health.di

import android.content.Context
import com.paion.health.ai.DataQueryService
import com.paion.health.data.db.AnalysisArtifactDao
import com.paion.health.data.db.AnalysisSnapshotDao
import com.paion.health.data.db.DataQueryServiceImpl
import com.paion.health.data.db.InsightDao
import com.paion.health.data.db.MetricReadingDao
import com.paion.health.data.db.PaionDatabase
import com.paion.health.data.db.SyncStateDao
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
