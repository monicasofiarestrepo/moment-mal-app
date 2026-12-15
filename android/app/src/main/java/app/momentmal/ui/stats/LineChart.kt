package app.momentmal.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.momentmal.ui.theme.MM

/**
 * Single-series line chart for one measure over days (one series → no legend; the title says what it is).
 * - Smooth 2dp line in [color] with a soft gradient area under it, dots with a surface ring.
 * - Tap or drag to scrub: crosshair + the day's value in the header (text stays in text colours).
 * - Optional dashed [reference] line (e.g. "before Moment mal").
 * - Every point is listed in the content description, so the values never depend on colour or sight.
 */
@Composable
fun LineChart(
    points: List<Bar>,
    color: Color,
    format: (Long) -> String,
    reference: Long? = null,
    labelEvery: Int = 1,
) {
    if (points.isEmpty()) return
    var selected by remember(points) { mutableIntStateOf(points.lastIndex) }
    val max = maxOf(points.maxOf { it.value }, reference ?: 0, 1).toFloat() * 1.12f
    val description = points.joinToString(", ") { "${it.label}: ${format(it.value)}" }
    val surface = MM.Surface
    val border = MM.Border
    val muted = MM.Muted
    val text = MM.Text
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall

    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp)).padding(16.dp),
    ) {
        val p = points[selected]
        Row {
            Text(p.label, style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
            Spacer(Modifier.padding(start = 8.dp))
            Text(format(p.value), style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold), color = MM.Text)
        }
        Spacer(Modifier.height(12.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(166.dp)
                .semantics { contentDescription = description }
                .pointerInput(points) {
                    fun pick(x: Float) {
                        val step = if (points.size > 1) size.width / (points.size - 1f) else size.width.toFloat()
                        selected = ((x / step) + 0.5f).toInt().coerceIn(0, points.lastIndex)
                    }
                    detectTapGestures { pick(it.x) }
                }
                .pointerInput(points) {
                    fun pick(x: Float) {
                        val step = if (points.size > 1) size.width / (points.size - 1f) else size.width.toFloat()
                        selected = ((x / step) + 0.5f).toInt().coerceIn(0, points.lastIndex)
                    }
                    detectDragGestures(onDragStart = { pick(it.x) }) { change, _ -> pick(change.position.x) }
                },
        ) {
            val pad = 6.dp.toPx()
            val labelBand = 26.dp.toPx()
            val h = size.height - pad * 2 - labelBand
            val step = if (points.size > 1) size.width / (points.size - 1f) else 0f
            fun xy(i: Int) = Offset(i * step, pad + h - h * points[i].value / max)

            // recessive grid: baseline + middle line
            drawLine(border, Offset(0f, pad + h), Offset(size.width, pad + h), 1.dp.toPx())
            drawLine(border.copy(alpha = 0.5f), Offset(0f, pad + h / 2), Offset(size.width, pad + h / 2), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 4.dp.toPx())))

            // smooth curve: cubic segments with horizontal tangents (never overshoots below zero)
            val line = Path().apply {
                moveTo(xy(0).x, xy(0).y)
                for (i in 1..points.lastIndex) {
                    val a = xy(i - 1); val b = xy(i); val mx = (a.x + b.x) / 2
                    cubicTo(mx, a.y, mx, b.y, b.x, b.y)
                }
            }
            val area = Path().apply {
                addPath(line)
                lineTo(xy(points.lastIndex).x, pad + h)
                lineTo(xy(0).x, pad + h)
                close()
            }
            drawPath(area, Brush.verticalGradient(listOf(color.copy(alpha = 0.32f), color.copy(alpha = 0.0f)), startY = pad, endY = pad + h))

            reference?.let {
                val y = pad + h - h * it / max
                drawLine(muted, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx())))
            }

            drawPath(line, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

            // crosshair on the selected day
            val s = xy(selected)
            drawLine(color.copy(alpha = 0.35f), Offset(s.x, pad), Offset(s.x, pad + h), 1.dp.toPx())

            // dots: 2dp surface ring so they sit cleanly on the line; the selected one is bigger
            for (i in points.indices) {
                val o = xy(i)
                val r = if (i == selected) 6.dp.toPx() else 3.5.dp.toPx()
                drawCircle(surface, r + 2.dp.toPx(), o)
                drawCircle(color, r, o)
            }

            // day labels right under their points; the last one (today) and the selected one always shown
            for (i in points.indices) {
                val nearEnd = i != points.lastIndex && points.lastIndex - i < labelEvery
                val clearOfSelected = kotlin.math.abs(i - selected) !in 1 until labelEvery
                val show = i == selected || i == points.lastIndex || (i % labelEvery == 0 && !nearEnd && clearOfSelected)
                if (!show) continue
                val m = measurer.measure(points[i].label, labelStyle.copy(color = if (i == selected) text else muted))
                val x = (xy(i).x - m.size.width / 2f).coerceIn(0f, size.width - m.size.width)
                drawText(m, topLeft = Offset(x, pad + h + labelBand - m.size.height))
            }
        }
    }
}
