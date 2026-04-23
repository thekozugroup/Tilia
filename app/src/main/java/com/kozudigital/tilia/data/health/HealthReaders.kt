package com.kozudigital.tilia.data.health

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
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
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Per-record-type readers. Each metric emits a `List<TimeSeriesPoint>` bucketed per its semantics.
 * Empty datasets return empty lists (caller is responsible for skipping).
 */
class HealthReaders(private val client: HealthConnectClient) {

    suspend fun read(metric: HealthMetric, start: Instant, end: Instant): List<TimeSeriesPoint> =
        when (metric) {
            HealthMetric.STEPS -> readSteps(start, end)
            HealthMetric.HEART_RATE -> readHeartRate(start, end)
            HealthMetric.RESTING_HEART_RATE -> readRestingHr(start, end)
            HealthMetric.HRV_RMSSD -> readHrv(start, end)
            HealthMetric.SLEEP_DURATION -> readSleepDuration(start, end)
            HealthMetric.SLEEP_STAGES -> readSleepStages(start, end)
            HealthMetric.ACTIVE_CALORIES -> readActiveCalories(start, end)
            HealthMetric.TOTAL_CALORIES -> readTotalCalories(start, end)
            HealthMetric.EXERCISE_DURATION -> readExerciseDuration(start, end)
            HealthMetric.WEIGHT -> readWeight(start, end)
            HealthMetric.BODY_FAT -> readBodyFat(start, end)
            HealthMetric.LEAN_MASS -> readLeanMass(start, end)
            HealthMetric.HYDRATION -> readHydration(start, end)
            HealthMetric.BLOOD_PRESSURE_SYS -> readBloodPressure(start, end, systolic = true)
            HealthMetric.BLOOD_PRESSURE_DIA -> readBloodPressure(start, end, systolic = false)
            HealthMetric.OXYGEN_SATURATION -> readOxygenSat(start, end)
            HealthMetric.VO2_MAX -> readVo2Max(start, end)
            HealthMetric.BODY_TEMP -> readBodyTemp(start, end)
            HealthMetric.RESPIRATORY_RATE -> readRespiratoryRate(start, end)
            HealthMetric.DISTANCE -> readDistance(start, end)
        }

    private suspend inline fun <reified T : Record> readAll(start: Instant, end: Instant): List<T> =
        client.readRecords(
            ReadRecordsRequest(T::class, TimeRangeFilter.between(start, end))
        ).records

    private fun dayKey(instant: Instant): Long =
        instant.atZone(ZoneId.systemDefault()).toLocalDate()
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun hourKey(instant: Instant): Long =
        instant.truncatedTo(ChronoUnit.HOURS).toEpochMilli()

    // --- Readers ---

    private suspend fun readSteps(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<StepsRecord>(s, e)
            .groupBy { dayKey(it.startTime) }
            .map { (k, v) -> point(HealthMetric.STEPS, k, v.sumOf { it.count.toDouble() }) }

    private suspend fun readHeartRate(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<HeartRateRecord>(s, e)
            .flatMap { rec -> rec.samples.map { it.time to it.beatsPerMinute.toDouble() } }
            .groupBy { hourKey(it.first) }
            .map { (k, v) -> point(HealthMetric.HEART_RATE, k, v.map { it.second }.average()) }

    private suspend fun readRestingHr(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<RestingHeartRateRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.RESTING_HEART_RATE, k, v.map { it.beatsPerMinute.toDouble() }.average()) }

    private suspend fun readHrv(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<HeartRateVariabilityRmssdRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.HRV_RMSSD, k, v.map { it.heartRateVariabilityMillis }.average()) }

