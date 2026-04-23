package com.kozudigital.tilia.ui.theme

import androidx.compose.ui.graphics.Color
import com.kozudigital.tilia.data.health.HealthMetric

/**
 * Fitbit-inspired per-metric accent palette.
 *
 * The consumer Fitbit app colour-codes each tile (steps green, heart pink,
 * sleep purple, etc.) so the user can scan the Health tab without reading
 * labels. Our MaterialTheme primary/secondary/tertiary tokens can't do this
 * on their own — we need a per-metric mapping.
 *
 * Colours below were eyeballed from the Fitbit redesign reference images in
 * the Fitbit redesign reference PNGs in the project root, and tuned one notch
 * toward our dark-surface theme so they don't vibrate on the near-black
 * `surfaceContainer`. Keep them saturated enough that the sparkline line is
 * clearly visible against that background (alpha tests were done at ~0.22).
 */
object FitbitPalette {
    // --- Colours sampled directly from the Fitbit Health screen references
    // --- at docs/reference/fitbit_health_home.png / fitbit_ref_home.png.
    // The palette is intentionally narrow: Fitbit uses roughly four accent
    // colours (green / blue / pink / white-grey) applied per-tile rather than
    // a rainbow per-metric. We stick closer to that so the dashboard reads as
    // one product, not 20 unrelated charts.

    // Activity — the saturated mint-green used on Breathing rate / SpO₂ /
    // Resting HR / HRV line + dots.
    val ActivityGreen = Color(0xFF3CD97C)
    val ActivityTeal = Color(0xFF3CD97C)

    // Cardio / HR — Fitbit uses a near-white line for the dense intraday HR
    // sparkline ("42–150 bpm"). We keep a pink for dedicated cardio tiles
    // where a colour accent reads better.
    val HeartPink = Color(0xFFF65058)
    val HeartDeepRed = Color(0xFFE5E7EB) // light-grey line for intraday HR

    // Recovery — same green family as activity (Fitbit doesn't split these).
    val RecoveryTeal = Color(0xFF3CD97C)

    // Sleep — Fitbit purple.
    val SleepPurple = Color(0xFF8B7BE8)
    val SleepDeep = Color(0xFF5E35B1)

    // Cardio-fitness — Fitbit orange.
    val CardioOrange = Color(0xFFFFA726)

    // Body composition — Fitbit's exact Weight-line cyan-blue.
    val BodyBlue = Color(0xFF4FC3F7)

    // Hydration — cyan (adjacent to weight blue).
    val HydrationCyan = Color(0xFF4FC3F7)

    // Oxygen / SpO2 — Fitbit uses the same green as activity for SpO₂.
    val OxygenViolet = Color(0xFF3CD97C)

    // Blood pressure — Fitbit coral.
    val BpRed = Color(0xFFF65058)

    // Temperature / respiration — Fitbit green is used for breathing rate.
    val TempAmber = Color(0xFF3CD97C)

    // Distance — activity green.
    val DistanceGreen = Color(0xFF3CD97C)

    /**
     * Accent colour for a metric. Falls back to [ActivityGreen] for anything
     * unrecognised so new metrics don't produce a blank MaterialTheme.primary
     * colour that loses the Fitbit-style differentiation.
     */
    fun accentFor(metric: HealthMetric): Color = when (metric) {
        HealthMetric.STEPS,
        HealthMetric.ACTIVE_CALORIES,
        HealthMetric.TOTAL_CALORIES,
        HealthMetric.EXERCISE_DURATION -> ActivityGreen

        HealthMetric.DISTANCE -> DistanceGreen

        HealthMetric.HEART_RATE -> HeartPink
        HealthMetric.RESTING_HEART_RATE -> HeartDeepRed

        HealthMetric.HRV_RMSSD -> RecoveryTeal

        HealthMetric.SLEEP_DURATION,
        HealthMetric.SLEEP_STAGES -> SleepPurple

        HealthMetric.VO2_MAX -> CardioOrange

        HealthMetric.WEIGHT,
        HealthMetric.BODY_FAT,
        HealthMetric.LEAN_MASS -> BodyBlue

        HealthMetric.HYDRATION -> HydrationCyan

        HealthMetric.OXYGEN_SATURATION -> OxygenViolet

        HealthMetric.BLOOD_PRESSURE_SYS,
        HealthMetric.BLOOD_PRESSURE_DIA -> BpRed

        HealthMetric.BODY_TEMP,
        HealthMetric.RESPIRATORY_RATE -> TempAmber
    }

