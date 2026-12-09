package com.leo01.matrixos.sim

import kotlin.math.max
import kotlin.math.min

const val MW = 64
const val MH = 32

fun rgb(r: Int, g: Int, b: Int): Int = (r.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or b.coerceIn(0, 255)
fun rr(c: Int) = (c shr 16) and 255
fun gg(c: Int) = (c shr 8) and 255
fun bb(c: Int) = c and 255
fun dim(c: Int, f: Int): Int = rgb(rr(c) * f / 255, gg(c) * f / 255, bb(c) * f / 255)
fun mix(a: Int, b: Int, k: Float): Int {
    val t = k.coerceIn(0f, 1f)
    return rgb((rr(a) + (rr(b) - rr(a)) * t).toInt(), (gg(a) + (gg(b) - gg(a)) * t).toInt(), (bb(a) + (bb(b) - bb(a)) * t).toInt())
}

object Col {
    val WHITE = rgb(235, 235, 235)
    val AMBER = rgb(255, 170, 0)
    val CYAN = rgb(0, 200, 255)
    val GREEN = rgb(40, 220, 90)
    val RED = rgb(255, 40, 40)
    val PINK = rgb(255, 60, 140)
    val GREY = rgb(110, 110, 120)
    val DGREY = rgb(40, 40, 50)
    val YELLOW = rgb(255, 230, 40)
    val BLUE = rgb(40, 110, 255)
    val VIOLET = rgb(170, 80, 255)
}

/** Tela 64x32 con le stesse primitive di Adafruit GFX usate dal firmware. */
class Canvas64 {
    val buf = IntArray(MW * MH)
    private var cx0 = 0
    private var cy0 = 0
    private var cx1 = MW - 1
    private var cy1 = MH - 1

    fun clip(x0: Int, y0: Int, x1: Int, y1: Int) { cx0 = x0; cy0 = y0; cx1 = x1; cy1 = y1 }
    fun noClip() { cx0 = 0; cy0 = 0; cx1 = MW - 1; cy1 = MH - 1 }
    fun fill(c: Int) { buf.fill(c) }

    fun px(x: Int, y: Int, c: Int) {
        if (x < cx0 || x > cx1 || y < cy0 || y > cy1) return
        buf[y * MW + x] = c
    }
    fun hline(x: Int, y: Int, w: Int, c: Int) { for (i in 0 until w) px(x + i, y, c) }
    fun vline(x: Int, y: Int, h: Int, c: Int) { for (i in 0 until h) px(x, y + i, c) }
    fun fillRect(x: Int, y: Int, w: Int, h: Int, c: Int) { for (j in 0 until h) hline(x, y + j, w, c) }
    fun drawRect(x: Int, y: Int, w: Int, h: Int, c: Int) { hline(x, y, w, c); hline(x, y + h - 1, w, c); vline(x, y, h, c); vline(x + w - 1, y, h, c) }

    fun line(x0i: Int, y0i: Int, x1i: Int, y1i: Int, c: Int) {
        var x0 = x0i; var y0 = y0i; var x1 = x1i; var y1 = y1i
        val steep = Math.abs(y1 - y0) > Math.abs(x1 - x0)
        if (steep) { var t = x0; x0 = y0; y0 = t; t = x1; x1 = y1; y1 = t }
        if (x0 > x1) { var t = x0; x0 = x1; x1 = t; t = y0; y0 = y1; y1 = t }
        val dx = x1 - x0
        val dy = Math.abs(y1 - y0)
        var err = dx / 2
        val ystep = if (y0 < y1) 1 else -1
        var y = y0
        for (x in x0..x1) {
            if (steep) px(y, x, c) else px(x, y, c)
            err -= dy
            if (err < 0) { y += ystep; err += dx }
        }
    }

    fun circle(x0: Int, y0: Int, r: Int, c: Int) {
        var f = 1 - r; var ddx = 1; var ddy = -2 * r; var x = 0; var y = r
        px(x0, y0 + r, c); px(x0, y0 - r, c); px(x0 + r, y0, c); px(x0 - r, y0, c)
        while (x < y) {
            if (f >= 0) { y--; ddy += 2; f += ddy }
            x++; ddx += 2; f += ddx
            px(x0 + x, y0 + y, c); px(x0 - x, y0 + y, c); px(x0 + x, y0 - y, c); px(x0 - x, y0 - y, c)
            px(x0 + y, y0 + x, c); px(x0 - y, y0 + x, c); px(x0 + y, y0 - x, c); px(x0 - y, y0 - x, c)
        }
    }

    private fun circleHelper(x0: Int, y0: Int, r: Int, corners: Int, deltaIn: Int, c: Int) {
        var f = 1 - r; var ddx = 1; var ddy = -2 * r; var x = 0; var y = r; var pxx = x; var pyy = y
        val delta = deltaIn + 1
        while (x < y) {
            if (f >= 0) { y--; ddy += 2; f += ddy }
            x++; ddx += 2; f += ddx
            if (x < y + 1) {
                if (corners and 1 != 0) vline(x0 + x, y0 - y, 2 * y + delta, c)
                if (corners and 2 != 0) vline(x0 - x, y0 - y, 2 * y + delta, c)
            }
            if (y != pyy) {
                if (corners and 1 != 0) vline(x0 + pyy, y0 - pxx, 2 * pxx + delta, c)
                if (corners and 2 != 0) vline(x0 - pyy, y0 - pxx, 2 * pxx + delta, c)
                pyy = y
            }
            pxx = x
        }
    }

    fun fillCircle(x0: Int, y0: Int, r: Int, c: Int) { vline(x0, y0 - r, 2 * r + 1, c); circleHelper(x0, y0, r, 3, 0, c) }
    fun fillRoundRect(x: Int, y: Int, w: Int, h: Int, r: Int, c: Int) {
        fillRect(x + r, y, w - 2 * r, h, c)
        circleHelper(x + w - r - 1, y + r, r, 1, h - 2 * r - 1, c)
        circleHelper(x + r, y + r, r, 2, h - 2 * r - 1, c)
    }

    // --------------------------------------------------------------- testo
    /** Font piccolo 3x5 (come TomThumb): y è la riga superiore. */
    fun txtS(x: Int, y: Int, s: String, c: Int) {
        var cx = x
        for (ch in s.uppercase()) {
            val g = Fonts.small[ch] ?: Fonts.small['?']!!
            for (r in 0 until 5) for (k in 0 until 3) if (g[r * 3 + k] == '#') px(cx + k, y + r, c)
            cx += 4
        }
    }

    /** Font 5x7 classico, con ingrandimento intero. */
    fun txtB(x: Int, y: Int, s: String, c: Int, size: Int = 1) {
        var cx = x
        for (ch in s) {
            val g = Fonts.big[ch] ?: Fonts.big[ch.uppercaseChar()] ?: Fonts.big['?']!!
            for (r in 0 until 7) for (k in 0 until 5) if (g[r * 5 + k] == '#') {
                if (size == 1) px(cx + k, y + r, c) else fillRect(cx + k * size, y + r * size, size, size, c)
            }
            cx += 6 * size
        }
    }

    fun wS(s: String) = s.length * 4
    fun wB(s: String, size: Int = 1) = s.length * 6 * size
    fun txtSR(xr: Int, y: Int, s: String, c: Int) = txtS(xr - wS(s) + 1, y, s, c)
    fun txtSC(y: Int, s: String, c: Int) = txtS((MW - wS(s)) / 2 + 1, y, s, c)
    fun txtBC(y: Int, s: String, c: Int, size: Int = 1) = txtB((MW - wB(s, size)) / 2 + 1, y, s, c, size)

    /** Scorrimento nella zona x0..x1: il testo entra dal bordo destro ed esce a sinistra (come il firmware). */
    fun marquee(x0: Int, x1: Int, y: Int, s: String, c: Int, big: Boolean, now: Long, speed: Int = 22, size: Int = 1, always: Boolean = false) {
        val w = if (big) wB(s, size) else wS(s)
        val span = x1 - x0 + 1
        clip(x0, 0, x1, MH - 1)
        if (w <= span && !always) {
            if (big) txtB(x0, y, s, c, size) else txtS(x0, y, s, c)
        } else {
            val period = span + w
            val off = ((now * speed / 1000) % period).toInt()
            val x = x1 + 1 - off
            if (big) txtB(x, y, s, c, size) else txtS(x, y, s, c)
        }
        noClip()
    }

    fun clampX(x: Int) = max(0, min(MW - 1, x))
}
