package com.lifeos.app.core.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.lifeos.app.core.theme.Profession

/**
 * Full-screen themed backdrop. Motifs are drawn on a 390 x 844 design grid
 * and scaled to the real screen, so they match the design canvas.
 */
@Composable
fun ProfessionBackground(profession: Profession, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().background(profession.base)) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(
                Brush.radialGradient(
                    listOf(profession.accent.copy(alpha = 0.25f), Color.Transparent),
                    center = Offset(size.width * 0.85f, -size.height * 0.05f),
                    radius = size.width * 1.1f,
                ),
            )
            drawRect(
                Brush.radialGradient(
                    listOf(profession.accent2.copy(alpha = 0.18f), Color.Transparent),
                    center = Offset(-size.width * 0.1f, size.height * 1.05f),
                    radius = size.width * 0.95f,
                ),
            )
            val sx = size.width / 390f
            val sy = size.height / 844f
            when (profession) {
                Profession.Doctor -> drawDoctor(profession, sx, sy)
                Profession.Engineer -> drawEngineer(profession, sx, sy)
                Profession.Homemaker -> drawHomemaker(profession, sx, sy)
                Profession.Student -> drawStudent(profession, sx, sy)
                Profession.Business -> drawBusiness(profession, sx, sy)
                Profession.Teacher -> drawTeacher(profession, sx, sy)
                Profession.Other -> drawOther(profession, sx, sy)
            }
        }
    }
}

private fun pathOf(sx: Float, sy: Float, vararg pts: Float): Path = Path().apply {
    moveTo(pts[0] * sx, pts[1] * sy)
    var i = 2
    while (i < pts.size) {
        lineTo(pts[i] * sx, pts[i + 1] * sy); i += 2
    }
}

private fun DrawScope.line(c: Color, sx: Float, sy: Float, x1: Float, y1: Float, x2: Float, y2: Float, w: Float = 1.5f) =
    drawLine(c, Offset(x1 * sx, y1 * sy), Offset(x2 * sx, y2 * sy), strokeWidth = w * sx, cap = StrokeCap.Round)

private fun DrawScope.drawDoctor(p: Profession, sx: Float, sy: Float) {
    val ecg = pathOf(sx, sy, 0f, 236f, 122f, 236f, 136f, 196f, 150f, 282f, 166f, 150f, 182f, 262f, 196f, 236f, 390f, 236f)
    drawPath(ecg, p.accent.copy(alpha = 0.10f), style = Stroke(12f * sx, join = StrokeJoin.Round))
    drawPath(ecg, p.accent.copy(alpha = 0.55f), style = Stroke(2f * sx, join = StrokeJoin.Round))
    val plus = p.accent2.copy(alpha = 0.3f)
    listOf(Triple(331f, 84f, 9f), Triple(42f, 118f, 6f), Triple(311f, 470f, 11f), Triple(61f, 610f, 7f)).forEach { (x, y, r) ->
        line(plus, sx, sy, x - r, y, x + r, y, 3f); line(plus, sx, sy, x, y - r, x, y + r, 3f)
    }
    val mol = pathOf(sx, sy, 262f, 700f, 300f, 680f, 340f, 706f, 334f, 752f, 292f, 770f, 258f, 744f, 262f, 700f)
    drawPath(mol, p.accent.copy(alpha = 0.22f), style = Stroke(1.5f * sx))
}

private fun DrawScope.drawEngineer(p: Profession, sx: Float, sy: Float) {
    val dot = p.accent.copy(alpha = 0.17f)
    var y = 2f
    while (y < 844f) {
        var x = 2f
        while (x < 390f) { drawCircle(dot, 1.2f * sx, Offset(x * sx, y * sy)); x += 22f }
        y += 22f
    }
    val c = p.accent2.copy(alpha = 0.4f)
    listOf(
        floatArrayOf(0f, 176f, 86f, 176f, 116f, 146f, 214f, 146f),
        floatArrayOf(390f, 318f, 302f, 318f, 272f, 348f, 176f, 348f),
        floatArrayOf(0f, 640f, 70f, 640f, 100f, 670f, 196f, 670f, 226f, 640f, 306f, 640f),
    ).forEach { pts ->
        drawPath(pathOf(sx, sy, *pts), c, style = Stroke(1.6f * sx))
        drawCircle(p.accent2.copy(alpha = 0.6f), 4f * sx, Offset(pts[pts.size - 2] * sx, pts.last() * sy))
    }
    // "</>" glyph drawn as strokes
    val g = p.accent.copy(alpha = 0.12f)
    line(g, sx, sy, 250f, 70f, 222f, 96f, 8f); line(g, sx, sy, 222f, 96f, 250f, 122f, 8f)
    line(g, sx, sy, 300f, 60f, 276f, 132f, 8f)
    line(g, sx, sy, 326f, 70f, 354f, 96f, 8f); line(g, sx, sy, 354f, 96f, 326f, 122f, 8f)
}

