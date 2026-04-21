package com.paion.health.ui.trends

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.paion.health.data.health.HealthMetric
import com.paion.health.domain.contract.MovingAverages
import com.paion.health.domain.model.LagCorrelation
import com.paion.health.domain.model.TrendDirection
import com.paion.health.domain.model.TrendSummary
import com.paion.health.ui.common.PaionDestination
import com.paion.health.ui.common.PaionScaffold
import kotlin.math.abs

@Composable
fun TrendsScreen(
    onNavigate: (PaionDestination) -> Unit,
    viewModel: TrendsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()

    PaionScaffold(
        currentRoute = PaionDestination.Trends.route,
        onNavigate = onNavigate,
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "365 days",
                style = MaterialTheme.typography.labelLarge,
                letterSpacing = 2.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Trends.",
                style = MaterialTheme.typography.displayLarge,
                fontWeight = FontWeight.Black,
                fontSize = 48.sp,
            )

            Spacer(Modifier.height(20.dp))
            MetricChipRow(
                metrics = state.availableMetrics,
                selected = state.selectedMetric,
                onSelect = viewModel::selectMetric,
            )

            Spacer(Modifier.height(20.dp))
            SeriesCard(
                title = state.selectedMetric.prettyLabel(),
                series = state.series,
                movingAverages = state.movingAverages,
            )

            Spacer(Modifier.height(16.dp))
            state.summary?.let { TrendSummaryCard(it) }

            Spacer(Modifier.height(16.dp))
            Text(
                text = "Correlations",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Warmer = positive, cooler = negative. Higher magnitude = stronger pairwise link.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            state.correlation?.let {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Box(modifier = Modifier.padding(16.dp)) {
                        CorrelationHeatmap(matrix = it)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            state.lag?.let { LagChartCard(it) }

            Spacer(Modifier.height(120.dp))
        }
    }
}

@Composable
private fun MetricChipRow(
    metrics: List<HealthMetric>,
    selected: HealthMetric,
    onSelect: (HealthMetric) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        metrics.forEach { m ->
            FilterChip(
                selected = m == selected,
                onClick = { onSelect(m) },
                label = { Text(m.prettyLabel(), fontWeight = FontWeight.SemiBold) },
                shape = RoundedCornerShape(20.dp),
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                ),
            )
        }
    }
}

