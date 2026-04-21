# Paion

Android health-insights app. Jetpack Compose + Material 3 Expressive. Rust analysis core via JNI. OpenRouter-compatible AI for actionable insights.

## Architecture

- **app/** — Kotlin / Jetpack Compose UI, Hilt DI, Room cache, Retrofit client
  - `ui/` — onboarding, dashboard, trends, insights, settings (Material 3 Expressive)
  - `data/health/` — Health Connect readers for 20 metrics + periodic WorkManager sync
  - `data/db/` — Room entities (readings, insights, snapshots, sync state)
  - `ai/` — OpenRouter client, tool-calling insight engine, encrypted key storage
  - `analysis/` — Kotlin bridge to Rust via JNI
  - `domain/` — contracts + mappers
- **rust-core/** — `cdylib` compiled via cargo-ndk
  - Pearson + Spearman + time-lagged cross-correlation (rayon-parallel)
  - Linear regression + Mann-Kendall trend + weekly seasonality
  - Rolling z-score / IQR / CUSUM anomaly detection
  - 1-year moving-window normalization
- **scripts/** — `build-rust.sh` helper

## Build

```sh
export JAVA_HOME=$(/usr/libexec/java_home -v 21)
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
./gradlew :app:assembleDebug
```

The `:app:preBuild` task runs `cargoBuildRust` which emits `.so` into `app/src/main/jniLibs/{arm64-v8a,x86_64}/libpaion_core.so`.

## Emulator test

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am start -n com.paion.health.debug/com.paion.health.MainActivity
```

## Required runtime config

1. Install Health Connect (`com.google.android.apps.healthdata`) if not present.
2. Grant read permissions for all 20 metrics.
3. Paste OpenRouter API key in onboarding page 3; pick any OpenAI-compatible model.

Key is persisted via `EncryptedSharedPreferences`; config via DataStore.

## Data flow

Health Connect → Room cache → Rust `analyze(json)` → `AnalysisOutput` persisted → `InsightEngine` builds prompt + tool-calling loop → `GeneratedInsight` stored and rendered.

Full sync + analysis scheduled every 3h via WorkManager (`BatteryNotLow`, `NetworkType.NOT_REQUIRED`).