private fun DrawScope.drawHomemaker(p: Profession, sx: Float, sy: Float) {
    drawCircle(p.accent2.copy(alpha = 0.07f), 110f * sx, Offset(330f * sx, 120f * sy))
    val house = pathOf(sx, sy, 58f, 844f, 58f, 720f, 195f, 606f, 332f, 720f, 332f, 844f)
    drawPath(house, p.accent.copy(alpha = 0.22f), style = Stroke(2f * sx, join = StrokeJoin.Round))
    drawPath(pathOf(sx, sy, 168f, 844f, 168f, 770f, 222f, 770f, 222f, 844f), p.accent.copy(alpha = 0.22f), style = Stroke(2f * sx))
    val heart = Path().apply {
        moveTo(68f * sx, 330f * sy)
        cubicTo(44f * sx, 318f * sy, 40f * sx, 290f * sy, 56f * sx, 286f * sy)
        cubicTo(62f * sx, 284f * sy, 66f * sx, 290f * sy, 68f * sx, 296f * sy)
        cubicTo(70f * sx, 290f * sy, 74f * sx, 284f * sy, 80f * sx, 286f * sy)
        cubicTo(96f * sx, 290f * sy, 92f * sx, 318f * sy, 68f * sx, 330f * sy)
    }
    drawPath(heart, p.accent2.copy(alpha = 0.35f), style = Stroke(1.8f * sx))
    val leaf = Path().apply {
        moveTo(330f * sx, 150f * sy)
        cubicTo(360f * sx, 110f * sy, 392f * sx, 130f * sy, 378f * sx, 168f * sy)
        cubicTo(356f * sx, 182f * sy, 332f * sx, 172f * sy, 330f * sx, 150f * sy)
    }
    drawPath(leaf, p.accent.copy(alpha = 0.4f), style = Stroke(1.6f * sx))
}

private fun DrawScope.drawStudent(p: Profession, sx: Float, sy: Float) {
    val center = Offset(304f * sx, 150f * sy)
    listOf(30f to p.accent, -30f to p.accent2, 90f to p.accent).forEach { (deg, col) ->
        rotate(deg, pivot = center) {
            drawOval(
                col.copy(alpha = 0.4f),
                topLeft = Offset(center.x - 82f * sx, center.y - 28f * sx),
                size = Size(164f * sx, 56f * sx),
                style = Stroke(1.5f * sx),
            )
        }
    }
    drawCircle(p.accent2.copy(alpha = 0.6f), 8f * sx, center)
    var y = 540f
    while (y < 844f) { line(p.accent.copy(alpha = 0.08f), sx, sy, 0f, y, 390f, y, 1f); y += 28f }
    line(Color(0x2EF87171), sx, sy, 40f, 520f, 40f, 844f, 1f)
}

private fun DrawScope.drawBusiness(p: Profession, sx: Float, sy: Float) {
    val pts = floatArrayOf(0f, 720f, 60f, 680f, 112f, 700f, 170f, 616f, 232f, 640f, 290f, 536f, 346f, 560f, 390f, 480f)
    val area = pathOf(sx, sy, *pts).apply { lineTo(390f * sx, size.height); lineTo(0f, size.height); close() }
    drawPath(area, p.accent.copy(alpha = 0.08f))
    drawPath(pathOf(sx, sy, *pts), p.accent.copy(alpha = 0.5f), style = Stroke(2f * sx, join = StrokeJoin.Round))
    listOf(Triple(260f, 86f, 28f), Triple(290f, 62f, 40f), Triple(320f, 96f, 36f), Triple(350f, 52f, 32f)).forEachIndexed { i, (x, top, h) ->
        val col = (if (i == 2) p.accent else p.accent2).copy(alpha = 0.35f)
        line(col, sx, sy, x, top - 16f, x, top + h + 16f, 1.5f)
        drawRect(col, Offset((x - 6f) * sx, top * sy), Size(12f * sx, h * sy))
    }
}

private fun DrawScope.drawTeacher(p: Profession, sx: Float, sy: Float) {
    val globe = Offset(320f * sx, 740f * sy)
    drawCircle(p.accent.copy(alpha = 0.3f), 70f * sx, globe, style = Stroke(1.5f * sx))
    drawOval(p.accent.copy(alpha = 0.25f), Offset(globe.x - 30f * sx, globe.y - 70f * sx), Size(60f * sx, 140f * sx), style = Stroke(1.2f * sx))
    line(p.accent.copy(alpha = 0.25f), sx, sy, 250f, 740f, 390f, 740f, 1.2f)
    line(p.accent2.copy(alpha = 0.25f), sx, sy, 12f, 520f, 12f, 844f, 1.5f)
    var y = 540f
    var long = true
    while (y < 710f) { line(p.accent2.copy(alpha = 0.25f), sx, sy, 12f, y, if (long) 22f else 18f, y, 1.5f); long = !long; y += 20f }
    // chalk scribble: a² + b² = c² suggested as strokes
    val chalk = p.accent2.copy(alpha = 0.25f)
    line(chalk, sx, sy, 200f, 100f, 360f, 100f, 2f)
    line(chalk, sx, sy, 210f, 116f, 330f, 116f, 2f)
}

/** Neutral motif: soft rings and a few stars, nothing tied to a job. */
private fun DrawScope.drawOther(p: Profession, sx: Float, sy: Float) {
    listOf(Triple(330f, 150f, 70f), Triple(330f, 150f, 110f), Triple(60f, 690f, 90f), Triple(60f, 690f, 140f)).forEachIndexed { i, (x, y, r) ->
        drawCircle(
            (if (i < 2) p.accent else p.accent2).copy(alpha = if (i % 2 == 0) 0.22f else 0.12f),
            r * sx, Offset(x * sx, y * sy), style = Stroke(1.5f * sx),
        )
    }
    val star = p.accent.copy(alpha = 0.35f)
    listOf(Offset(48f, 140f), Offset(210f, 96f), Offset(352f, 420f), Offset(150f, 520f), Offset(300f, 760f)).forEach { o ->
        drawCircle(star, 1.8f * sx, Offset(o.x * sx, o.y * sy))
    }
}