    /**
     * Soft container tint (≈18 % alpha) for chip backgrounds and sparkline fills.
     * Centralised so dashboard / trends / insights stay in sync.
     */
    fun containerFor(metric: HealthMetric, alpha: Float = 0.18f): Color =
        accentFor(metric).copy(alpha = alpha)

    /**
     * Daily-goal default for metrics that support one. Used by the hero card
     * to render a progress ring regardless of which metric the user focuses on.
     * Null for metrics where "progress to a goal" is nonsensical — those will
     * instead render the value + 28-day delta and skip the ring.
     */
    /**
     * Short, friendly label for the hero / pickers. Replaces the auto-derived
     * `metric.name.replace('_', ' ')` which gives clunky names like
     * "Sleep duration" — we want "Sleep" on the hero.
     */
    fun friendlyLabel(metric: HealthMetric): String = when (metric) {
        HealthMetric.STEPS -> "Steps today"
        HealthMetric.HEART_RATE -> "Heart rate"
        HealthMetric.RESTING_HEART_RATE -> "Resting HR"
        HealthMetric.HRV_RMSSD -> "HRV"
        HealthMetric.SLEEP_DURATION -> "Sleep"
        HealthMetric.SLEEP_STAGES -> "Sleep stages"
        HealthMetric.ACTIVE_CALORIES -> "Active calories"
        HealthMetric.TOTAL_CALORIES -> "Calories"
        HealthMetric.EXERCISE_DURATION -> "Exercise"
        HealthMetric.WEIGHT -> "Weight"
        HealthMetric.BODY_FAT -> "Body fat"
        HealthMetric.LEAN_MASS -> "Lean mass"
        HealthMetric.HYDRATION -> "Hydration"
        HealthMetric.BLOOD_PRESSURE_SYS -> "BP systolic"
        HealthMetric.BLOOD_PRESSURE_DIA -> "BP diastolic"
        HealthMetric.OXYGEN_SATURATION -> "SpO₂"
        HealthMetric.VO2_MAX -> "VO₂ max"
        HealthMetric.BODY_TEMP -> "Body temp"
        HealthMetric.RESPIRATORY_RATE -> "Breath rate"
        HealthMetric.DISTANCE -> "Distance"
    }

    /**
     * Short unit suffix for display (e.g. "bpm", "min", "kcal"). Prefer this
     * over `metric.unit` so the hero reads "72 bpm" not "72 beats per minute".
     */
    fun unitSuffix(metric: HealthMetric): String = when (metric) {
        HealthMetric.STEPS -> ""
        HealthMetric.HEART_RATE,
        HealthMetric.RESTING_HEART_RATE -> "bpm"
        HealthMetric.HRV_RMSSD -> "ms"
        HealthMetric.SLEEP_DURATION,
        HealthMetric.SLEEP_STAGES,
        HealthMetric.EXERCISE_DURATION -> "min"
        HealthMetric.ACTIVE_CALORIES,
        HealthMetric.TOTAL_CALORIES -> "kcal"
        HealthMetric.WEIGHT,
        HealthMetric.LEAN_MASS -> "kg"
        HealthMetric.BODY_FAT,
        HealthMetric.OXYGEN_SATURATION -> "%"
        HealthMetric.HYDRATION -> "L"
        HealthMetric.DISTANCE -> "m"
        HealthMetric.BLOOD_PRESSURE_SYS,
        HealthMetric.BLOOD_PRESSURE_DIA -> "mmHg"
        HealthMetric.VO2_MAX -> "ml/kg/min"
        HealthMetric.BODY_TEMP -> "°C"
        HealthMetric.RESPIRATORY_RATE -> "br/min"
    }

    fun defaultGoal(metric: HealthMetric): Double? = when (metric) {
        HealthMetric.STEPS -> 10_000.0
        HealthMetric.ACTIVE_CALORIES -> 500.0
        HealthMetric.TOTAL_CALORIES -> 2_200.0
        HealthMetric.EXERCISE_DURATION -> 30.0
        HealthMetric.SLEEP_DURATION -> 480.0      // 8 h in minutes
        HealthMetric.HYDRATION -> 2.5             // liters
        HealthMetric.DISTANCE -> 6_000.0          // meters
        // For metrics where "higher" isn't a goal (HR, BP, BodyTemp, SpO2),
        // we show trend without a ring.
        else -> null
    }
}
