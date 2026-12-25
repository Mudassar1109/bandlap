package online.bandlap.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

@Composable
fun WaveformView(
    peaks: List<Float>,
    progress: Float = 0f,
    isActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier.fillMaxWidth().height(76.dp)) {
        if (peaks.isEmpty()) return@Canvas
        val center = size.height / 2f
        val step = size.width / peaks.size
        val clampedProgress = progress.coerceIn(0f, 1f)
        val playheadX = size.width * clampedProgress

        peaks.forEachIndexed { index, peak ->
            val amplitude = (peak.coerceIn(0.025f, 1f) * size.height * 0.46f)
            val x = step * index + step / 2f
            val played = x <= playheadX
            drawLine(
                color = if (played && isActive) Color(0xFF9B83F3) else Color(0xFF7047E8),
                start = Offset(x, center - amplitude),
                end = Offset(x, center + amplitude),
                strokeWidth = maxOf(2f, step * 0.62f)
            )
        }
        if (isActive) {
            drawLine(
                color = Color(0xFF382078),
                start = Offset(playheadX, 3.dp.toPx()),
                end = Offset(playheadX, size.height - 3.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
        }
    }
}
