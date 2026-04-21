package com.paion.health.domain.model

import com.paion.health.data.health.HealthMetric

/**
 * Aggregate view of a single metric for the "Today" dashboard.
 */
data class MetricSnapshot(
    val metric: HealthMetric,
    val label: String,
    val currentValue: Double?,
    val unit: String,
    /** Last 14 daily points (or hourly for intraday metrics) for the sparkline. */
    val sparkline: List<Double>,
    /** Delta vs. trailing 28-day mean, as percent (e.g. +0.12 = +12%). null if unknown. */
    val vsAverage: Double?,
    val formatted: String,
)

/** Top-line hero metric shown at the apex of the dashboard. */
data class HeroMetric(
    val label: String,
    val valueText: String,
    val subtitle: String,
    /** 0f..1f for the ring indicator. */
    val progress: Float,
    val accent: HeroAccent,
)

enum class HeroAccent { Primary, Secondary, Tertiary }

data class DashboardData(
    val hero: HeroMetric,
    val cards: List<MetricSnapshot>,
    val lastSyncedEpochMs: Long?,
)
