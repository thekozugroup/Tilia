package com.kozudigital.tilia.ui.trends

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kozudigital.tilia.domain.model.CorrelationMatrix
import kotlin.math.abs
import kotlin.math.min

/**
 * Expressive correlation heatmap: coral (negative) → cream (zero) → teal (positive).
 * Labels rotate on the top axis and sit left of the grid. Values -1..1.
 */
@Composable
fun CorrelationHeatmap(
    matrix: CorrelationMatrix,
    modifier: Modifier = Modifier,
    negative: Color = MaterialTheme.colorScheme.secondary,
    zero: Color = MaterialTheme.colorScheme.surfaceContainer,
    positive: Color = MaterialTheme.colorScheme.primary,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    showValues: Boolean = false,
) {
    val n = matrix.labels.size
    val labelPx = 48f
    val topLabelPx = 48f

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height((topLabelPx + labelPx + n * 34).dp),
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height((topLabelPx + n * 34).dp)) {
            val w = size.width - labelPx
            val gridTop = topLabelPx
            val gridHeight = size.height - gridTop
            val cellW = w / n
            val cellH = gridHeight / n

            // Draw cells
            for (r in 0 until n) {
                for (c in 0 until n) {
                    val v = matrix.values[r][c].coerceIn(-1.0, 1.0)
                    val color = if (v >= 0) lerp(zero, positive, v.toFloat())
                    else lerp(zero, negative, (-v).toFloat())
                    val x = labelPx + c * cellW
                    val y = gridTop + r * cellH
                    drawRect(
                        color = color,
                        topLeft = Offset(x + 2f, y + 2f),
                        size = Size(cellW - 4f, cellH - 4f),
                    )
                    if (r == c) {
                        drawRect(
                            color = positive.copy(alpha = 0.25f),
                            topLeft = Offset(x + 2f, y + 2f),
                            size = Size(cellW - 4f, cellH - 4f),
                            style = Stroke(width = 2f),
                        )
                    }
                }
            }

            // Row labels
            val paint = android.graphics.Paint().apply {
                color = labelColor.toArgb()
                textSize = 22f
                isAntiAlias = true
            }
            for (r in 0 until n) {
                val y = gridTop + r * cellH + cellH / 2 + 7f
                drawContext.canvas.nativeCanvas.drawText(
                    matrix.labels[r].take(6),
                    4f, y, paint,
                )
            }

            // Column labels (rotated)
            val topPaint = android.graphics.Paint(paint).apply {
                textSize = 20f
            }
            for (c in 0 until n) {
                val x = labelPx + c * cellW + cellW / 2
                val native = drawContext.canvas.nativeCanvas
                val cs = native.save()
                native.rotate(-45f, x, gridTop - 8f)
                native.drawText(matrix.labels[c].take(8), x - 24f, gridTop - 8f, topPaint)
                native.restoreToCount(cs)
            }
        }
    }
}

private fun Color.toArgb(): Int = android.graphics.Color.argb(
    (alpha * 255).toInt(),
    (red * 255).toInt(),
    (green * 255).toInt(),
    (blue * 255).toInt(),
)
