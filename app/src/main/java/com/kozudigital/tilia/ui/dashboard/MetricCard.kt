package com.kozudigital.tilia.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kozudigital.tilia.domain.model.MetricSnapshot
import com.kozudigital.tilia.ui.theme.FitbitPalette
import java.time.DayOfWeek
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * Canonical Fitbit-parity card height. Applied by the dashboard grid so every
 * 2-column tile has identical width AND height regardless of value string
 * length, sparkline density, or chip copy.
 */
val MetricCardUniformHeight = 220.dp

/**
 * Fitbit-redesign-inspired metric card. Layout mirrors the Health tab:
 *   • Small title (metric name, sentence case)
 *   • Large value + unit on one line
 *   • Mini line+dot chart with weekday or hour axis labels
 *   • Pill-style status chip ("In range", "+6% vs 28d", etc.)
 */
@Composable
fun MetricCard(
    snapshot: MetricSnapshot,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val delta = snapshot.vsAverage
    // Accent colour comes from the Fitbit-style per-metric palette so each tile
    // reads at a glance (steps green, sleep purple, HR pink, …) — the old
    // "primary vs tertiary on delta sign" didn't differentiate by metric.
    val metricAccent = FitbitPalette.accentFor(snapshot.metric)
    val accent by animateColorAsState(
        targetValue = metricAccent,
        label = "accent"
    )

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 0.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .fillMaxWidth()
                .fillMaxHeight(),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text(
                    text = snapshot.label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = snapshot.formatted,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(
                        text = snapshot.unit,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp),
                        maxLines = 1,
                        softWrap = false,
                    )
                }
            }
            // Graph panel — Fitbit's card shows a vertical range bar per day
            // (min→max) with the daily-average dot sitting inside it, joined
            // by a thin line. The subtle accent tint behind the bars is NOT
            // a solid fill — it's the range bars themselves (plus a faint
            // grid alpha). For SUM/LATEST metrics (no meaningful range) we
            // fall back to plain line+dots inside a soft accent panel.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.06f))
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                FitbitSparkline(
                    values = snapshot.sparkline,
                    lows = snapshot.dailyLow,
                    highs = snapshot.dailyHigh,
                    color = accent,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                )
                Spacer(Modifier.height(4.dp))
                WeekAxisLabels(snapshot.sparkline.size)
            }
            StatusChip(delta = delta, accent = accent)
        }
    }
}

