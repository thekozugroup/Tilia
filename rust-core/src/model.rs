//! Core data model types shared across the analysis pipeline.
//!
//! All types derive `Serialize` / `Deserialize` so they can round-trip through
//! the JNI boundary as JSON strings.

use serde::{Deserialize, Serialize};
use std::collections::HashMap;

/// A single observation in a metric time-series.
///
/// `ts` is a Unix timestamp in **milliseconds** (matches `System.currentTimeMillis()`
/// on Android). Using ms avoids ambiguity when Kotlin serializes `Long` values.
#[derive(Debug, Clone, Copy, Serialize, Deserialize, PartialEq)]
pub struct TimeSeriesPoint {
    pub ts: i64,
    pub value: f64,
    }

/// A named series of observations for a single health metric
/// (e.g. `"hrv"`, `"sleep_minutes"`, `"resting_hr"`).
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct MetricSeries {
    pub metric: String,
    pub points: Vec<TimeSeriesPoint>,
}

impl MetricSeries {
    pub fn is_empty(&self) -> bool { self.points.is_empty() }
    pub fn len(&self) -> usize { self.points.len() }
}

/// Top-level input JSON shape, as sent from Kotlin via `RustBridge.analyze`.
#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AnalysisInput {
    pub series: Vec<MetricSeries>,
    /// Size of the moving analysis window, in days. Typical value: 365.
    pub window_days: u32,
    /// Optional "now" timestamp in ms. If `None` the Rust side uses the current
    /// system clock. Exposing it lets tests pin time deterministically.
    #[serde(default)]
    pub now_ms: Option<i64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Correlation {
    pub metric_a: String,
    pub metric_b: String,
    pub pearson: f64,
    pub spearman: f64,
    /// Lag in days that maximises |cross-correlation|. Positive = b lags a.
    pub best_lag_days: i32,
    pub best_lag_corr: f64,
    /// Approximate two-sided p-value via Fisher z-transform.
    pub p_value: f64,
    pub n: usize,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Trend {
    pub metric: String,
    /// Linear regression slope in units per day.
    pub slope_per_day: f64,
    pub intercept: f64,
    /// 95% CI on the slope.
    pub slope_ci_low: f64,
    pub slope_ci_high: f64,
    pub r_squared: f64,
    /// Mann-Kendall test statistic Z. |Z| > 1.96 roughly indicates a trend.
    pub mann_kendall_z: f64,
    pub mann_kendall_p: f64,
    /// Weekly seasonal component (7 values, Mon..Sun offset from mean).
    pub weekly_seasonality: Vec<f64>,
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Anomaly {
    pub metric: String,
    pub ts: i64,
    pub value: f64,
    pub score: f64,
    pub kind: String, // "zscore" | "iqr" | "changepoint"
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct Stats {
    pub metric: String,
    pub count: usize,
    pub mean: f64,
    pub median: f64,
    pub stddev: f64,
    pub min: f64,
    pub max: f64,
    pub p25: f64,
    pub p75: f64,
    pub p95: f64,
    pub missing_day_ratio: f64,
    pub weekly_means: Vec<(i64, f64)>,  // (week_start_ms, mean)
    pub monthly_means: Vec<(i64, f64)>, // (month_start_ms, mean)
}

#[derive(Debug, Clone, Serialize, Deserialize)]
pub struct AnalysisOutput {
    pub correlations: Vec<Correlation>,
    pub trends: Vec<Trend>,
    pub anomalies: Vec<Anomaly>,
    pub summary_stats: Vec<Stats>,
    /// `metric -> [(ts_ms, value)]` rolling 7-day moving average.
    pub moving_averages: HashMap<String, Vec<(i64, f64)>>,
    /// Epoch-ms timestamp of when the analysis ran.
    pub generated_at: i64,
    /// Echoed window size for client-side sanity checking.
    pub window_days: u32,
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn roundtrip_input() {
        let input = AnalysisInput {
            series: vec![MetricSeries {
                metric: "hrv".into(),
                points: vec![TimeSeriesPoint { ts: 1, value: 42.0 }],
            }],
            window_days: 365,
            now_ms: Some(100),
        };
        let j = serde_json::to_string(&input).unwrap();
        let back: AnalysisInput = serde_json::from_str(&j).unwrap();
        assert_eq!(back.series.len(), 1);
        assert_eq!(back.window_days, 365);
    }

    #[test]
    fn empty_series_reports_empty() {
        let s = MetricSeries { metric: "x".into(), points: vec![] };
        assert!(s.is_empty());
        assert_eq!(s.len(), 0);
    }
}
