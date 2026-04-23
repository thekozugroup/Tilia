package com.kozudigital.tilia.data.health

import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.BasalMetabolicRateRecord
import androidx.health.connect.client.records.BloodPressureRecord
import androidx.health.connect.client.records.BodyFatRecord
import androidx.health.connect.client.records.BodyTemperatureRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.HeartRateVariabilityRmssdRecord
import androidx.health.connect.client.records.HydrationRecord
import androidx.health.connect.client.records.LeanBodyMassRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RespiratoryRateRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.WeightRecord
import kotlin.reflect.KClass

/**
 * Enumeration of all 20 supported Health Connect metrics.
 * Each metric maps to its record class, canonical unit, and aggregation bucket semantics.
 */
enum class HealthMetric(
    val recordClass: KClass<out Record>,
    val unit: String,
    val aggregation: Aggregation,
    val bucket: Bucket,
) {
    STEPS(StepsRecord::class, "count", Aggregation.SUM, Bucket.DAILY),
    HEART_RATE(HeartRateRecord::class, "bpm", Aggregation.AVG, Bucket.HOURLY),
    RESTING_HEART_RATE(RestingHeartRateRecord::class, "bpm", Aggregation.AVG, Bucket.DAILY),
    HRV_RMSSD(HeartRateVariabilityRmssdRecord::class, "ms", Aggregation.AVG, Bucket.DAILY),
    SLEEP_DURATION(SleepSessionRecord::class, "minutes", Aggregation.SUM, Bucket.DAILY),
    SLEEP_STAGES(SleepSessionRecord::class, "minutes", Aggregation.SUM, Bucket.DAILY),
    ACTIVE_CALORIES(ActiveCaloriesBurnedRecord::class, "kcal", Aggregation.SUM, Bucket.DAILY),
    TOTAL_CALORIES(TotalCaloriesBurnedRecord::class, "kcal", Aggregation.SUM, Bucket.DAILY),
    EXERCISE_DURATION(ExerciseSessionRecord::class, "minutes", Aggregation.SUM, Bucket.DAILY),
    WEIGHT(WeightRecord::class, "kg", Aggregation.LATEST, Bucket.DAILY),
    BODY_FAT(BodyFatRecord::class, "percent", Aggregation.LATEST, Bucket.DAILY),
    LEAN_MASS(LeanBodyMassRecord::class, "kg", Aggregation.LATEST, Bucket.DAILY),
    HYDRATION(HydrationRecord::class, "liters", Aggregation.SUM, Bucket.DAILY),
    BLOOD_PRESSURE_SYS(BloodPressureRecord::class, "mmHg", Aggregation.AVG, Bucket.DAILY),
    BLOOD_PRESSURE_DIA(BloodPressureRecord::class, "mmHg", Aggregation.AVG, Bucket.DAILY),
    OXYGEN_SATURATION(OxygenSaturationRecord::class, "percent", Aggregation.AVG, Bucket.DAILY),
    VO2_MAX(Vo2MaxRecord::class, "ml/kg/min", Aggregation.LATEST, Bucket.DAILY),
    BODY_TEMP(BodyTemperatureRecord::class, "celsius", Aggregation.AVG, Bucket.DAILY),
    RESPIRATORY_RATE(RespiratoryRateRecord::class, "breaths/min", Aggregation.AVG, Bucket.DAILY),
    DISTANCE(DistanceRecord::class, "meters", Aggregation.SUM, Bucket.DAILY);

    enum class Aggregation { SUM, AVG, LATEST }
    enum class Bucket { DAILY, HOURLY }

    companion object {
        fun all(): List<HealthMetric> = values().toList()

        /** Distinct record classes (some metrics share a record class, e.g. BP sys/dia). */
        fun distinctRecordClasses(): Set<KClass<out Record>> =
            values().map { it.recordClass }.toSet()
    }
}

/** Canonical daily/hourly time-series datapoint emitted by readers. */
data class TimeSeriesPoint(
    val metric: HealthMetric,
    val epochMillis: Long,
    val value: Double,
    val unit: String,
    val sourcePackage: String? = null,
    val extras: Map<String, Double> = emptyMap(),
)
