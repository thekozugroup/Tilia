//! Per-metric descriptive statistics and calendar aggregates.

use crate::model::{MetricSeries, Stats};
use crate::window::{missing_day_ratio, MS_PER_DAY};
use chrono::{DateTime, Datelike, TimeZone, Utc};

fn percentile(sorted: &[f64], p: f64) -> f64 {
    if sorted.is_empty() { return f64::NAN; }
    if sorted.len() == 1 { return sorted[0]; }
    let rank = p * (sorted.len() - 1) as f64;
    let lo = rank.floor() as usize;
    let hi = rank.ceil() as usize;
    let frac = rank - lo as f64;
    sorted[lo] + (sorted[hi] - sorted[lo]) * frac
}

fn median_sorted(s: &[f64]) -> f64 {
    if s.is_empty() { return f64::NAN; }
    let n = s.len();
    if n % 2 == 1 { s[n / 2] } else { 0.5 * (s[n / 2 - 1] + s[n / 2]) }
}

/// Start-of-ISO-week (Monday 00:00 UTC) containing `ts`.
fn week_start_ms(ts: i64) -> i64 {
    let dt: DateTime<Utc> = Utc.timestamp_millis_opt(ts).single().unwrap_or_else(Utc::now);
    let wd = dt.weekday().num_days_from_monday() as i64;
    let day = ts.div_euclid(MS_PER_DAY) * MS_PER_DAY;
    day - wd * MS_PER_DAY
}

/// Start of the calendar month containing `ts` (UTC).
fn month_start_ms(ts: i64) -> i64 {
    let dt: DateTime<Utc> = Utc.timestamp_millis_opt(ts).single().unwrap_or_else(Utc::now);
    let first = Utc.with_ymd_and_hms(dt.year(), dt.month(), 1, 0, 0, 0).single();
    first.map(|d| d.timestamp_millis()).unwrap_or(ts)
}

fn bucket_means<F: Fn(i64) -> i64>(points: &[(i64, f64)], key: F) -> Vec<(i64, f64)> {
    use std::collections::BTreeMap;
    let mut m: BTreeMap<i64, (f64, usize)> = BTreeMap::new();
    for &(ts, v) in points {
        let e = m.entry(key(ts)).or_insert((0.0, 0));
        e.0 += v;
        e.1 += 1;
    }
    m.into_iter().map(|(k, (s, n))| (k, s / n as f64)).collect()
}

pub fn compute_stats(series: &MetricSeries, window_days: u32) -> Stats {
    let n = series.points.len();
    if n == 0 {
        return Stats {
            metric: series.metric.clone(),
            count: 0,
            mean: 0.0, median: 0.0, stddev: 0.0,
            min: 0.0, max: 0.0, p25: 0.0, p75: 0.0, p95: 0.0,
            missing_day_ratio: 1.0,
            weekly_means: vec![],
            monthly_means: vec![],
        };
    }

    let mut vs: Vec<f64> = series.points.iter().map(|p| p.value).collect();
    vs.sort_by(|a, b| a.partial_cmp(b).unwrap_or(std::cmp::Ordering::Equal));

    let mean = vs.iter().sum::<f64>() / n as f64;
    let var = if n > 1 {
        vs.iter().map(|v| (v - mean).powi(2)).sum::<f64>() / (n - 1) as f64
    } else { 0.0 };
    let stddev = var.sqrt();

    let pairs: Vec<(i64, f64)> = series.points.iter().map(|p| (p.ts, p.value)).collect();

    Stats {
        metric: series.metric.clone(),
        count: n,
        mean,
        median: median_sorted(&vs),
        stddev,
        min: *vs.first().unwrap(),
        max: *vs.last().unwrap(),
        p25: percentile(&vs, 0.25),
        p75: percentile(&vs, 0.75),
        p95: percentile(&vs, 0.95),
        missing_day_ratio: missing_day_ratio(series, window_days),
        weekly_means: bucket_means(&pairs, week_start_ms),
        monthly_means: bucket_means(&pairs, month_start_ms),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::TimeSeriesPoint;

    fn mk(vs: &[(i64, f64)]) -> MetricSeries {
        MetricSeries {
            metric: "m".into(),
            points: vs.iter().map(|&(t, v)| TimeSeriesPoint { ts: t, value: v }).collect(),
        }
    }

    #[test]
    fn empty_series_is_safe() {
        let s = mk(&[]);
        let st = compute_stats(&s, 365);
        assert_eq!(st.count, 0);
        assert!((st.missing_day_ratio - 1.0).abs() < 1e-9);
    }

    #[test]
    fn constant_series_has_zero_stddev() {
        let s = mk(&[(1, 5.0), (2, 5.0), (3, 5.0)]);
        let st = compute_stats(&s, 30);
        assert!((st.stddev).abs() < 1e-12);
        assert!((st.mean - 5.0).abs() < 1e-12);
        assert!((st.median - 5.0).abs() < 1e-12);
    }

    #[test]
    fn percentiles_monotone() {
        let s = mk(&[(1, 1.0), (2, 2.0), (3, 3.0), (4, 4.0), (5, 5.0)]);
        let st = compute_stats(&s, 30);
        assert!(st.p25 <= st.p75);
        assert!(st.p75 <= st.p95);
    }
}
