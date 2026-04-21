//! JNI glue.
//!
//! All heavy lifting happens in `run_analysis`; the JNI entry point in `lib.rs`
//! is a thin wrapper that handles string conversion and panic catching.

use crate::anomaly;
use crate::correlation;
use crate::model::{AnalysisInput, AnalysisOutput};
use crate::stats;
use crate::trends;
use crate::window::{filter_window, moving_average};
use anyhow::{Context, Result};
use rayon::prelude::*;
use std::collections::HashMap;

/// Core entry point, callable from Rust tests and from the JNI layer.
pub fn run_analysis(input_json: &str) -> Result<String> {
    let input: AnalysisInput = serde_json::from_str(input_json)
        .context("failed to parse AnalysisInput JSON")?;

    let window_days = input.window_days.max(1);
    let now_ms = input.now_ms.unwrap_or_else(|| {
        chrono::Utc::now().timestamp_millis()
    });

    // Step 1: normalise every series to the same daily grid inside the window.
    // Parallel because each series can be large.
    let normalised: Vec<_> = input.series.par_iter()
        .map(|s| filter_window(s, now_ms, window_days))
        .filter(|s| !s.points.is_empty())
        .collect();

    if normalised.is_empty() {
        let out = AnalysisOutput {
            correlations: vec![],
            trends: vec![],
            anomalies: vec![],
            summary_stats: vec![],
            moving_averages: HashMap::new(),
            generated_at: now_ms,
            window_days,
        };
        return Ok(serde_json::to_string(&out)?);
    }

    // Step 2: run the four independent analyses in parallel. Each is itself
    // parallel over series/pairs, so we just join the top-level jobs.
    let (correlations, (trends_vec, (anomalies, (summary_stats, moving_averages)))) =
        rayon::join(
            || correlation::compute_all(&normalised),
            || rayon::join(
                || normalised.par_iter().map(trends::compute_trend).collect::<Vec<_>>(),
                || rayon::join(
                    || normalised.par_iter()
                        .flat_map_iter(|s| anomaly::detect_all(s))
                        .collect::<Vec<_>>(),
                    || rayon::join(
                        || normalised.par_iter()
                            .map(|s| stats::compute_stats(s, window_days))
                            .collect::<Vec<_>>(),
                        || {
                            let mut m = HashMap::new();
                            let pairs: Vec<_> = normalised.par_iter()
                                .map(|s| (s.metric.clone(), moving_average(s, 7)))
                                .collect();
                            for (k, v) in pairs { m.insert(k, v); }
                            m
                        },
                    ),
                ),
            ),
        );

    let out = AnalysisOutput {
        correlations,
        trends: trends_vec,
        anomalies,
        summary_stats,
        moving_averages,
        generated_at: now_ms,
        window_days,
    };
    Ok(serde_json::to_string(&out)?)
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::{MetricSeries, TimeSeriesPoint};
    use crate::window::MS_PER_DAY;

    #[test]
    fn empty_input_returns_empty_output() {
        let input = AnalysisInput {
            series: vec![],
            window_days: 365,
            now_ms: Some(1_700_000_000_000),
        };
        let j = serde_json::to_string(&input).unwrap();
        let out = run_analysis(&j).unwrap();
        let parsed: AnalysisOutput = serde_json::from_str(&out).unwrap();
        assert!(parsed.correlations.is_empty());
        assert!(parsed.trends.is_empty());
        assert_eq!(parsed.window_days, 365);
    }

    #[test]
    fn malformed_json_errors() {
        assert!(run_analysis("{not json").is_err());
    }

    #[test]
    fn smoke_two_series() {
        let now = 1_700_000_000_000i64;
        let mut a = Vec::new();
        let mut b = Vec::new();
        for i in 0..60 {
            let ts = now - (60 - i) as i64 * MS_PER_DAY;
            a.push(TimeSeriesPoint { ts, value: i as f64 });
            b.push(TimeSeriesPoint { ts, value: 2.0 * i as f64 + 1.0 });
        }
        let input = AnalysisInput {
            series: vec![
                MetricSeries { metric: "x".into(), points: a },
                MetricSeries { metric: "y".into(), points: b },
            ],
            window_days: 365,
            now_ms: Some(now),
        };
        let out: AnalysisOutput =
            serde_json::from_str(&run_analysis(&serde_json::to_string(&input).unwrap()).unwrap())
                .unwrap();
        assert_eq!(out.correlations.len(), 1);
        assert!(out.correlations[0].pearson > 0.99);
        assert_eq!(out.trends.len(), 2);
        assert!(out.moving_averages.contains_key("x"));
    }
}
