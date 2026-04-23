package com.kozudigital.tilia.ui.trends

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import com.kozudigital.tilia.data.health.HealthMetric
import com.kozudigital.tilia.domain.contract.MovingAverages
import com.kozudigital.tilia.domain.model.TrendDirection
import com.kozudigital.tilia.ui.common.PaionDestination
import com.kozudigital.tilia.ui.common.PaionScaffold
import com.kozudigital.tilia.ui.common.PaionTopBar
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun TrendsScreen(
    onNavigate: (PaionDestination) -> Unit,
    onOpenSettings: () -> Unit = {},
    viewModel: TrendsViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsState()

    PaionScaffold(
        currentRoute = PaionDestination.Trends.route,
        onNavigate = onNavigate,
        topBar = {
            PaionTopBar(onOpenSettings = onOpenSettings)
        },
    ) { pad ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
        ) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "LAST 365 DAYS",
                style = MaterialTheme.typography.labelMedium,
                letterSpacing = 2.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(4.dp))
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
                metric = state.selectedMetric,
                series = state.series,
                movingAverages = state.movingAverages,
                story = state.story,
            )

            Spacer(Modifier.height(16.dp))
            state.story?.let { story ->
                TrendStoryCard(metric = state.selectedMetric, story = story)
            }

            Spacer(Modifier.height(12.dp))
            state.story?.let { story ->
                StatStrip(metric = state.selectedMetric, story = story)
            }

            Spacer(Modifier.height(140.dp))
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

/**
 * Simplified Fitbit-parity series card. A single smooth primary line with a
 * subtle gradient fill, plus faint raw dots for context. No legend — the
 * colour system itself is the legend (accent = trend, muted = raw).
 */
