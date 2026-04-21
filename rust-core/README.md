# paion_core

Concurrent health-data analysis library for the Paion Android app.

## What it does

Given up to a year of daily health metrics (HRV, resting HR, sleep, steps, ...)
`paion_core` computes, in parallel:

- Pearson + Spearman correlations across every metric pair
- Lagged cross-correlation (+/- 7 days) to surface lead/lag relationships
  (e.g. *sleep tonight -> HRV tomorrow*)
- Linear-regression trends with 95% CI, Mann-Kendall trend test,
  weekly seasonality
- Anomalies: rolling 30-day z-score, IQR outliers, CUSUM change-points
- Descriptive stats: mean/median/p25/p75/p95, weekly & monthly aggregates,
  missing-day ratio
- 7-day moving averages per metric

All math is CPU-bound and parallelised with `rayon`. Typical 10-metric,
365-day analysis runs in well under 100 ms on a mid-range Android device.

## Prerequisites

```bash
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
```

An Android NDK must be installed and `ANDROID_NDK_HOME` exported.

## Build for Android

From this directory:

```bash
cargo ndk -t arm64-v8a -t x86_64 -o ../app/src/main/jniLibs build --release
```

This drops `libpaion_core.so` into
`app/src/main/jniLibs/{arm64-v8a,x86_64}/`, where the Kotlin `RustBridge`
object will find it via `System.loadLibrary("paion_core")`.

## Run host-side tests

```bash
cargo test
```

Includes unit tests per module and integration tests with synthetic correlated
data verifying detection is > 0.8 on known-correlated series.

## Kotlin usage

```kotlin
val inputJson = Json.encodeToString(AnalysisInput(series, windowDays = 365))
val outputJson = RustBridge.analyze(inputJson)
val result = Json.decodeFromString<AnalysisOutput>(outputJson)
```

## Layout

| File                  | Responsibility                                |
|-----------------------|-----------------------------------------------|
| `src/lib.rs`          | JNI entry points + panic-safe wrapper         |
| `src/bridge.rs`       | JSON in -> parallel analysis -> JSON out      |
| `src/model.rs`        | Shared data types (serde)                     |
| `src/window.rs`       | 1-year window + gap handling                  |
| `src/correlation.rs`  | Pearson / Spearman / lagged, rayon-parallel   |
| `src/trends.rs`       | Regression, Mann-Kendall, seasonality         |
| `src/anomaly.rs`      | Z-score / IQR / CUSUM                         |
| `src/stats.rs`        | Descriptive + calendar aggregates             |
| `tests/integration.rs`| End-to-end through the JSON interface         |