@Composable
private fun SeriesCard(
    title: String,
    series: List<Pair<Long, Double>>,
    movingAverages: MovingAverages,
) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(12.dp))
            LineChart(
                series = series.map { it.second },
                ma7 = movingAverages.ma7.map { it.second },
                ma28 = movingAverages.ma28.map { it.second },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendDot(color = MaterialTheme.colorScheme.primary, label = "raw")
                LegendDot(color = MaterialTheme.colorScheme.tertiary, label = "7d avg")
                LegendDot(color = MaterialTheme.colorScheme.secondary, label = "28d avg")
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(color),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LineChart(
    series: List<Double>,
    ma7: List<Double>,
    ma28: List<Double>,
    modifier: Modifier = Modifier,
) {
    val rawColor = MaterialTheme.colorScheme.primary
    val ma7Color = MaterialTheme.colorScheme.tertiary
    val ma28Color = MaterialTheme.colorScheme.secondary
    val gridColor = MaterialTheme.colorScheme.outlineVariant

    Canvas(modifier = modifier) {
        if (series.size < 2) return@Canvas
        val all = series + ma7 + ma28
        val mn = all.min()
        val mx = all.max()
        val range = (mx - mn).takeIf { it > 1e-9 } ?: 1.0
        val w = size.width
        val h = size.height

        // Horizontal gridlines
        for (i in 0..4) {
            val y = h * (i / 4f)
            drawLine(
                color = gridColor.copy(alpha = 0.4f),
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1f,
            )
        }

        fun path(data: List<Double>): Path {
            val p = Path()
            val step = w / (data.size - 1).toFloat()
            data.forEachIndexed { i, v ->
                val x = i * step
                val norm = ((v - mn) / range).toFloat().coerceIn(0f, 1f)
                val y = h - norm * h
                if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
            }
            return p
        }

        drawPath(
            path = path(series),
            color = rawColor.copy(alpha = 0.5f),
            style = Stroke(width = 1.6f),
        )
        if (ma7.size >= 2) {
            drawPath(
                path = path(ma7),
                color = ma7Color,
                style = Stroke(width = 3f),
            )
        }
        if (ma28.size >= 2) {
            drawPath(
                path = path(ma28),
                color = ma28Color,
                style = Stroke(width = 3.5f),
            )
        }
    }
}

@Composable
private fun TrendSummaryCard(summary: TrendSummary) {
    val (icon, color, label) = when (summary.direction) {
        TrendDirection.Up -> Triple(
            Icons.Rounded.ArrowUpward,
            MaterialTheme.colorScheme.primary,
            "Trending up",
        )
        TrendDirection.Down -> Triple(
            Icons.Rounded.ArrowDownward,
            MaterialTheme.colorScheme.secondary,
            "Trending down",
        )
        TrendDirection.Flat -> Triple(
            Icons.Rounded.DragHandle,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Flat",
        )
    }
    val significant = summary.pValue < 0.05

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = color.copy(alpha = 0.18f),
                modifier = Modifier.size(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        tint = color,
                        modifier = Modifier.size(30.dp),
                    )
                }
            }
            Spacer(Modifier.size(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = buildString {
                        append("slope ")
                        append(String.format("%.3f", summary.slopePerDay))
                        append(" ${summary.unit}/day · ")
                        append(if (significant) "significant (p=${String.format("%.3f", summary.pValue)})"
                        else "not significant (p=${String.format("%.2f", summary.pValue)})")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun LagChartCard(lag: LagCorrelation) {
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Text(
                text = "${lag.sourceLabel} → ${lag.targetLabel}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "Cross-correlation by lag (days)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            LagBars(
                lags = lag.lags,
                values = lag.values,
                positive = MaterialTheme.colorScheme.primary,
                negative = MaterialTheme.colorScheme.secondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp),
            )
        }
    }
}

@Composable
private fun LagBars(
    lags: IntArray,
    values: DoubleArray,
    positive: Color,
    negative: Color,
    modifier: Modifier,
) {
    val axis = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier = modifier) {
        if (values.isEmpty()) return@Canvas
        val w = size.width
        val h = size.height
        val mid = h / 2f
        val max = values.maxOf { abs(it) }.takeIf { it > 1e-9 } ?: 1.0
        val barW = w / values.size - 3f
        drawLine(
            color = axis,
            start = Offset(0f, mid),
            end = Offset(w, mid),
            strokeWidth = 1f,
        )
        values.forEachIndexed { i, v ->
            val x = i * (barW + 3f)
            val norm = (v / max).toFloat()
            val len = abs(norm) * (h / 2f - 4f)
            val top = if (v >= 0) mid - len else mid
            val color = if (v >= 0) positive else negative
            drawRect(
                color = color,
                topLeft = Offset(x, top),
                size = androidx.compose.ui.geometry.Size(barW, len),
            )
        }
    }
}

fun HealthMetric.prettyLabel(): String = when (this) {
    HealthMetric.STEPS -> "Steps"
    HealthMetric.HEART_RATE -> "Heart rate"
    HealthMetric.RESTING_HEART_RATE -> "Resting HR"
    HealthMetric.HRV_RMSSD -> "HRV"
    HealthMetric.SLEEP_DURATION -> "Sleep"
    HealthMetric.SLEEP_STAGES -> "Sleep stages"
    HealthMetric.ACTIVE_CALORIES -> "Active kcal"
    HealthMetric.TOTAL_CALORIES -> "Total kcal"
    HealthMetric.EXERCISE_DURATION -> "Exercise"
    HealthMetric.WEIGHT -> "Weight"
    HealthMetric.BODY_FAT -> "Body fat"
    HealthMetric.LEAN_MASS -> "Lean mass"
    HealthMetric.HYDRATION -> "Hydration"
    HealthMetric.BLOOD_PRESSURE_SYS -> "BP sys"
    HealthMetric.BLOOD_PRESSURE_DIA -> "BP dia"
    HealthMetric.OXYGEN_SATURATION -> "SpO₂"
    HealthMetric.VO2_MAX -> "VO₂ max"
    HealthMetric.BODY_TEMP -> "Body temp"
    HealthMetric.RESPIRATORY_RATE -> "Resp rate"
    HealthMetric.DISTANCE -> "Distance"
}
