package com.kozudigital.tilia.domain.model

import java.time.Instant

/**
 * A single AI-generated health insight.
 */
data class Insight(
    val id: String,
    val headline: String,
    val body: String,
    val category: InsightCategory,
    val confidence: Float, // 0f..1f
    val supportingMetrics: List<String>,
    val actions: List<InsightAction>,
    val createdAt: Instant,
)

data class InsightAction(
    val id: String,
    val text: String,
    val completed: Boolean = false,
)

enum class InsightCategory(val label: String) {
    Sleep("Sleep"),
    Activity("Activity"),
    Recovery("Recovery"),
    Nutrition("Nutrition"),
    Other("General"),
}

/** Summary of a single metric analysis — slope, significance, direction. */
data class TrendSummary(
    val metricKey: String,
    val label: String,
    val slopePerDay: Double,
    val pValue: Double,
    val direction: TrendDirection,
    val unit: String,
)

enum class TrendDirection { Up, Down, Flat }

/** NxN correlation matrix for the selected metric set. */
data class CorrelationMatrix(
    val labels: List<String>,
    /** labels.size x labels.size, values in [-1, 1]. */
    val values: Array<DoubleArray>,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is CorrelationMatrix) return false
        return labels == other.labels && values.contentDeepEquals(other.values)
    }
    override fun hashCode(): Int = 31 * labels.hashCode() + values.contentDeepHashCode()
}

/** Cross-correlation at lags — used for "sleep today affects mood tomorrow"-type plots. */
data class LagCorrelation(
    val lags: IntArray,
    val values: DoubleArray,
    val sourceLabel: String,
    val targetLabel: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LagCorrelation) return false
        return lags.contentEquals(other.lags) &&
            values.contentEquals(other.values) &&
            sourceLabel == other.sourceLabel &&
            targetLabel == other.targetLabel
    }
    override fun hashCode(): Int {
        var r = lags.contentHashCode()
        r = 31 * r + values.contentHashCode()
        r = 31 * r + sourceLabel.hashCode()
        r = 31 * r + targetLabel.hashCode()
        return r
    }
}
