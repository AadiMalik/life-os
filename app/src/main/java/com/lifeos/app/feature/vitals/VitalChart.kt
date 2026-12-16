package com.lifeos.app.feature.vitals

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lifeos.app.core.theme.Inter
import com.lifeos.app.core.theme.LifeColors
import com.lifeos.app.domain.VitalPoint
import com.lifeos.app.domain.VitalType
import com.lifeos.app.domain.Vitals
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Blood pressure's two lines: blue and orange from the validated chart palette (they stay apart for colour-blind readers). */
val SystolicColor = Color(0xFF338CED)
val DiastolicColor = Color(0xFFE76624)

/**
 * A line chart of one vital over a time window: one y-axis, hairline grid, 2px lines, round
 * markers with a ring in the card colour. Tap a reading to see its time and value.
 * Blood pressure draws systolic and diastolic as two lines on the same mmHg axis.
 */
@Composable
fun VitalChart(
    points: List<VitalPoint>,
    type: VitalType,
    from: LocalDateTime,
    to: LocalDateTime,
    color: Color,
    surface: Color,
    locale: Locale,
    description: String,
    modifier: Modifier = Modifier,
) {
    val measurer = rememberTextMeasurer()
    var selected by remember(points) { mutableStateOf<Int?>(null) }
    val axis = remember(points) { Vitals.axis(points.flatMap { listOfNotNull(it.value, it.value2) }) }
    val label = TextStyle(fontFamily = Inter, fontSize = 11.sp, color = LifeColors.TextMuted)
    val strong = TextStyle(fontFamily = Inter, fontSize = 12.sp, color = LifeColors.Text)
    val dayFmt = remember(locale) { DateTimeFormatter.ofPattern("d MMM", locale) }
    val tipFmt = remember(locale) { DateTimeFormatter.ofPattern("d MMM, h:mm a", locale) }

    Canvas(
        modifier.fillMaxWidth().height(210.dp)
            .semantics { contentDescription = description }
            .pointerInput(points) {
                detectTapGestures { tap ->
                    val left = 40.dp.toPx(); val right = size.width - 44.dp.toPx()
                    val idx = points.indices.minByOrNull { i -> abs(left + Vitals.fraction(points[i].at, from, to) * (right - left) - tap.x) }
                    selected = if (idx == selected) null else idx
                }
            },
    ) {
        if (axis.isEmpty()) return@Canvas
        val left = 40.dp.toPx()
        val right = size.width - 44.dp.toPx()
        val top = 10.dp.toPx()
        val bottom = size.height - 22.dp.toPx()
        val lo = axis.first(); val hi = axis.last()
        fun x(p: VitalPoint) = left + Vitals.fraction(p.at, from, to) * (right - left)
        fun y(v: Double) = (bottom - (v - lo) / (hi - lo) * (bottom - top)).toFloat()

        // Grid and y labels (recessive).
        val grid = LifeColors.TextFaint.copy(alpha = 0.25f)
        axis.forEach { v ->
            drawLine(grid, Offset(left, y(v)), Offset(right, y(v)), strokeWidth = 1f)
            val t = measurer.measure(Vitals.format(if (type == VitalType.Weight || type == VitalType.Height) type else VitalType.Sugar, v), label)
            drawText(t, topLeft = Offset(left - t.size.width - 6.dp.toPx(), y(v) - t.size.height / 2f))
        }
        // X labels: start, middle, end of the window.
        listOf(0f, 0.5f, 1f).forEach { f ->
            val at = from.plusSeconds((java.time.Duration.between(from, to).seconds * f).toLong())
            val t = measurer.measure(at.format(dayFmt), label)
            // Start label begins at the plot edge and the end label finishes at it, clear of the y labels.
            val cx = when (f) {
                0f -> left
                1f -> right - t.size.width
                else -> left + f * (right - left) - t.size.width / 2f
            }
            drawText(t, topLeft = Offset(cx, bottom + 6.dp.toPx()))
        }

        val markers = points.size <= 40
        fun series(values: (VitalPoint) -> Double?, c: Color) {
            val pts = points.mapNotNull { p -> values(p)?.let { Offset(x(p), y(it)) } }
            if (pts.size > 1) {
                val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                drawPath(path, c, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
            (if (markers) pts else pts.takeLast(1)).forEach { marker(it, c, surface) }
        }
        if (type == VitalType.BloodPressure) {
            series({ it.value }, SystolicColor)
            series({ it.value2 }, DiastolicColor)
        } else {
            series({ it.value }, color)
        }

        // Latest value at the line end, in text colour (the line carries identity).
        points.lastOrNull()?.let { last ->
            val ends = if (type == VitalType.BloodPressure) listOfNotNull(last.value, last.value2) else listOf(last.value)
            ends.forEach { v ->
                val t = measurer.measure(Vitals.format(if (type == VitalType.Weight || type == VitalType.Height) type else VitalType.Sugar, v), strong)
                drawText(t, topLeft = Offset(x(last) + 8.dp.toPx(), (y(v) - t.size.height / 2f).coerceIn(0f, bottom - t.size.height)))
            }
        }

        // Tapped reading: crosshair and a small label box.
        selected?.let { i ->
            val p = points.getOrNull(i) ?: return@let
            val px = x(p)
            drawLine(LifeColors.TextMuted.copy(alpha = 0.6f), Offset(px, top), Offset(px, bottom), strokeWidth = 1f)
            val text = "${p.at.format(tipFmt)}  ·  ${Vitals.format(type, p.value, p.value2)} ${type.unit}"
            val t = measurer.measure(text, strong)
            val pad = 8.dp.toPx()
            val w = t.size.width + pad * 2; val h = t.size.height + pad * 1.4f
            val bx = (px - w / 2).coerceIn(0f, size.width - w)
            drawRoundRect(Color(0xF0151821), Offset(bx, top), Size(w, h), CornerRadius(8.dp.toPx()))
            drawText(t, topLeft = Offset(bx + pad, top + pad * 0.7f))
        }
    }
}

private fun DrawScope.marker(at: Offset, c: Color, surface: Color) {
    drawCircle(surface, radius = 6.dp.toPx(), center = at)
    drawCircle(c, radius = 4.dp.toPx(), center = at)
}
