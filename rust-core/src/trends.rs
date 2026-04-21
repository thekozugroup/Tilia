//! Trend detection: linear regression with CI, Mann-Kendall, weekly seasonality.

use crate::model::{MetricSeries, Trend};
use crate::window::{weekday_index, MS_PER_DAY};
use statrs::distribution::{ContinuousCDF, Normal, StudentsT};

fn linreg(x: &[f64], y: &[f64]) -> (f64, f64, f64, f64, f64) {
    // returns (slope, intercept, r2, slope_ci_low, slope_ci_high)
    let n = x.len();
    if n < 3 { return (0.0, y.first().copied().unwrap_or(0.0), 0.0, 0.0, 0.0); }
    let nx = n as f64;
    let mx = x.iter().sum::<f64>() / nx;
    let my = y.iter().sum::<f64>() / nx;
    let mut sxx = 0.0;
    let mut sxy = 0.0;
    let mut syy = 0.0;
    for i in 0..n {
        let dx = x[i] - mx;
        let dy = y[i] - my;
        sxx += dx * dx;
        sxy += dx * dy;
        syy += dy * dy;
    }
    if sxx < 1e-12 {
        return (0.0, my, 0.0, 0.0, 0.0);
    }
    let slope = sxy / sxx;
    let intercept = my - slope * mx;
    let ss_res: f64 = (0..n).map(|i| {
        let pred = intercept + slope * x[i];
        (y[i] - pred).powi(2)
    }).sum();
    let r2 = if syy < 1e-12 { 0.0 } else { 1.0 - ss_res / syy };

    // SE(slope) with (n-2) df.
    let dof = (n - 2) as f64;
    let se = (ss_res / dof / sxx).sqrt();
    // two-sided 95% CI
    let t = StudentsT::new(0.0, 1.0, dof).unwrap();
    let crit = t.inverse_cdf(0.975);
    let lo = slope - crit * se;
    let hi = slope + crit * se;
    (slope, intercept, r2.clamp(0.0, 1.0), lo, hi)
}

/// Classic Mann-Kendall test. Returns (Z, two-sided p).
fn mann_kendall(y: &[f64]) -> (f64, f64) {
    let n = y.len();
    if n < 4 { return (0.0, 1.0); }
    let mut s: i64 = 0;
    for i in 0..n - 1 {
        for j in i + 1..n {
            if y[j] > y[i] { s += 1; }
            else if y[j] < y[i] { s -= 1; }
        }
    }
    let nf = n as f64;
    // Simple variance (ignores ties; ties are rare on continuous metrics).
    let var = nf * (nf - 1.0) * (2.0 * nf + 5.0) / 18.0;
    let z = if s > 0 {
        (s as f64 - 1.0) / var.sqrt()
    } else if s < 0 {
        (s as f64 + 1.0) / var.sqrt()
    } else { 0.0 };
    let nd = Normal::new(0.0, 1.0).unwrap();
    let p = 2.0 * (1.0 - nd.cdf(z.abs()));
    (z, p)
}

/// Weekly seasonal component: mean deviation from overall mean, per weekday.
/// Output length is always 7 (Mon..Sun).
fn weekly_seasonality(series: &MetricSeries) -> Vec<f64> {
    if series.points.is_empty() { return vec![0.0; 7]; }
    let overall = series.points.iter().map(|p| p.value).sum::<f64>()
        / series.points.len() as f64;
    let mut sums = [0.0f64; 7];
    let mut counts = [0usize; 7];
    for p in &series.points {
        let w = weekday_index(p.ts);
        sums[w] += p.value - overall;
        counts[w] += 1;
    }
    (0..7).map(|i| if counts[i] == 0 { 0.0 } else { sums[i] / counts[i] as f64 }).collect()
}

pub fn compute_trend(series: &MetricSeries) -> Trend {
    if series.points.is_empty() {
        return Trend {
            metric: series.metric.clone(),
            slope_per_day: 0.0, intercept: 0.0,
            slope_ci_low: 0.0, slope_ci_high: 0.0,
            r_squared: 0.0,
            mann_kendall_z: 0.0, mann_kendall_p: 1.0,
            weekly_seasonality: vec![0.0; 7],
        };
    }
    // Use days since first point as the x axis; keeps slope in "per day" units.
    let t0 = series.points[0].ts;
    let xs: Vec<f64> = series.points.iter()
        .map(|p| (p.ts - t0) as f64 / MS_PER_DAY as f64).collect();
    let ys: Vec<f64> = series.points.iter().map(|p| p.value).collect();
    let (slope, intercept, r2, lo, hi) = linreg(&xs, &ys);
    let (z, p) = mann_kendall(&ys);
    Trend {
        metric: series.metric.clone(),
        slope_per_day: slope,
        intercept,
        slope_ci_low: lo,
        slope_ci_high: hi,
        r_squared: r2,
        mann_kendall_z: z,
        mann_kendall_p: p,
        weekly_seasonality: weekly_seasonality(series),
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::model::TimeSeriesPoint;

    fn mk(vs: &[f64]) -> MetricSeries {
        MetricSeries {
            metric: "m".into(),
            points: vs.iter().enumerate().map(|(i, &v)| TimeSeriesPoint {
                ts: i as i64 * MS_PER_DAY, value: v,
            }).collect(),
        }
    }

    #[test]
    fn linear_increasing_detected() {
        let vs: Vec<f64> = (0..60).map(|i| 0.5 * i as f64 + 10.0).collect();
        let t = compute_trend(&mk(&vs));
        assert!((t.slope_per_day - 0.5).abs() < 1e-6);
        assert!(t.r_squared > 0.999);
        assert!(t.mann_kendall_z > 1.96);
    }

    #[test]
    fn constant_has_zero_slope() {
        let t = compute_trend(&mk(&vec![3.0; 30]));
        assert!(t.slope_per_day.abs() < 1e-9);
        assert!(t.mann_kendall_z.abs() < 1e-9);
    }

    #[test]
    fn seasonality_length_is_seven() {
        let t = compute_trend(&mk(&vec![1.0; 30]));
        assert_eq!(t.weekly_seasonality.len(), 7);
    }
}
