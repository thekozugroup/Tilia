package com.paion.health.ui.dashboard

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.TrendingDown
import androidx.compose.material.icons.rounded.TrendingFlat
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.paion.health.domain.model.MetricSnapshot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun MetricCard(
    snapshot: MetricSnapshot,
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    val delta = snapshot.vsAverage
    val accentUp = MaterialTheme.colorScheme.primary
    val accentDown = MaterialTheme.colorScheme.secondary
    val accent by animateColorAsState(
        targetValue = when {
            delta == null -> MaterialTheme.colorScheme.onSurfaceVariant
            delta >= 0 -> accentUp
            else -> accentDown
        },
        label = "accent"
    )

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.elevatedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .padding(16.dp)
                .fillMaxWidth(),
        ) {
            Text(
                text = snapshot.label.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                letterSpacing = 1.2.sp,
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = snapshot.formatted,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Black,
                    fontSize = 30.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    text = snapshot.unit,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Sparkline(
                values = snapshot.sparkline,
                color = accent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(40.dp),
            )
            Spacer(Modifier.height(10.dp))
            DeltaChip(delta = delta)
        }
    }
}

@Composable
private fun DeltaChip(delta: Double?) {
    val (icon, tint, label) = when {
        delta == null -> Triple(
            Icons.Rounded.TrendingFlat,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "no baseline",
        )
        delta >= 0.03 -> Triple(
            Icons.Rounded.TrendingUp,
            MaterialTheme.colorScheme.primary,
            "+${(delta * 100).roundToInt()}% vs 28d",
        )
        delta <= -0.03 -> Triple(
            Icons.Rounded.TrendingDown,
            MaterialTheme.colorScheme.secondary,
            "${(delta * 100).roundToInt()}% vs 28d",
        )
        else -> Triple(
            Icons.Rounded.TrendingFlat,
            MaterialTheme.colorScheme.onSurfaceVariant,
            "flat",
        )
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(tint.copy(alpha = 0.12f))
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(14.dp),
        )
        Text(
            text = label,
            color = tint,
            style = MaterialTheme.typography.labelMedium,
        )
    }
}

@Composable
fun Sparkline(
    values: List<Double>,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val lineColor = color
    val fillBrush = Brush.verticalGradient(
        listOf(color.copy(alpha = 0.28f), color.copy(alpha = 0f))
    )
    Canvas(modifier = modifier) {
        if (values.size < 2) return@Canvas
        val w = size.width
        val h = size.height
        val mn = values.min()
        val mx = values.max()
        val range = (mx - mn).takeIf { it > 1e-9 } ?: 1.0
        val step = w / (values.size - 1).toFloat()

        val linePath = Path()
        val fillPath = Path()
        values.forEachIndexed { i, v ->
            val x = i * step
            val norm = ((v - mn) / range).toFloat().coerceIn(0f, 1f)
            val y = h - (norm * (h - 4f)) - 2f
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

        drawPath(
            path = fillPath,
            brush = fillBrush,
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 2.5f),
        )
        // Emphasize last point
        val lastX = w
        val lastNorm = (((values.last() - mn) / range).toFloat()).coerceIn(0f, 1f)
        val lastY = h - (lastNorm * (h - 4f)) - 2f
        drawCircle(
            color = lineColor,
            radius = 3.5f,
            center = Offset(lastX, lastY),
        )
    }
}
