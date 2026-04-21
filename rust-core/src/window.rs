//! Moving-window helpers: filter a raw series to the last N days and fill gaps.
//!
//! The analysis modules downstream expect series that are:
//!  - sorted ascending by timestamp,
//!  - deduplicated per-day (multiple readings on the same day are averaged),
//!  - aligned to a common daily grid.
//!
//! This module is the single source of truth for that normalization.

use crate::model::{MetricSeries, TimeSeriesPoint};
use chrono::{DateTime, Datelike, TimeZone, Utc};
use std::collections::BTreeMap;

pub const MS_PER_DAY: i64 = 86_400_000;

/// Truncate a millisecond timestamp to the start of its UTC day.
#[inline]
pub fn floor_to_day_ms(ts_ms: i64) -> i64 {
    // Integer floor that is correct for negative timestamps too.
    let d = ts_ms.div_euclid(MS_PER_DAY);
    d * MS_PER_DAY
}

/// Return the ISO week-day index (0 = Monday, 6 = Sunday) of the given ms.
pub fn weekday_index(ts_ms: i64) -> usize {
    let dt: DateTime<Utc> = Utc.timestamp_millis_opt(ts_ms).single().unwrap_or_else(Utc::now);
    dt.weekday().num_days_from_monday() as usize
}

/// Filter a series to the last `window_days` relative to `now_ms` and
/// collapse duplicates to daily means. Output is sorted ascending.
///
/// Points with non-finite values are silently dropped.
pub fn filter_window(series: &MetricSeries, now_ms: i64, window_days: u32) -> MetricSeries {
    let start = now_ms - (window_days as i64) * MS_PER_DAY;
    let mut buckets: BTreeMap<i64, (f64, usize)> = BTreeMap::new();
    for p in &series.points {
        if !p.value.is_finite() { continue; }
        if p.ts < start || p.ts > now_ms { continue; }
        let day = floor_to_day_ms(p.ts);
        let e = buckets.entry(day).or_insert((0.0, 0));
        e.0 += p.value;
        e.1 += 1;
    }
    let points = buckets
        .into_iter()
        .map(|(ts, (sum, n))| TimeSeriesPoint { ts, value: sum / n as f64 })
        .collect();
    MetricSeries { metric: series.metric.clone(), points }
}

/// Align two daily series to their shared days. Returns `(xs, ys)` with equal length.
pub fn align_pair(a: &MetricSeries, b: &MetricSeries) -> (Vec<f64>, Vec<f64>, Vec<i64>) {
    let mut map: BTreeMap<i64, f64> = BTreeMap::new();
    for p in &a.points { map.insert(p.ts, p.value); }
    let mut xs = Vec::new();
    let mut ys = Vec::new();
    let mut ts = Vec::new();
    for p in &b.points {
        if let Some(&av) = map.get(&p.ts) {
            xs.push(av);
            ys.push(p.value);
            ts.push(p.ts);
        }
    }
    (xs, ys, ts)
}

/// Fraction of days in the window that have no observation.
pub fn missing_day_ratio(series: &MetricSeries, window_days: u32) -> f64 {
    if window_days == 0 { return 0.0; }
    let have = series.points.len() as f64;
    let want = window_days as f64;
    (1.0 - (have / want)).clamp(0.0, 1.0)
}

/// Compute centered/trailing simple moving average with window `win` days.
/// Returns empty if series shorter than `win`.
pub fn moving_average(series: &MetricSeries, win: usize) -> Vec<(i64, f64)> {
    if win == 0 || series.points.len() < win { return Vec::new(); }
    let mut out = Vec::with_capacity(series.points.len() - win + 1);
    let mut sum: f64 = series.points.iter().take(win).map(|p| p.value).sum();
    out.push((series.points[win - 1].ts, sum / win as f64));
    for i in win..series.points.len() {
        sum += series.points[i].value;
        sum -= series.points[i - win].value;
        out.push((series.points[i].ts, sum / win as f64));
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    fn mk(points: &[(i64, f64)]) -> MetricSeries {
        MetricSeries {
            metric: "m".into(),
            points: points.iter().map(|&(ts, v)| TimeSeriesPoint { ts, value: v }).collect(),
        }
    }

    #[test]
    fn floor_to_day_is_idempotent() {
        let t = 1_700_000_000_000i64;
        let f = floor_to_day_ms(t);
        assert_eq!(floor_to_day_ms(f), f);
        assert!(f <= t);
        assert!(t - f < MS_PER_DAY);
    }

    #[test]
    fn filter_window_averages_duplicates() {
        let day = floor_to_day_ms(1_700_000_000_000);
        let s = mk(&[(day + 100, 2.0), (day + 200, 4.0)]);
        let out = filter_window(&s, day + MS_PER_DAY, 30);
        assert_eq!(out.points.len(), 1);
        assert!((out.points[0].value - 3.0).abs() < 1e-9);
    }

    #[test]
    fn filter_window_drops_outside() {
        let now = 1_700_000_000_000;
        let old = now - 400 * MS_PER_DAY;
        let s = mk(&[(old, 1.0), (now - MS_PER_DAY, 2.0)]);
        let out = filter_window(&s, now, 365);
        assert_eq!(out.points.len(), 1);
    }

    #[test]
    fn moving_average_basic() {
        let s = mk(&[(1, 1.0), (2, 2.0), (3, 3.0), (4, 4.0)]);
        let m = moving_average(&s, 2);
        assert_eq!(m, vec![(2, 1.5), (3, 2.5), (4, 3.5)]);
    }

    #[test]
    fn missing_ratio_empty() {
        let s = mk(&[]);
        assert!((missing_day_ratio(&s, 365) - 1.0).abs() < 1e-9);
    }
}
