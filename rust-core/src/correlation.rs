//! Pairwise correlation between metrics, parallelised across pairs.
//!
//! Implements:
//!  - Pearson r on aligned daily observations
//!  - Spearman rank correlation (average ranks for ties)
//!  - Time-lagged Pearson across lags in `[-LAG_DAYS, +LAG_DAYS]`
//!  - Two-sided p-value via Fisher z-transform
//!
//! Rayon parallelises the outer pair iteration; individual pair math is
//! cheap but we get good core utilisation when the user has many metrics.

use crate::model::{Correlation, MetricSeries};
use crate::window::align_pair;
use rayon::prelude::*;
use statrs::distribution::{ContinuousCDF, Normal};

pub const LAG_DAYS: i32 = 7;
const MIN_N: usize = 10;

fn mean(v: &[f64]) -> f64 { v.iter().sum::<f64>() / v.len() as f64 }

fn pearson(x: &[f64], y: &[f64]) -> f64 {
    debug_assert_eq!(x.len(), y.len());
    let n = x.len();
    if n < 2 { return 0.0; }
    let mx = mean(x);
    let my = mean(y);
    let mut num = 0.0;
    let mut dx = 0.0;
    let mut dy = 0.0;
    for i in 0..n {
        let a = x[i] - mx;
        let b = y[i] - my;
        num += a * b;
        dx += a * a;
        dy += b * b;
    }
    let den = (dx * dy).sqrt();
    if den < 1e-12 { 0.0 } else { (num / den).clamp(-1.0, 1.0) }
}

/// Average ranks with tie correction.
fn rank(v: &[f64]) -> Vec<f64> {
    let n = v.len();
    let mut idx: Vec<usize> = (0..n).collect();
    idx.sort_by(|&i, &j| v[i].partial_cmp(&v[j]).unwrap_or(std::cmp::Ordering::Equal));
    let mut r = vec![0.0; n];
    let mut i = 0;
    while i < n {
        let mut j = i;
        while j + 1 < n && v[idx[j + 1]] == v[idx[i]] {
            j += 1;
        }
        // average rank for ties, 1-based
        let avg = ((i + j) as f64) / 2.0 + 1.0;
        for k in i..=j { r[idx[k]] = avg; }
        i = j + 1;
    }
    r
}

fn spearman(x: &[f64], y: &[f64]) -> f64 {
    let rx = rank(x);
    let ry = rank(y);
    pearson(&rx, &ry)
}

/// Fisher z-transform two-sided p-value for H0: rho = 0.
fn fisher_p_value(r: f64, n: usize) -> f64 {
    if n < 4 { return 1.0; }
    let r = r.clamp(-0.999_999, 0.999_999);
    let z = 0.5 * ((1.0 + r) / (1.0 - r)).ln() * ((n - 3) as f64).sqrt();
    let nd = Normal::new(0.0, 1.0).unwrap();
    2.0 * (1.0 - nd.cdf(z.abs()))
}

/// Lagged Pearson: positive lag means y is shifted forward (y lags x).
/// Returns (best_lag, best_r) over `[-LAG_DAYS, +LAG_DAYS]`.
fn best_lag(x: &[f64], y: &[f64]) -> (i32, f64) {
    let n = x.len() as i32;
    let mut best = (0i32, 0.0f64);
    for lag in -LAG_DAYS..=LAG_DAYS {
        let (xs, ys): (&[f64], &[f64]) = if lag >= 0 {
            let l = lag as usize;
            if n as usize <= l + MIN_N { continue; }
            (&x[..x.len() - l], &y[l..])
        } else {
            let l = (-lag) as usize;
            if n as usize <= l + MIN_N { continue; }
            (&x[l..], &y[..y.len() - l])
        };
        let r = pearson(xs, ys);
        if r.abs() > best.1.abs() { best = (lag, r); }
    }
    best
}

/// Compute all pairwise correlations. Pairs are `(i, j)` with `i < j`.
pub fn compute_all(series: &[MetricSeries]) -> Vec<Correlation> {
    let mut pairs = Vec::new();
    for i in 0..series.len() {
        for j in (i + 1)..series.len() {
            pairs.push((i, j));
        }
    }

    pairs
        .par_iter()
        .filter_map(|&(i, j)| {
            let a = &series[i];
            let b = &series[j];
            let (x, y, _) = align_pair(a, b);
            if x.len() < MIN_N { return None; }
            let p = pearson(&x, &y);
            let s = spearman(&x, &y);
            let (lag, lag_r) = best_lag(&x, &y);
            let pv = fisher_p_value(p, x.len());
            Some(Correlation {
                metric_a: a.metric.clone(),
                metric_b: b.metric.clone(),
                pearson: p,
                spearman: s,
                best_lag_days: lag,
                best_lag_corr: lag_r,
                p_value: pv,
                n: x.len(),
            })
        })
        .collect()
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::TimeSeriesPoint;

    fn daily(metric: &str, vs: &[f64]) -> MetricSeries {
        MetricSeries {
            metric: metric.into(),
            points: vs
                .iter()
                .enumerate()
                .map(|(i, &v)| TimeSeriesPoint { ts: i as i64 * 86_400_000, value: v })
                .collect(),
        }
    }

    #[test]
    fn perfect_positive_correlation() {
        let a = daily("a", &(0..50).map(|i| i as f64).collect::<Vec<_>>());
        let b = daily("b", &(0..50).map(|i| 2.0 * i as f64 + 3.0).collect::<Vec<_>>());
        let out = compute_all(&[a, b]);
        assert_eq!(out.len(), 1);
        assert!(out[0].pearson > 0.999);
        assert!(out[0].spearman > 0.999);
        assert!(out[0].p_value < 0.001);
    }

    #[test]
    fn lag_is_detected() {
        // b[t] = a[t-3]
        let a: Vec<f64> = (0..80).map(|i| (i as f64 * 0.2).sin()).collect();
        let mut b = vec![0.0; a.len()];
        for i in 3..a.len() { b[i] = a[i - 3]; }
        let sa = daily("a", &a);
        let sb = daily("b", &b);
        let out = compute_all(&[sa, sb]);
        assert_eq!(out.len(), 1);
        // Our best_lag is computed on pair (a, b) where positive lag means b follows a.
        // b[t] = a[t-3] means aligning y shifted forward by 3 -> lag = +3.
        assert_eq!(out[0].best_lag_days.abs(), 3);
    }

    #[test]
    fn constant_is_zero_not_nan() {
        let a = daily("a", &vec![5.0; 20]);
        let b = daily("b", &(0..20).map(|i| i as f64).collect::<Vec<_>>());
        let out = compute_all(&[a, b]);
        assert_eq!(out.len(), 1);
        assert!(out[0].pearson.is_finite());
        assert!((out[0].pearson).abs() < 1e-9);
    }

    #[test]
    fn rank_ties_average() {
        let r = rank(&[1.0, 2.0, 2.0, 3.0]);
        assert!((r[1] - 2.5).abs() < 1e-9);
        assert!((r[2] - 2.5).abs() < 1e-9);
    }
}
