//! Anomaly detection: rolling z-score, IQR outliers, CUSUM change-point.

use crate::model::{Anomaly, MetricSeries};

const ROLL_WIN: usize = 30;
const Z_THRESHOLD: f64 = 3.0;
const IQR_K: f64 = 1.5;
const CUSUM_K: f64 = 0.5; // slack
const CUSUM_H: f64 = 5.0; // decision threshold

fn rolling_zscore(series: &MetricSeries) -> Vec<Anomaly> {
    let n = series.points.len();
    if n < ROLL_WIN + 1 { return Vec::new(); }
    let mut out = Vec::new();
    for i in ROLL_WIN..n {
        let w = &series.points[i - ROLL_WIN..i];
        let mean = w.iter().map(|p| p.value).sum::<f64>() / ROLL_WIN as f64;
        let var = w.iter().map(|p| (p.value - mean).powi(2)).sum::<f64>() / (ROLL_WIN - 1) as f64;
        let sd = var.sqrt();
        if sd < 1e-9 { continue; } // no variance, skip
        let z = (series.points[i].value - mean) / sd;
        if z.abs() >= Z_THRESHOLD {
            out.push(Anomaly {
                metric: series.metric.clone(),
                ts: series.points[i].ts,
                value: series.points[i].value,
                score: z,
                kind: "zscore".into(),
            });
        }
    }
    out
}

fn iqr_outliers(series: &MetricSeries) -> Vec<Anomaly> {
    let n = series.points.len();
    if n < 8 { return Vec::new(); }
    let mut vs: Vec<f64> = series.points.iter().map(|p| p.value).collect();
    vs.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));
    let q1 = vs[n / 4];
    let q3 = vs[(3 * n) / 4];
    let iqr = q3 - q1;
    if iqr < 1e-12 { return Vec::new(); }
    let lo = q1 - IQR_K * iqr;
    let hi = q3 + IQR_K * iqr;
    series.points.iter()
        .filter(|p| p.value < lo || p.value > hi)
        .map(|p| Anomaly {
            metric: series.metric.clone(),
            ts: p.ts,
            value: p.value,
            score: if p.value > hi { (p.value - hi) / iqr } else { (lo - p.value) / iqr },
            kind: "iqr".into(),
        })
        .collect()
}

/// Two-sided CUSUM on the standardised series. Reports the timestamp at which
/// either the positive or negative cumulative sum first exceeds `CUSUM_H`.
fn cusum_changepoints(series: &MetricSeries) -> Vec<Anomaly> {
    let n = series.points.len();
    if n < 20 { return Vec::new(); }
    let mean = series.points.iter().map(|p| p.value).sum::<f64>() / n as f64;
    let var = series.points.iter().map(|p| (p.value - mean).powi(2)).sum::<f64>() / (n - 1) as f64;
    let sd = var.sqrt();
    if sd < 1e-9 { return Vec::new(); }

    let mut pos = 0.0f64;
    let mut neg = 0.0f64;
    let mut out = Vec::new();
    for p in &series.points {
        let z = (p.value - mean) / sd;
        pos = (pos + z - CUSUM_K).max(0.0);
        neg = (neg - z - CUSUM_K).max(0.0);
        if pos > CUSUM_H {
            out.push(Anomaly {
                metric: series.metric.clone(),
                ts: p.ts, value: p.value,
                score: pos, kind: "changepoint".into(),
            });
            pos = 0.0;
        }
        if neg > CUSUM_H {
            out.push(Anomaly {
                metric: series.metric.clone(),
                ts: p.ts, value: p.value,
                score: -neg, kind: "changepoint".into(),
            });
            neg = 0.0;
        }
    }
    out
}

pub fn detect_all(series: &MetricSeries) -> Vec<Anomaly> {
    let mut out = rolling_zscore(series);
    out.extend(iqr_outliers(series));
    out.extend(cusum_changepoints(series));
    out
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::TimeSeriesPoint;

    fn mk(vs: &[f64]) -> MetricSeries {
        MetricSeries {
            metric: "m".into(),
            points: vs.iter().enumerate().map(|(i, &v)| TimeSeriesPoint {
                ts: i as i64, value: v,
            }).collect(),
        }
    }

    #[test]
    fn zscore_flags_big_spike() {
        let mut vs = vec![1.0; 60];
        // Introduce variance so stddev is non-trivial; spike well beyond noise.
        for i in 0..60 { vs[i] = 1.0 + ((i % 7) as f64) * 0.01; }
        vs[55] = 50.0;
        let an = detect_all(&mk(&vs));
        assert!(an.iter().any(|a| a.kind == "zscore" && (a.value - 50.0).abs() < 1e-9));
    }

    #[test]
    fn constant_series_no_anomalies() {
        let an = detect_all(&mk(&vec![7.0; 100]));
        assert!(an.is_empty());
    }

    #[test]
    fn changepoint_on_step() {
        let mut vs: Vec<f64> = (0..50).map(|i| (i as f64 * 0.05).sin()).collect();
        vs.extend((0..50).map(|i| 10.0 + (i as f64 * 0.05).sin()));
        let an = detect_all(&mk(&vs));
        assert!(an.iter().any(|a| a.kind == "changepoint"));
    }
}