@Composable
private fun SeriesCard(
    metric: HealthMetric,
    series: List<Pair<Long, Double>>,
    movingAverages: MovingAverages,
    story: TrendStory?,
) {
    Surface(
        shape = RoundedCornerShape(32.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = metric.prettyLabel(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    // Unit hint next to label so users know what they're reading.
                    Text(
                        text = metric.unit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // Current value, right-aligned, big.
                story?.current?.let { latest ->
                    Text(
                        text = formatValue(latest),
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        fontSize = 34.sp,
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            SmoothedLineChart(
                raw = series.map { it.second },
                smoothed = movingAverages.ma7.map { it.second },
                baseline = story?.baseline,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
            )
            Spacer(Modifier.height(8.dp))
            // Date axis labels — start / mid / end.
            if (story?.startMs != null && story.endMs != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    AxisLabel(formatShortDate(story.startMs))
                    AxisLabel(formatShortDate((story.startMs + story.endMs) / 2))
                    AxisLabel(formatShortDate(story.endMs))
                }
            }
            // Legend — tell the user what the line, dots, and dashed baseline mean.
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                LegendDot(color = MaterialTheme.colorScheme.primary, label = "7-day avg")
                LegendDot(
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    label = "Daily",
                    filled = false,
                )
                if (story?.baseline != null) {
                    LegendDot(
                        color = MaterialTheme.colorScheme.secondary,
                        label = "28-day baseline",
                        dashed = true,
                    )
                }
            }
        }
    }
}

@Composable
private fun AxisLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontSize = 10.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun LegendDot(
    color: Color,
    label: String,
    filled: Boolean = true,
    dashed: Boolean = false,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(width = if (dashed) 18.dp else 10.dp, height = if (dashed) 2.dp else 10.dp)
                .clip(if (dashed) RoundedCornerShape(1.dp) else CircleShape)
                .background(if (filled) color else Color.Transparent),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d").withZone(ZoneId.systemDefault())
private fun formatShortDate(epochMs: Long): String =
    shortDateFormatter.format(Instant.ofEpochMilli(epochMs))

@Composable
private fun SmoothedLineChart(
    raw: List<Double>,
    smoothed: List<Double>,
    baseline: Double?,
    modifier: Modifier = Modifier,
) {
    val accent = MaterialTheme.colorScheme.primary
    val baselineColor = MaterialTheme.colorScheme.secondary
    val rawDot = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
    val fill = Brush.verticalGradient(
        listOf(accent.copy(alpha = 0.22f), accent.copy(alpha = 0f)),
    )

    val desc = remember(raw, smoothed) {
        if (raw.size < 2) "No data"
        else {
            val data = if (smoothed.size >= 2) smoothed else raw
            val first = data.first()
            val last = data.last()
            val pct = if (first != 0.0) ((last - first) / first * 100).toInt() else 0
            val dir = when {
                pct > 3 -> "up $pct percent"
                pct < -3 -> "down ${-pct} percent"
                else -> "flat"
            }
            "Line chart, ${raw.size} points, $dir"
        }
    }
    Canvas(modifier = modifier.semantics { contentDescription = desc }) {
        if (raw.size < 2) return@Canvas
        val data = if (smoothed.size >= 2) smoothed else raw
        val all = data + raw + listOfNotNull(baseline)
        val mn = all.min()
        val mx = all.max()
        val range = (mx - mn).takeIf { it > 1e-9 } ?: 1.0
        val w = size.width
        val h = size.height

        fun yFor(v: Double): Float {
            val norm = ((v - mn) / range).toFloat().coerceIn(0f, 1f)
            return h - norm * (h - 12f) - 6f
        }

        // Subtle raw dots behind the primary line.
        val rawStep = w / (raw.size - 1).toFloat()
        raw.forEachIndexed { i, v ->
            drawCircle(color = rawDot, radius = 1.5f, center = Offset(i * rawStep, yFor(v)))
        }

        // Dashed horizontal baseline (28-day avg) for reference.
        if (baseline != null) {
            val y = yFor(baseline)
            val dashWidth = 10f
            val gapWidth = 6f
            var x = 0f
            while (x < w) {
                drawLine(
                    color = baselineColor.copy(alpha = 0.7f),
                    start = Offset(x, y),
                    end = Offset((x + dashWidth).coerceAtMost(w), y),
                    strokeWidth = 2f,
                )
                x += dashWidth + gapWidth
            }
        }

        // Smoothed line + area fill.
        val step = w / (data.size - 1).toFloat()
        val linePath = Path()
        val fillPath = Path()
        data.forEachIndexed { i, v ->
            val x = i * step
            val y = yFor(v)
            if (i == 0) {
                linePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                linePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(fillPath, brush = fill)
        drawPath(linePath, color = accent, style = Stroke(width = 4f))
    }
}

/**
 * Single coherent trend narrative. Direction, pct-change, and confidence are
 * ALL derived from the same series in [TrendsViewModel.buildStory], so nothing
 * can contradict ("Trending down · +12%" was a prior bug — fixed).
 *
 * Copy is metric-aware: for WEIGHT/BODY_FAT/RESTING_HR a downward trend is
 * typically framed positively, while for STEPS/HRV/VO2_MAX an upward trend is
 * positive. The accent colour reflects that framing.
 */
@Composable
private fun TrendStoryCard(metric: HealthMetric, story: TrendStory) {
    val lowerIsBetter = metric in LowerIsBetterMetrics
    val (icon, color, headline) = when (story.direction) {
        TrendDirection.Up -> Triple(
            Icons.Rounded.ArrowUpward,
            if (lowerIsBetter) MaterialTheme.colorScheme.tertiary
            else MaterialTheme.colorScheme.primary,
            "Trending up",
        )
        TrendDirection.Down -> Triple(
            Icons.Rounded.ArrowDownward,
            if (lowerIsBetter) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.tertiary,
            "Trending down",
        )
        TrendDirection.Flat -> Triple(
            Icons.Rounded.DragHandle,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "Holding steady",
        )
    }

    val pct = story.pctChange
    val confidence = when (story.confidence) {
        TrendStory.Confidence.Strong -> "Strong signal"
        TrendStory.Confidence.Mild -> "Mild signal"
        TrendStory.Confidence.Noisy -> "Noisy data"
        TrendStory.Confidence.Insufficient -> "Not enough data yet"
    }
    val subtitle = when {
        pct == null -> confidence
        else -> {
            val sign = if (pct >= 0) "+" else ""
            "$sign$pct% change · $confidence"
        }
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = headline,
                    tint = color,
                    modifier = Modifier.size(28.dp),
                )
            }
            Spacer(Modifier.size(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = headline,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Metrics where lower values typically indicate better health. */
private val LowerIsBetterMetrics = setOf(
    HealthMetric.RESTING_HEART_RATE,
    HealthMetric.BODY_FAT,
    HealthMetric.BLOOD_PRESSURE_SYS,
    HealthMetric.BLOOD_PRESSURE_DIA,
)

/**
 * Four-up stat strip: current, 28-day baseline, best, worst. Gives the user
 * a concrete frame of reference — "my resting HR today is 58, baseline is 62,
 * my best week was 55" is far more actionable than a slope coefficient.
 */
@Composable
private fun StatStrip(metric: HealthMetric, story: TrendStory) {
    val items = listOfNotNull(
        story.current?.let { "Now" to formatValue(it) },
        story.baseline?.let { "28d avg" to formatValue(it) },
        story.best?.let { "Best" to formatValue(it) },
        story.worst?.let { "Low" to formatValue(it) },
    )
    if (items.isEmpty()) return
    Surface(
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            items.forEach { (label, value) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "$label · ${metric.unit}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private fun formatValue(v: Double): String =
    if (v % 1.0 == 0.0) v.toLong().toString() else "%.1f".format(v)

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
