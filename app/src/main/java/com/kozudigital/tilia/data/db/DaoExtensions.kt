package com.kozudigital.tilia.data.db

import com.kozudigital.tilia.data.health.HealthMetric

/**
 * Dispatches to the right aggregation column for a given metric, avoiding
 * a combinatorial @Query explosion in the DAO.
 */
suspend fun MetricReadingDao.agg(
    metric: HealthMetric,
    agg: HealthMetric.Aggregation,
    start: Long,
    end: Long,
): Double? = when (agg) {
    HealthMetric.Aggregation.SUM -> sum(metric.name, start, end)
    HealthMetric.Aggregation.AVG -> avg(metric.name, start, end)
    HealthMetric.Aggregation.LATEST -> latest(metric.name, start, end)
}
