//! End-to-end integration tests that drive paion_core through its public
//! `run_analysis` JSON interface — the same path the JNI layer uses.

use paion_core::bridge::run_analysis;
use paion_core::model::{AnalysisInput, AnalysisOutput, MetricSeries, TimeSeriesPoint};
use paion_core::window::MS_PER_DAY;
use rand::rngs::StdRng;
use rand::{Rng, SeedableRng};

fn synth_pair(seed: u64, days: usize, coef: f64, noise: f64) -> (MetricSeries, MetricSeries) {
    let mut rng = StdRng::seed_from_u64(seed);
    let base_ts = 1_700_000_000_000i64 - (days as i64) * MS_PER_DAY;
    let mut a_pts = Vec::with_capacity(days);
    let mut b_pts = Vec::with_capacity(days);
    for i in 0..days {
        let ts = base_ts + i as i64 * MS_PER_DAY;
        let x: f64 = rng.gen_range(0.0..100.0);
        let y: f64 = coef * x + rng.gen_range(-noise..noise);
        a_pts.push(TimeSeriesPoint { ts, value: x });
        b_pts.push(TimeSeriesPoint { ts, value: y });
    }
    (
        MetricSeries { metric: "a".into(), points: a_pts },
        MetricSeries { metric: "b".into(), points: b_pts },
    )
}

#[test]
fn correlated_series_are_detected() {
    let (a, b) = synth_pair(42, 200, 1.5, 5.0);
    let input = AnalysisInput {
        series: vec![a, b],
        window_days: 365,
        now_ms: Some(1_700_000_000_000),
    };
    let j = serde_json::to_string(&input).unwrap();
    let out: AnalysisOutput = serde_json::from_str(&run_analysis(&j).unwrap()).unwrap();
    assert_eq!(out.correlations.len(), 1);
    assert!(out.correlations[0].pearson > 0.8,
        "expected strong correlation, got {}", out.correlations[0].pearson);
    assert!(out.correlations[0].p_value < 0.001);
}

#[test]
fn noisy_linear_trend_is_detected() {
    let mut rng = StdRng::seed_from_u64(7);
    let base_ts = 1_700_000_000_000i64 - 200 * MS_PER_DAY;
    let pts: Vec<TimeSeriesPoint> = (0..200).map(|i| TimeSeriesPoint {
        ts: base_ts + i as i64 * MS_PER_DAY,
        value: 0.3 * i as f64 + 10.0 + rng.gen_range(-2.0..2.0),
    }).collect();
    let input = AnalysisInput {
        series: vec![MetricSeries { metric: "weight".into(), points: pts }],
        window_days: 365,
        now_ms: Some(1_700_000_000_000),
    };
    let j = serde_json::to_string(&input).unwrap();
    let out: AnalysisOutput = serde_json::from_str(&run_analysis(&j).unwrap()).unwrap();
    assert_eq!(out.trends.len(), 1);
    let t = &out.trends[0];
    assert!((t.slope_per_day - 0.3).abs() < 0.05, "slope was {}", t.slope_per_day);
    assert!(t.r_squared > 0.9);
    assert!(t.mann_kendall_z > 1.96);
}

#[test]
fn all_constant_series_is_handled() {
    let base_ts = 1_700_000_000_000i64 - 60 * MS_PER_DAY;
    let pts: Vec<TimeSeriesPoint> = (0..60).map(|i| TimeSeriesPoint {
        ts: base_ts + i as i64 * MS_PER_DAY, value: 42.0,
    }).collect();
    let input = AnalysisInput {
        series: vec![MetricSeries { metric: "flat".into(), points: pts }],
        window_days: 365,
        now_ms: Some(1_700_000_000_000),
    };
    let j = serde_json::to_string(&input).unwrap();
    let out: AnalysisOutput = serde_json::from_str(&run_analysis(&j).unwrap()).unwrap();
    assert_eq!(out.trends.len(), 1);
    assert!(out.trends[0].slope_per_day.abs() < 1e-9);
    assert!(out.anomalies.is_empty());
    assert_eq!(out.summary_stats[0].stddev, 0.0);
}

#[test]
fn empty_input_returns_empty_shell() {
    let input = AnalysisInput { series: vec![], window_days: 365, now_ms: Some(0) };
    let j = serde_json::to_string(&input).unwrap();
    let out: AnalysisOutput = serde_json::from_str(&run_analysis(&j).unwrap()).unwrap();
    assert!(out.correlations.is_empty());
    assert!(out.trends.is_empty());
    assert!(out.anomalies.is_empty());
    assert!(out.summary_stats.is_empty());
}

#[test]
fn spike_is_flagged_as_anomaly() {
    let base_ts = 1_700_000_000_000i64 - 90 * MS_PER_DAY;
    let mut pts: Vec<TimeSeriesPoint> = (0..90).map(|i| TimeSeriesPoint {
        ts: base_ts + i as i64 * MS_PER_DAY,
        value: 50.0 + ((i as f64) * 0.1).sin(),
    }).collect();
    pts[80].value = 500.0; // obvious spike
    let input = AnalysisInput {
        series: vec![MetricSeries { metric: "hr".into(), points: pts }],
        window_days: 365,
        now_ms: Some(1_700_000_000_000),
    };
    let j = serde_json::to_string(&input).unwrap();
    let out: AnalysisOutput = serde_json::from_str(&run_analysis(&j).unwrap()).unwrap();
    assert!(out.anomalies.iter().any(|a| (a.value - 500.0).abs() < 1e-9));
}