@Composable
private fun StatusChip(delta: Double?, accent: Color) {
    val label = when {
        delta == null -> "No baseline"
        delta >= 0.03 -> "+${(delta * 100).roundToInt()}% vs 28d"
        delta <= -0.03 -> "${(delta * 100).roundToInt()}% vs 28d"
        else -> "In range"
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(accent.copy(alpha = 0.18f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            color = accent,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun WeekAxisLabels(count: Int) {
    if (count < 2) return
    // Build labels that align to the last N days, with today on the right.
    val today = LocalDate.now()
    val labels = (count - 1 downTo 0).map { offset ->
        val d = today.minusDays(offset.toLong())
        when (d.dayOfWeek) {
            DayOfWeek.MONDAY -> "M"
            DayOfWeek.TUESDAY -> "T"
            DayOfWeek.WEDNESDAY -> "W"
            DayOfWeek.THURSDAY -> "T"
            DayOfWeek.FRIDAY -> "F"
            DayOfWeek.SATURDAY -> "S"
            DayOfWeek.SUNDAY -> "S"
        }
    }
    // Downsample to 7 labels max for readability
    val displayed = if (labels.size > 7) {
        val step = labels.size.toFloat() / 7f
        (0 until 7).map { idx -> labels[(idx * step).toInt()] }
    } else labels

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        displayed.forEach { l ->
            Text(
                text = l,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}

/**
 * Fitbit-parity sparkline. Two modes:
 *
 *   • Range mode — when [lows] and [highs] are provided (AVG metrics like HR,
 *     HRV, SpO₂). Draws a vertical rounded bar per day showing min→max, with
 *     the daily-average dot inside the bar and a connecting line through the
 *     dots. This is the exact idiom used on the Fitbit Health tiles for
 *     "Heart rate range", "Breathing rate", "SpO₂", etc.
 *
 *   • Line mode — fallback when min/max aren't meaningful (SUM/LATEST
 *     metrics: steps, calories, weight). 2px line, filled dots, no bars.
 */
@Composable
fun FitbitSparkline(
    values: List<Double>,
    color: Color,
    modifier: Modifier = Modifier,
    lows: List<Double>? = null,
    highs: List<Double>? = null,
    contentDescription: String? = null,
) {
    val trendDesc = contentDescription ?: run {
        if (values.size < 2) "No trend data"
        else {
            val first = values.first()
            val last = values.last()
            val pct = if (first != 0.0) ((last - first) / first * 100).toInt() else 0
            val dir = when {
                pct > 3 -> "trending up $pct percent"
                pct < -3 -> "trending down ${-pct} percent"
                else -> "stable"
            }
            "Sparkline, ${values.size} points, $dir"
        }
    }
    val hasRanges = lows != null && highs != null &&
        lows.size == values.size && highs.size == values.size &&
        // Guard against all-zero low/high arrays (no real min/max data yet).
        highs.zip(lows).any { (h, l) -> h - l > 1e-9 }

    Canvas(modifier = modifier.semantics { this.contentDescription = trendDesc }) {
        if (values.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        // Compute domain from ALL of min/avg/max so bars + dots share a scale.
        val domainMin = if (hasRanges) {
            minOf(values.min(), lows!!.min())
        } else values.min()
        val domainMax = if (hasRanges) {
            maxOf(values.max(), highs!!.max())
        } else values.max()
        val range = (domainMax - domainMin).takeIf { it > 1e-9 } ?: 1.0
        val n = values.size
        val step = w / (n - 1).toFloat()
        // Leave headroom top + bottom so bars/dots don't clip against panel.
        val insetTop = 5f
        val insetBot = 5f
        val plotH = h - insetTop - insetBot

        fun yFor(value: Double): Float {
            val norm = ((value - domainMin) / range).toFloat().coerceIn(0f, 1f)
            return h - insetBot - norm * plotH
        }

        // Bar width: wide enough to read as a "range" block, narrow enough
        // to leave air between days. Fitbit uses ~35% of the per-bucket slot.
        if (hasRanges) {
            val barW = (step * 0.35f).coerceAtLeast(3f)
            values.indices.forEach { i ->
                val cx = i * step
                val lo = lows!![i]
                val hi = highs!![i]
                if (hi - lo > 1e-9) {
                    val top = yFor(hi)
                    val bot = yFor(lo)
                    drawRoundRect(
                        color = color.copy(alpha = 0.35f),
                        topLeft = Offset(cx - barW / 2f, top),
                        size = androidx.compose.ui.geometry.Size(barW, (bot - top).coerceAtLeast(2f)),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(barW / 2f, barW / 2f),
                    )
                }
            }
        }

        // Line + dots for daily-average values.
        val linePath = Path()
        val points = values.mapIndexed { i, v -> Offset(i * step, yFor(v)) }
        points.forEachIndexed { i, p ->
            if (i == 0) linePath.moveTo(p.x, p.y) else linePath.lineTo(p.x, p.y)
        }
        drawPath(path = linePath, color = color, style = Stroke(width = 2.5f))
        points.forEach { p -> drawCircle(color = color, radius = 3.5f, center = p) }
    }
}

// Legacy alias kept for any remaining callers
@Composable
fun Sparkline(
    values: List<Double>,
    color: Color,
    modifier: Modifier = Modifier,
) = FitbitSparkline(values, color, modifier)
