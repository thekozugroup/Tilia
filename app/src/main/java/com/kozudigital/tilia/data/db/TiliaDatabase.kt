package com.kozudigital.tilia.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        InsightEntity::class,
        MetricReadingEntity::class,
        AnalysisArtifactEntity::class,
        SyncStateEntity::class,
        AnalysisSnapshotEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class PaionDatabase : RoomDatabase() {
    abstract fun insightDao(): InsightDao
    abstract fun metricReadingDao(): MetricReadingDao
    abstract fun analysisArtifactDao(): AnalysisArtifactDao
    abstract fun syncStateDao(): SyncStateDao
    abstract fun analysisSnapshotDao(): AnalysisSnapshotDao

    companion object {
        const val DB_NAME = "paion.db"

        fun build(context: Context): PaionDatabase =
            Room.databaseBuilder(context.applicationContext, PaionDatabase::class.java, DB_NAME)
                .fallbackToDestructiveMigration() // pre-1.0; replace with proper migrations later.
                .build()
    }
}
