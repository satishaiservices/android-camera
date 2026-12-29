package `in`.satishyadav.chhayacam.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Optional framing overlays (ALL OFF by default so the default viewfinder stays spotless).
 */
@Composable
fun FramingAidsOverlay(
    showRuleOfThirds: Boolean,
    showGoldenRatio: Boolean,
    showHorizonLeveler: Boolean,
    horizonTiltDegrees: Float,
    lineColor: Color,
    levelColor: Color,
    modifier: Modifier = Modifier
) {
    if (!showRuleOfThirds && !showGoldenRatio && !showHorizonLeveler) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        val stroke = 1.dp.toPx()

        if (showRuleOfThirds) {
            val c = lineColor.copy(alpha = 0.42f)
            drawLine(c, Offset(w / 3f, 0f), Offset(w / 3f, h), stroke)
            drawLine(c, Offset(2f * w / 3f, 0f), Offset(2f * w / 3f, h), stroke)
            drawLine(c, Offset(0f, h / 3f), Offset(w, h / 3f), stroke)
            drawLine(c, Offset(0f, 2f * h / 3f), Offset(w, 2f * h / 3f), stroke)
        }

        if (showGoldenRatio) {
            val c = lineColor.copy(alpha = 0.40f)
            val phi1 = 0.382f
            val phi2 = 0.618f
            drawLine(c, Offset(w * phi1, 0f), Offset(w * phi1, h), stroke)
            drawLine(c, Offset(w * phi2, 0f), Offset(w * phi2, h), stroke)
            drawLine(c, Offset(0f, h * phi1), Offset(w, h * phi1), stroke)
            drawLine(c, Offset(0f, h * phi2), Offset(w, h * phi2), stroke)
        }

        if (showHorizonLeveler) {
            val isLevel = abs(horizonTiltDegrees) < 1.5f
            val color = if (isLevel) levelColor else lineColor.copy(alpha = 0.72f)
            val cx = w / 2f
            val cy = h / 2f
            val span = 72.dp.toPx()
            val gap = 16.dp.toPx()
            val levelStroke = if (isLevel) 2.2.dp.toPx() else 1.5.dp.toPx()

            // Fixed reference ticks
            drawLine(
                lineColor.copy(alpha = 0.35f),
                Offset(cx - span - 14.dp.toPx(), cy),
                Offset(cx - span - 4.dp.toPx(), cy),
                stroke
            )
            drawLine(
                lineColor.copy(alpha = 0.35f),
                Offset(cx + span + 4.dp.toPx(), cy),
                Offset(cx + span + 14.dp.toPx(), cy),
                stroke
            )

            // Live rotating horizon bar
            rotate(degrees = -horizonTiltDegrees, pivot = Offset(cx, cy)) {
                drawLine(color, Offset(cx - span, cy), Offset(cx - gap, cy), levelStroke)
                drawLine(color, Offset(cx + gap, cy), Offset(cx + span, cy), levelStroke)
                drawCircle(color, radius = 2.5.dp.toPx(), center = Offset(cx, cy))
            }
        }
    }
}
