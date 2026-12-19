package com.click.app.ui

import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.click.app.camera.FrameResult
import com.click.app.camera.Motion
import kotlin.math.hypot
import kotlin.math.min

val Good = Color(0xFF4ADE80)
val Hint = Color(0xFFFFD54F)
private val Shadow = Color.Black.copy(alpha = 0.45f)

/**
 * Disegna sopra l'anteprima: griglia dei terzi, rettangolo consigliato,
 * freccia verso cui girare il telefono, invito a zoomare e livella.
 */
@Composable
fun GuideOverlay(result: FrameResult?, motion: Motion, showGrid: Boolean, modifier: Modifier = Modifier) {
    val g = result?.guidance
    val lastTarget = remember { RectHolder() }
    if (g != null) lastTarget.rect = Rect(g.target.l, g.target.t, g.target.r, g.target.b)
    val anim by animateRectAsState(lastTarget.rect, tween(140), label = "target")

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (showGrid) {
            val c = Color.White.copy(alpha = 0.28f)
            val sw = 1.dp.toPx()
            for (i in 1..2) {
                drawLine(c, Offset(w * i / 3f, 0f), Offset(w * i / 3f, h), sw)
                drawLine(c, Offset(0f, h * i / 3f), Offset(w, h * i / 3f), sw)
            }
        }

        if (g != null) {
            val color = if (g.aligned) Good else Hint
            val r = Rect(anim.left * w, anim.top * h, anim.right * w, anim.bottom * h)
            // rettangolo tenue + angoli marcati
            drawRect(color.copy(alpha = 0.35f), r.topLeft, r.size, style = Stroke(1.5.dp.toPx()))
            corners(r, color)

            val center = Offset(w / 2f, h / 2f)
            if (g.wantsMove) {
                val target = Offset(r.center.x, r.center.y)
                arrow(center, target, color)
            }
            if (g.wantsZoom) zoomIcon(r.center, color)
        }

        if (!motion.flat) level(motion)
    }
}

private class RectHolder { var rect = Rect(0f, 0f, 1f, 1f) }

private fun DrawScope.corners(r: Rect, color: Color) {
    val len = min(r.width, r.height) * 0.16f
    val sw = 4.dp.toPx()
    val pts = listOf(
        Triple(r.topLeft, 1f, 1f), Triple(r.topRight, -1f, 1f),
        Triple(r.bottomLeft, 1f, -1f), Triple(r.bottomRight, -1f, -1f),
    )
    for ((p, sx, sy) in pts) {
        for ((c, width) in listOf(Shadow to sw + 2.dp.toPx(), color to sw)) {
            drawLine(c, p, Offset(p.x + sx * len, p.y), width, StrokeCap.Round)
            drawLine(c, p, Offset(p.x, p.y + sy * len), width, StrokeCap.Round)
        }
    }
}

/** Freccia dal centro verso il rettangolo: "gira il telefono di là". */
private fun DrawScope.arrow(from: Offset, to: Offset, color: Color) {
    val dx = to.x - from.x
    val dy = to.y - from.y
    val d = hypot(dx, dy)
    if (d < 1f) return
    val ux = dx / d
    val uy = dy / d
    val start = Offset(from.x + ux * 22.dp.toPx(), from.y + uy * 22.dp.toPx())
    val len = min(d, 120.dp.toPx()).coerceAtLeast(48.dp.toPx())
    val end = Offset(from.x + ux * len, from.y + uy * len)
    val head = 16.dp.toPx()
    val path = Path().apply {
        moveTo(end.x + ux * head * 0.4f, end.y + uy * head * 0.4f)
        lineTo(end.x - ux * head - uy * head * 0.7f, end.y - uy * head + ux * head * 0.7f)
        lineTo(end.x - ux * head + uy * head * 0.7f, end.y - uy * head - ux * head * 0.7f)
        close()
    }
    drawLine(Shadow, start, end, 7.dp.toPx(), StrokeCap.Round)
    drawLine(color, start, end, 4.dp.toPx(), StrokeCap.Round)
    drawPath(path, Shadow, style = Stroke(3.dp.toPx()))
    drawPath(path, color)
}

/** Lente con il "+": tocca il rettangolo per zoomare. */
private fun DrawScope.zoomIcon(c: Offset, color: Color) {
    val r = 18.dp.toPx()
    drawCircle(Shadow, r + 2.dp.toPx(), c)
    drawCircle(color, r, c, style = Stroke(3.dp.toPx()))
    val p = r * 0.5f
    drawLine(color, Offset(c.x - p, c.y), Offset(c.x + p, c.y), 3.dp.toPx(), StrokeCap.Round)
    drawLine(color, Offset(c.x, c.y - p), Offset(c.x, c.y + p), 3.dp.toPx(), StrokeCap.Round)
    val hx = c.x + r * 0.72f
    val hy = c.y + r * 0.72f
    drawLine(color, Offset(hx, hy), Offset(hx + r * 0.6f, hy + r * 0.6f), 4.dp.toPx(), StrokeCap.Round)
}

/** Livella: le tacche fisse seguono lo schermo, la linea centrale resta orizzontale nel mondo. */
private fun DrawScope.level(m: Motion) {
    val c = Offset(size.width / 2f, size.height / 2f)
    val ok = m.levelOk
    val color = if (ok) Good else Color.White
    val half = 70.dp.toPx()
    val gap = 26.dp.toPx()
    val screenAngle = -(m.roll - m.levelError)
    rotate(screenAngle, c) {
        val t = 10.dp.toPx()
        for (s in listOf(-1f, 1f)) {
            drawLine(Shadow, Offset(c.x + s * (half + 6.dp.toPx()), c.y), Offset(c.x + s * (half + 6.dp.toPx() + t), c.y), 4.dp.toPx())
            drawLine(color.copy(alpha = 0.8f), Offset(c.x + s * (half + 6.dp.toPx()), c.y), Offset(c.x + s * (half + 6.dp.toPx() + t), c.y), 2.dp.toPx())
        }
    }
    rotate(-m.roll, c) {
        for (s in listOf(-1f, 1f)) {
            drawLine(Shadow, Offset(c.x + s * gap, c.y), Offset(c.x + s * half, c.y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(color, Offset(c.x + s * gap, c.y), Offset(c.x + s * half, c.y), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}
