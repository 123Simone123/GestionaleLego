package com.click.app.engine

import kotlin.math.max
import kotlin.math.min

/** Rettangolo in coordinate normalizzate (0..1) dell'inquadratura dritta. */
data class Box(val l: Float, val t: Float, val r: Float, val b: Float) {
    val w get() = r - l
    val h get() = b - t
    val cx get() = (l + r) / 2f
    val cy get() = (t + b) / 2f
    val area get() = max(0f, w) * max(0f, h)

    fun intersectArea(o: Box): Float {
        val iw = min(r, o.r) - max(l, o.l)
        val ih = min(b, o.b) - max(t, o.t)
        return if (iw <= 0f || ih <= 0f) 0f else iw * ih
    }

    fun contains(o: Box, tol: Float = 0f) =
        o.l >= l - tol && o.t >= t - tol && o.r <= r + tol && o.b <= b + tol

    fun lerp(o: Box, a: Float) = Box(
        l + (o.l - l) * a, t + (o.t - t) * a, r + (o.r - r) * a, b + (o.b - b) * a
    )

    companion object {
        val FULL = Box(0f, 0f, 1f, 1f)
    }
}

/** Un soggetto riconosciuto (volto o oggetto) con il suo peso. */
data class Subject(val box: Box, val weight: Float, val isFace: Boolean)