    private suspend fun readSleepDuration(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<SleepSessionRecord>(s, e)
            .groupBy { dayKey(it.startTime) }
            .map { (k, v) ->
                val mins = v.sumOf { ChronoUnit.MINUTES.between(it.startTime, it.endTime).toDouble() }
                point(HealthMetric.SLEEP_DURATION, k, mins)
            }

    private suspend fun readSleepStages(s: Instant, e: Instant): List<TimeSeriesPoint> {
        val sessions = readAll<SleepSessionRecord>(s, e)
        return sessions.groupBy { dayKey(it.startTime) }.map { (k, v) ->
            val stageMinutes = mutableMapOf<String, Double>()
            v.flatMap { it.stages }.forEach { stage ->
                val key = stage.stage.toString()
                val mins = ChronoUnit.MINUTES.between(stage.startTime, stage.endTime).toDouble()
                stageMinutes[key] = (stageMinutes[key] ?: 0.0) + mins
            }
            TimeSeriesPoint(
                metric = HealthMetric.SLEEP_STAGES,
                epochMillis = k,
                value = stageMinutes.values.sum(),
                unit = HealthMetric.SLEEP_STAGES.unit,
                extras = stageMinutes,
            )
        }
    }

    private suspend fun readActiveCalories(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<ActiveCaloriesBurnedRecord>(s, e)
            .groupBy { dayKey(it.startTime) }
            .map { (k, v) -> point(HealthMetric.ACTIVE_CALORIES, k, v.sumOf { it.energy.inKilocalories }) }

    private suspend fun readTotalCalories(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<TotalCaloriesBurnedRecord>(s, e)
            .groupBy { dayKey(it.startTime) }
            .map { (k, v) -> point(HealthMetric.TOTAL_CALORIES, k, v.sumOf { it.energy.inKilocalories }) }

    private suspend fun readExerciseDuration(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<ExerciseSessionRecord>(s, e)
            .groupBy { dayKey(it.startTime) }
            .map { (k, v) ->
                val mins = v.sumOf { ChronoUnit.MINUTES.between(it.startTime, it.endTime).toDouble() }
                point(HealthMetric.EXERCISE_DURATION, k, mins)
            }

    private suspend fun readWeight(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<WeightRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.WEIGHT, k, v.maxByOrNull { it.time }!!.weight.inKilograms) }

    private suspend fun readBodyFat(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<BodyFatRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.BODY_FAT, k, v.maxByOrNull { it.time }!!.percentage.value) }

    private suspend fun readLeanMass(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<LeanBodyMassRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.LEAN_MASS, k, v.maxByOrNull { it.time }!!.mass.inKilograms) }

    private suspend fun readHydration(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<HydrationRecord>(s, e)
            .groupBy { dayKey(it.startTime) }
            .map { (k, v) -> point(HealthMetric.HYDRATION, k, v.sumOf { it.volume.inLiters }) }

    private suspend fun readBloodPressure(s: Instant, e: Instant, systolic: Boolean): List<TimeSeriesPoint> {
        val metric = if (systolic) HealthMetric.BLOOD_PRESSURE_SYS else HealthMetric.BLOOD_PRESSURE_DIA
        return readAll<BloodPressureRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) ->
                val vals = v.map { if (systolic) it.systolic.inMillimetersOfMercury else it.diastolic.inMillimetersOfMercury }
                point(metric, k, vals.average())
            }
    }

    private suspend fun readOxygenSat(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<OxygenSaturationRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.OXYGEN_SATURATION, k, v.map { it.percentage.value }.average()) }

    private suspend fun readVo2Max(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<Vo2MaxRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.VO2_MAX, k, v.maxByOrNull { it.time }!!.vo2MillilitersPerMinuteKilogram) }

    private suspend fun readBodyTemp(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<BodyTemperatureRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.BODY_TEMP, k, v.map { it.temperature.inCelsius }.average()) }

    private suspend fun readRespiratoryRate(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<RespiratoryRateRecord>(s, e)
            .groupBy { dayKey(it.time) }
            .map { (k, v) -> point(HealthMetric.RESPIRATORY_RATE, k, v.map { it.rate }.average()) }

    private suspend fun readDistance(s: Instant, e: Instant): List<TimeSeriesPoint> =
        readAll<DistanceRecord>(s, e)
            .groupBy { dayKey(it.startTime) }
            .map { (k, v) -> point(HealthMetric.DISTANCE, k, v.sumOf { it.distance.inMeters }) }

    private fun point(m: HealthMetric, epoch: Long, value: Double) =
        TimeSeriesPoint(metric = m, epochMillis = epoch, value = value, unit = m.unit)
}
