package com.kozudigital.tilia.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Persisted AI-generated insight. Stored with an `expiresAt` for TTL pruning
 * so stale interpretations don't surface to the user.
 */
@Entity(
    tableName = "insights",
    indices = [Index("generatedAt"), Index("expiresAt")]
)
data class InsightEntity(
    @PrimaryKey val id: String,
    val headline: String,
    val body: String,
    val confidence: Double,
    @ColumnInfo(name = "supportingMetrics") val supportingMetricsJson: String,
    @ColumnInfo(name = "suggestedActions") val suggestedActionsJson: String,
    val disclaimer: String?,
    val model: String?,
    val totalTokens: Int,
    val windowDays: Int,
    val generatedAt: Long, // epoch millis
    val expiresAt: Long,
)

/**
 * Raw health metric reading, cached locally for the AI + analysis layers.
 * Primary key is a deterministic "${metric}:${ts}" string so upserts are idempotent
 * across re-syncs.
 */
@Entity(
    tableName = "metric_readings",
    indices = [Index("metric"), Index("ts"), Index(value = ["metric", "ts"])]
)
data class MetricReadingEntity(
    @PrimaryKey val id: String,
    val metric: String,
    val ts: Long, // epoch millis
    val value: Double,
    val unit: String?,
    val sourcePackage: String? = null,
    val extrasJson: String? = null,
)

/**
 * Per-metric sync bookkeeping. Written on every successful sync attempt so
 * incremental pulls can resume from the last watermark with a small overlap.
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val metric: String,
    val lastSyncMillis: Long,
    val lastPointCount: Int,
)

/**
 * A persisted snapshot of a full Rust-analysis run — the entire JSON payload
 * plus a short human-readable summary used as the seed prompt for the AI.
 */
@Entity(tableName = "analysis_snapshots")
data class AnalysisSnapshotEntity(
    @PrimaryKey val generatedAtMillis: Long,
    val summary: String,
    val payloadJson: String,
)

/**
 * Cached analysis artifact produced by the Rust engine so the AI tools
 * (`get_correlation`, `get_trend`) can serve them without re-running analysis.
 */
@Entity(
    tableName = "analysis_artifacts",
    primaryKeys = ["kind", "keyA", "keyB"],
    indices = [Index("kind")]
)
data class AnalysisArtifactEntity(
    val kind: String,      // "correlation" | "trend"
    val keyA: String,      // metric (for trend) or metric_a (for correlation)
    val keyB: String,      // "" for trend, metric_b for correlation
    val value: Double?,    // r for correlation, slopePerDay for trend
    val rSquared: Double?, // null for correlation
    val n: Int,
    val method: String?,
    val windowDays: Int,
    val computedAt: Long,
)
