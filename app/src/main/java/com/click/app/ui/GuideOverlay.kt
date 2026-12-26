package com.click.app.ui

import androidx.compose.animation.core.animateRectAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.click.app.camera.Motion
import com.click.app.engine.Box

val Good = Color(0xFF4ADE80)
val Hint = Color(0xFFF2C94C)
private val Shadow = Color.Black.copy(alpha = 0.45f)

enum class Coach { IDLE, SCANNING, PROPOSED, LOCKED }

/** Dove sta il riquadro del formato dentro l'anteprima, in pixel. */
fun DrawScope.regionRect(region: Box) =
    Rect(region.l * size.width, region.t * size.height, region.r * size.width, region.b * size.height)

/** Da coordinate del formato (0..1) a pixel dell'anteprima. */
fun Box.toPx(region: Box, w: Float, h: Float) = Rect(
    (region.l + l * region.w) * w, (region.t + t * region.h) * h,
    (region.l + r * region.w) * w, (region.t + b * region.h) * h,
)

/**
 * Disegna sopra l'anteprima: zone fuori formato scurite, griglia dei terzi, livella
 * e il riquadro ✦ con maniglia, mirino centrale e linea che li unisce.
 */
@Composable
fun GuideOverlay(
    motion: Motion,
    showGrid: Boolean,
    region: Box,
    coach: Coach,
    frame: Box?,
    aligned: Boolean,
    modifier: Modifier = Modifier,
) {
    val target = frame?.let { Rect(it.l, it.t, it.r, it.b) } ?: Rect(0.4f, 0.4f, 0.6f, 0.6f)
    val anim by animateRectAsState(target, tween(if (coach == Coach.LOCKED) 60 else 0), label = "frame")

    Canvas(modifier) {
        val rr = regionRect(region)
        val mask = Color.Black.copy(alpha = 0.72f)
        if (rr.top > 0f) {
            drawRect(mask, Offset.Zero, Size(size.width, rr.top))
            drawRect(mask, Offset(0f, rr.bottom), Size(size.width, size.height - rr.bottom))
        }
        if (rr.left > 0f) {
            drawRect(mask, Offset.Zero, Size(rr.left, size.height))
            drawRect(mask, Offset(rr.right, 0f), Size(size.width - rr.right, size.height))
        }
        if (showGrid) {
            val c = Color.White.copy(alpha = 0.28f)
            val sw = 1.dp.toPx()
            for (i in 1..2) {
                drawLine(c, Offset(rr.left + rr.width * i / 3f, rr.top), Offset(rr.left + rr.width * i / 3f, rr.bottom), sw)
                drawLine(c, Offset(rr.left, rr.top + rr.height * i / 3f), Offset(rr.right, rr.top + rr.height * i / 3f), sw)
            }
        }

        if (frame != null && (coach == Coach.PROPOSED || coach == Coach.LOCKED)) {
            val color = if (aligned) Good else Hint
            val r = Box(anim.left, anim.top, anim.right, anim.bottom).toPx(region, size.width, size.height)
            val center = rr.center
            if (coach == Coach.LOCKED && !aligned) {
                // linea tratteggiata dal riquadro al mirino centrale
                drawLine(Shadow, r.center, center, 3.dp.toPx(), StrokeCap.Round)
                drawLine(
                    color, r.center, center, 1.5.dp.toPx(), StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))
                )
                cross(center, color, 11.dp.toPx())
            }
            val corner = CornerRadius(10.dp.toPx())
            drawRoundRect(Shadow, r.topLeft, r.size, corner, style = Stroke(5.dp.toPx()))
            drawRoundRect(color, r.topLeft, r.size, corner, style = Stroke(2.5.dp.toPx()))
            if (coach == Coach.PROPOSED) {
                // maniglia per ridimensionare
                drawCircle(Shadow, 10.dp.toPx(), r.bottomRight)
                drawCircle(color, 8.dp.toPx(), r.bottomRight)
                drawCircle(Color.Black.copy(alpha = 0.6f), 2.5.dp.toPx(), r.bottomRight)
            }
        }

        if (!motion.flat) level(motion)
    }
}

private fun DrawScope.cross(c: Offset, color: Color, len: Float) {
    for ((col, w) in listOf(Shadow to 4.dp.toPx(), color to 2.dp.toPx())) {
        drawLine(col, Offset(c.x - len, c.y), Offset(c.x + len, c.y), w, StrokeCap.Round)
        drawLine(col, Offset(c.x, c.y - len), Offset(c.x, c.y + len), w, StrokeCap.Round)
    }
}

/** Livella: le tacche fisse seguono lo schermo, la linea centrale resta orizzontale nel mondo. */
private fun DrawScope.level(m: Motion) {
    val c = Offset(size.width / 2f, size.height / 2f)
    val color = if (m.levelOk) Good else Color.White
    val half = 70.dp.toPx()
    val gap = 26.dp.toPx()
    rotate(-(m.roll - m.levelError), c) {
        val t = 10.dp.toPx()
        for (s in listOf(-1f, 1f)) {
            val a = Offset(c.x + s * (half + 6.dp.toPx()), c.y)
            val b = Offset(c.x + s * (half + 6.dp.toPx() + t), c.y)
            drawLine(Shadow, a, b, 4.dp.toPx())
            drawLine(color.copy(alpha = 0.8f), a, b, 2.dp.toPx())
        }
    }
    rotate(-m.roll, c) {
        for (s in listOf(-1f, 1f)) {
            drawLine(Shadow, Offset(c.x + s * gap, c.y), Offset(c.x + s * half, c.y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(color, Offset(c.x + s * gap, c.y), Offset(c.x + s * half, c.y), 2.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** Frase breve sotto l'anteprima, come in Framed. */
fun hintFor(coach: Coach, frame: Box?, aligned: Boolean, zooming: Boolean, motion: Motion, nothing: Boolean): String = when (coach) {
    Coach.IDLE -> if (nothing) "Niente di interessante qui. Prova un'altra scena." else "Inquadra e tocca ✦ per cercare una foto"
    Coach.SCANNING -> "Cerco la foto…"
    Coach.PROPOSED -> "Regola il riquadro. Si blocca quando lasci."
    Coach.LOCKED -> when {
        frame == null -> ""
        aligned && !motion.levelOk -> "Raddrizza il telefono"
        aligned && !motion.stable -> "Tieni fermo…"
        aligned -> "Perfetto. Scatta."
        zooming -> "Zoom…"
        else -> {
            val dx = frame.cx - 0.5f
            val dy = frame.cy - 0.5f
            if (kotlin.math.abs(dy) > kotlin.math.abs(dx)) {
                if (dy < 0) "Alza il telefono" else "Abbassa il telefono"
            } else {
                if (dx < 0) "Gira a sinistra" else "Gira a destra"
            }
        }
    }
}
