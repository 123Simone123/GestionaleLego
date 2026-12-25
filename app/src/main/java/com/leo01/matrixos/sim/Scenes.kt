package com.leo01.matrixos.sim

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Scala mobile, gatti alla finestra, lampione nella neve, lucciole, sopra le nuvole: stesso codice, passo per passo, di fx3.cpp nel firmware. */
class Scenes(private val cv: Canvas64) {
    private val pic = IntArray(MW * MH * 3)
    private val pif = PI.toFloat()

    private fun c01(v: Float) = v.coerceIn(0f, 1f)
    private fun ease(v0: Float): Float { val v = c01(v0); return v * v * (3 - 2 * v) }
    private fun lerp(a: Float, b: Float, k: Float) = a + (b - a) * k
    private fun fl(v: Float) = floor(v).toInt()
    private fun ce(v: Float) = ceil(v).toInt()
    private fun lap(now: Long, period: Int) = (now % period) * (2 * pif / period)
    private fun mx(a: Int, b: Int, k0: Float): Int {
        val k = c01(k0)
        return (lerp(rr(a).toFloat(), rr(b).toFloat(), k).toInt() shl 16) or (lerp(gg(a).toFloat(), gg(b).toFloat(), k).toInt() shl 8) or lerp(bb(a).toFloat(), bb(b).toFloat(), k).toInt()
    }
    private fun ink(x: Int, y: Int, c: Int, a0: Float) {
        if (x < 0 || y < 0 || x >= MW || y >= MH || a0 <= 0) return
        val a = min(a0, 1f)
        val p = (y * MW + x) * 3
        pic[p] = (pic[p] + (rr(c) - pic[p]) * a + 0.5f).toInt()
        pic[p + 1] = (pic[p + 1] + (gg(c) - pic[p + 1]) * a + 0.5f).toInt()
        pic[p + 2] = (pic[p + 2] + (bb(c) - pic[p + 2]) * a + 0.5f).toInt()
    }
    private val grid = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
    private fun base(x: Int, y: Int, c: Int) {
        val q = (grid[(y and 3) * 4 + (x and 3)] - 7.5f) * 0.42f
        for (i in 0..2) pic[(y * MW + x) * 3 + i] = (((c shr (16 - i * 8)) and 255) + q).coerceIn(0f, 255f).toInt()
    }
    private fun glow(cx: Float, cy: Float, r: Float, c: Int, a: Float) {
        for (y in fl(cy - r)..ce(cy + r)) for (x in fl(cx - r)..ce(cx + r)) {
            val d = ((x - cx) * (x - cx) + (y - cy) * (y - cy)) / (r * r)
            if (d < 1) ink(x, y, c, (1 - d) * (1 - d) * a)
        }
    }
    private fun show() { for (i in 0 until MW * MH) cv.buf[i] = rgb(pic[i * 3], pic[i * 3 + 1], pic[i * 3 + 2]) }

    // campana morbida exp(-q) da tabella, come nel firmware
    private val bellT = FloatArray(132) { exp(-it / 16f) }
    private fun bell(q0: Float): Float { if (q0 > 8) return 0f; val q = q0 * 16; val i = q.toInt(); return bellT[i] + (bellT[i + 1] - bellT[i]) * (q - i) }
    private fun bump(v: Float, w: Float) = bell(v * v / (w * w))

    // fondali fermi: calcolati una volta quando la scena entra in campo
    private val back = IntArray(MW * MH * 3)
    private var backOf = 0
    private fun backReady(id: Int): Boolean { if (backOf != id) return false; back.copyInto(pic); return true }
    private fun backSave(id: Int) { pic.copyInto(back); backOf = id }

    // punto più piccolo di un LED: la luce si divide tra i quattro vicini
    private fun spark(x: Float, y: Float, c: Int, a: Float) {
        val ix = fl(x); val iy = fl(y); val fx = x - ix; val fy = y - iy
        ink(ix, iy, c, (1 - fx) * (1 - fy) * a); ink(ix + 1, iy, c, fx * (1 - fy) * a)
        ink(ix, iy + 1, c, (1 - fx) * fy * a); ink(ix + 1, iy + 1, c, fx * fy * a)
    }
    private fun dice(a: Int, b: Int): Float {
        var h = a * 374761393 + b * 668265263
        h = (h xor (h ushr 13)) * 1274126177
        return ((h xor (h ushr 16)) and 0xFFFF) / 65536f
    }
    private fun frac(now: Long, period: Int) = (now % period) / period.toFloat()

    // il dito: posizione inseguita e forza `k` che sale in fretta e svanisce piano
    private class Touch { var x = 0f; var y = 0f; var tx = 0f; var ty = 0f; var k = 0f; var t = 0L; var last = 0L; var on = false }
    private fun press(q: Touch, x: Int, y: Int, now: Long) {
        q.tx = x.toFloat(); q.ty = y.toFloat(); q.t = now
        if (!q.on || q.k < 0.02f) { q.x = q.tx; q.y = q.ty }
        q.on = true
    }
    private fun follow(q: Touch, now: Long, hold: Int) {
        val dt = (now - q.last).coerceIn(0L, 100L) / 1000f
        q.last = now
        if (!q.on) return
        val down = now - q.t < hold
        q.k += ((if (down) 1f else 0f) - q.k) * min(1f, dt * (if (down) 6f else 1.8f))
        q.x += (q.tx - q.x) * min(1f, dt * 8); q.y += (q.ty - q.y) * min(1f, dt * 8)
        if (!down && q.k < 0.01f) { q.k = 0f; q.on = false }
    }

    // ---- volumi morbidi: capsule fuse tra loro (unione sfumata) con luce di bordo dall'alto a destra
    private class Cap(val ax: Float, val ay: Float, val ar: Float, val bx: Float, val by: Float, val br: Float, val c: Int)
    private class Look(val lo: Int, val rim: Int, val loA: Float, val rimA: Float, val rimAll: Float)
    private fun clay(p: Array<Cap>, k: Float, l: Look) {
        var x0 = 99f; var y0 = 99f; var x1 = -99f; var y1 = -99f
        for (q in p) {
            val r = max(q.ar, q.br) + 1
            x0 = min(x0, min(q.ax, q.bx) - r); x1 = max(x1, max(q.ax, q.bx) + r)
            y0 = min(y0, min(q.ay, q.by) - r); y1 = max(y1, max(q.ay, q.by) + r)
        }
        for (y in max(0, fl(y0))..min(MH - 1, ce(y1))) for (x in max(0, fl(x0))..min(MW - 1, ce(x1))) {
            var d = 99f; var nx = 0f; var ny = 0f; var c = p[0].c
            for (i in p.indices) {
                val q = p[i]
                val dx = q.bx - q.ax; val dy = q.by - q.ay; val l2 = dx * dx + dy * dy
                val t = if (l2 > 0.0001f) c01(((x - q.ax) * dx + (y - q.ay) * dy) / l2) else 0f
                val ex = x - q.ax - dx * t; val ey = y - q.ay - dy * t; val m = ex * ex + ey * ey; val far = lerp(q.ar, q.br, t) + d + k
                if (i > 0 && far > 0 && m >= far * far) continue
                val len = sqrt(m) + 0.0001f; val e = len - lerp(q.ar, q.br, t)
                val h = if (i > 0) c01(0.5f + 0.5f * (d - e) / k) else 1f
                if (h <= 0) continue
                d = lerp(d, e, h) - k * h * (1 - h)
                nx = lerp(nx, ex / len, h); ny = lerp(ny, ey / len, h)
                if (h >= 0.5f) c = q.c
            }
            val cov = c01(0.5f - d)
            if (cov <= 0) continue
            val edge = 1 - c01(-d / 3.2f)
            val lit = nx * 0.42f - ny * 0.91f
            c = mx(c, l.lo, c01(-lit) * edge * l.loA)
            c = mx(c, l.rim, max(l.rimAll, c01(lit * 1.2f + 0.1f)) * c01(edge * 3.2f - 2.1f) * l.rimA)
            ink(x, y, c, cov)
        }
    }

    // ==================================================== SCALA MOBILE
    // due sagome scure ferme, mentre il mondo luminoso corre verso il basso a sinistra; ciclo esatto di 12 s
    private class Trail(val at: Float, val lane: Float, val w: Float, val len: Float, val c: Int, val a: Float)
    private val trails = arrayOf(
        Trail(4f, 4.5f, 1.0f, 40f, 0xF0A84A, 0.70f), Trail(46f, 7.5f, 0.7f, 30f, 0x4AA8B8, 0.55f), Trail(22f, 11.0f, 1.5f, 46f, 0xFFE0A3, 0.62f), Trail(63f, 14.0f, 0.8f, 28f, 0xE08A78, 0.45f),
        Trail(38f, 17.0f, 1.2f, 44f, 0xF0A84A, 0.80f), Trail(74f, 20.0f, 0.8f, 34f, 0xFFE0A3, 0.70f), Trail(12f, 22.5f, 1.4f, 42f, 0xF0A84A, 0.72f), Trail(54f, 25.5f, 0.7f, 30f, 0x4AA8B8, 0.50f),
        Trail(30f, 33.0f, 1.0f, 36f, 0xF0A84A, 0.42f), Trail(68f, 36.5f, 0.8f, 30f, 0xB86A90, 0.30f), Trail(8f, 40.0f, 1.2f, 38f, 0xF0A84A, 0.34f), Trail(48f, 0.5f, 0.9f, 34f, 0xB86A90, 0.34f))
    private val sparks = arrayOf(
        Trail(6f, 2.5f, 0.45f, 8f, 0xFFE0A3, 0.35f), Trail(40f, 9.0f, 0.40f, 6f, 0xFFE0A3, 0.30f), Trail(70f, 13.0f, 0.45f, 9f, 0xF0A84A, 0.32f),
        Trail(25f, 44.0f, 0.45f, 8f, 0xFFE0A3, 0.30f), Trail(58f, 48.0f, 0.40f, 6f, 0x9AD0DA, 0.24f), Trail(84f, 6.0f, 0.40f, 7f, 0x9AD0DA, 0.26f))
    private val far = arrayOf(floatArrayOf(0.05f, -9f, 13f, 0.34f), floatArrayOf(0.25f, 7f, 11f, 0.26f), floatArrayOf(0.45f, -14f, 14f, 0.30f), floatArrayOf(0.66f, 2f, 12f, 0.32f), floatArrayOf(0.86f, -6f, 10f, 0.24f))
    private val farC = intArrayOf(0xB87038, 0x3A7C90, 0x8A4A66, 0xC08A4A, 0x4A5C9A)
    private val lane = intArrayOf(0, 2, 1, 0, 1, 2, 0, 2, 1, 0, 2, 1)   // velocità di ogni corsia, sfalsate tra vicine
    private fun streakOff(t: Trail, run: Float, period: Float): Float { val d = run - t.at; return d - floor(d / period) * period }
    private fun streak(t: Trail, u: Float, off: Float, period: Float): Float {
        var d = u + off
        if (d < 0) d += period else if (d >= period) d -= period
        if (d >= t.len) return 0f
        val k = d / t.len; val tail = 1 - k * k * (3 - 2 * k)
        return if (d < 2.5f) ease(d * 0.4f) * tail else tail
    }

    fun escalator(now: Long) {
        val ec = 0.922f; val es = 0.387f
        val q = (now % 12000) / 12000f; val mid = floatArrayOf(q * 160, q * 240, q * 320); val quick = q * 384   // corsie a 13, 20 e 27 px/s
        if (!backReady(1)) {
            for (y in 0 until MH) for (x in 0 until MW) {
                val k = c01((x * 0.55f + (MH - 1 - y) * 1.0f) / 66)
                base(x, y, if (k < 0.55f) mx(0x101A30, 0x24304C, k / 0.55f) else mx(0x24304C, 0x3D2E3A, (k - 0.55f) / 0.45f))
            }
            backSave(1)
        }
        for (i in far.indices) {
            var f = far[i][0] + q; f -= floor(f)
            val x = 80 - f * 96; val y = 13 - (x - 32) * 0.42f + far[i][1]
            glow(x, y, far[i][2], farC[i], far[i][3] * ease(f * 8) * ease((1 - f) * 8))
        }
        for (i in 0..1) {
            var f = q + i * 0.5f; f -= floor(f)
            val cx = 104 - f * 144; val a = 0.20f * ease(f * 6) * ease((1 - f) * 6)
            for (y in 0 until MH) for (x in 0 until MW) {
                val dx = x - cx; val dy = (y - 38) * 0.85f; val r2 = dx * dx + dy * dy
                if (r2 <= 23 * 23 || r2 >= 45 * 45) continue
                ink(x, y, if (i == 1) 0x6A7FB4 else 0xC08A5A, a * bump(sqrt(r2) - 34, 4.2f))
            }
        }
        val rail = 29.3f
        var flux = 0f
        for (i in 0 until 8) flux += streak(trails[i], 20f, streakOff(trails[i], mid[lane[i]], 80f), 80f) * trails[i].a
        flux = c01(flux * 0.55f)
        glow(28f, 15f, 19f, 0xE09A50, 0.34f + 0.16f * flux)
        for (i in 0 until 12) {
            val t = trails[i]; val reach = t.w * 4.2f; val off = streakOff(t, mid[lane[i]], 80f)
            for (x in 0 until MW) {
                val vx = x * es
                for (y in max(0, ce((t.lane - reach - vx) / ec))..min(MH - 1, fl((t.lane + reach - vx) / ec))) {
                    val m = streak(t, x * ec - y * es, off, 80f)
                    if (m <= 0) continue
                    val d = vx + y * ec - t.lane
                    ink(x, y, t.c, (bump(d, t.w) + 0.28f * bump(d, t.w * 2.4f)) * m * t.a)
                }
            }
        }
        val roll = q * 221.3f
        for (x in 0 until MW) {
            var p = (x + roll) / 22.13f; p -= floor(p)
            val post = bump((p - 0.5f) * 22.13f, 0.7f)
            var h = (x + roll) / 36.883f; h = (h - floor(h) - 0.5f) * 36.883f
            val shine = bump(h, 7f)
            val top = 29.2f - floor((x - 22.0f) / 11) * 4.62f
            for (y in 0 until MH) {
                val d = x * es + y * ec - rail
                if (d > 0) { ink(x, y, 0x0E1626, 0.46f * c01(d)); if (post > 0) ink(x, y, 0x5A7898, 0.30f * post * c01(d)) }
                if (d > -5.1f && d < 5.1f) {
                    ink(x, y, 0xC78230, bump(d, 1.8f) * (0.26f + 0.26f * shine))
                    ink(x, y, mx(0xD9933B, 0xFFE0A3, shine), bump(d, 0.62f) * (0.62f + 0.38f * shine))
                }
                val e = y - top
                if (e > -1) {
                    ink(x, y, mx(0x26304A, 0x101626, e / 7), c01((e + 1) * 0.6f) * 0.82f)
                    if (e < 2.2f) ink(x, y, mx(0x7A5226, 0xF0B66A, shine), bump(e, 0.75f) * (0.45f + 0.45f * shine))
                }
            }
        }
        for (t in sparks) {
            val off = streakOff(t, quick, 96f)
            for (x in 0 until MW) {
                val vx = x * es
                for (y in max(0, ce((t.lane - 1.3f - vx) / ec))..min(MH - 1, fl((t.lane + 1.3f - vx) / ec)))
                    ink(x, y, t.c, bump(vx + y * ec - t.lane, t.w) * streak(t, x * ec - y * es, off, 96f) * t.a * 1.4f)
            }
        }
        // le due sagome, sempre per ultime
        val ay = 0.2f * sin(lap(now, 4000)); val by = 0.2f * sin(lap(now, 4000) + 1.9f); val sw = 0.18f * sin(lap(now, 6000))
        val c1 = 0x0C101C; val c2 = 0x090D17; val rimA = 0.72f + 0.28f * flux
        val sh = Look(0x070A12, mx(0xC08848, 0xF0B66A, flux), 0.5f, rimA, 0.30f); val ar = Look(0x070A12, 0xB07A40, 0.3f, 0.55f * rimA, 0.10f)
        val ax = 25.6f + sw; val bx = 29.9f + sw
        clay(arrayOf(
            Cap(ax + 2.3f, 18.6f, 1.5f, ax + 2.4f, 33f, 2.4f, c2),
            Cap(ax - 0.5f, 33f, 2.6f, ax - 0.2f, 22.5f, 2.3f, c2),
            Cap(ax - 0.2f, 22.5f, 2.3f, ax - 0.1f, 16.0f + ay, 2.65f, c1),
            Cap(ax - 1.5f, 14.9f + ay, 1.4f, ax + 0.6f, 13.7f + ay, 1.55f, c1),
            Cap(ax + 0.3f, 13.6f + ay, 1.75f, ax + 0.6f, 11.6f + ay, 1.7f, c1),
            Cap(ax + 0.4f, 8.9f + ay, 2.15f, ax + 1.0f, 10.0f + ay, 1.95f, c1)), 0.8f, sh)
        clay(arrayOf(
            Cap(bx + 0.9f, 33f, 2.5f, bx + 0.6f, 24.5f, 2.15f, c2),
            Cap(bx + 0.6f, 24.5f, 2.15f, bx + 0.6f, 18.6f + by, 2.5f, c1),
            Cap(bx + 0.4f, 16.4f + by, 1.35f, bx + 2.0f, 17.6f + by, 1.45f, c1),
            Cap(bx + 0.7f, 16.4f + by, 1.7f, bx + 0.5f, 14.5f + by, 1.6f, c1),
            Cap(bx + 0.6f, 11.8f + by, 2.05f, bx - 0.1f, 12.9f + by, 1.85f, c1)), 0.8f, sh)
        clay(arrayOf(Cap(ax + 1.2f, 16.5f + ay, 1.3f, bx + 1.0f, 18.4f + by, 1.3f, c1), Cap(bx + 1.0f, 18.4f + by, 1.3f, bx + 2.7f, 20.9f + by, 1.05f, c1)), 0.8f, ar)
        clay(arrayOf(Cap(bx - 0.6f, 21.5f + by, 1.15f, ax - 0.6f, 22.5f + ay, 1.15f, c1), Cap(ax - 0.6f, 22.5f + ay, 1.15f, ax - 2.1f, 20.7f + ay, 0.95f, c1)), 0.8f, ar)
        show()
    }

    // ============================================ GATTI ALLA FINESTRA
    // due gatti seduti di spalle guardano la pioggia sulla città: sagome, code, respiro e un orecchio ogni tanto
    private val paneTap = Touch()
    fun catsTap(x: Int, y: Int, now: Long) = press(paneTap, x, y, now)
    private val winStars = intArrayOf(10, 5, 18, 9, 27, 4, 36, 6, 55, 14, 13, 14)
    private val bokeh = floatArrayOf(9f, 23.2f, 2.6f, 17f, 24.4f, 2.1f, 31f, 23.0f, 2.4f, 47f, 24.0f, 2.8f, 55f, 22.6f, 2.2f)
    private fun catsBack() {
        for (y in 0 until MH) for (x in 0 until MW) {
            if (y >= 26) {
                val d = (x - 45) / 30.0f
                base(x, y, if (y == 26) mx(0x3B4F72, 0x526A91, 1 - d * d) else mx(0x2A2738, 0x15131D, (y - 27) / 4.0f))
            } else if (x < 5 || x > 58 || y < 2) {
                base(x, y, mx(0x15131D, 0x211D2B, if (x < 5) x / 4.0f else if (x > 58) (63 - x) / 4.0f else 0.5f))
            } else {
                val k = (y - 2) / 23.0f
                base(x, y, if (k < 0.5f) mx(0x0A1124, 0x172745, k * 2) else mx(0x172745, 0x263B5E, k * 2 - 1))
            }
        }
        for (y in 2 until 26) for (x in 5 until 59) {
            val dx = x - 49f; val dy = y - 7f; val q = dx * dx + dy * dy
            ink(x, y, 0x6F8FC0, 0.34f * bell(q / 70))
            val disc = c01(3.5f - sqrt(q)); val cut = c01(3.3f - sqrt((dx + 1.7f) * (dx + 1.7f) + (dy + 0.9f) * (dy + 0.9f)))
            ink(x, y, 0xF2E8CC, disc * (1 - cut) * 0.95f)
        }
    }
    private fun catTail(x0: Float, y0: Float, a0: Float, curl: Float, len: Float, wave: Float, amp: Float, r: Float, c: Int, l: Look) {
        var x = x0; var y = y0
        clay(Array(8) { i ->
            val a = a0 + curl * i + amp * (0.25f + i * 0.125f) * sin(wave - i * 0.55f)
            val nx = x + cos(a) * len; val ny = y + sin(a) * len
            Cap(x, y, r - i * 0.05f, nx, ny, r - (i + 1) * 0.05f, c).also { x = nx; y = ny }
        }, 0.6f, l)
    }
    private fun catBack(cx: Float, w: Float, slim: Float, tilt: Float, br: Float, earL: Float, earR: Float, c: Int, l: Look) {
        val hx = cx + tilt; val sy = 19.0f - br
        clay(arrayOf(
            Cap(cx - w * 0.38f, 23.4f, w * 0.60f, cx + w * 0.38f, 23.4f, w * 0.60f, c),
            Cap(cx, 22.0f, w * 0.74f, cx, sy, slim, c),
            Cap(cx, sy - 1.5f, slim * 0.72f, hx, 15.2f, 2.0f, c)), 0.9f, l)
        clay(arrayOf(
            Cap(hx - 2.3f, 12.7f, 1.15f, hx - 2.9f - earL * 0.7f, 10.3f + earL * 0.9f, 0.45f, c),
            Cap(hx + 2.3f, 12.7f, 1.15f, hx + 2.9f + earR * 0.7f, 10.3f + earR * 0.9f, 0.45f, c),
            Cap(hx - 1.35f, 14.1f, 2.25f, hx + 1.35f, 14.1f, 2.25f, c)), 0.5f, l)
    }
    private val warm = Look(0x120C0C, 0xA67C52, 0.5f, 0.95f, 0.42f)
    private val moon = Look(0x080B14, 0x6F85AC, 0.5f, 1.0f, 0.36f)
    private val warmTail = Look(0x120C0C, 0xA67C52, 0.3f, 0.85f, 0.45f)
    private val moonTail = Look(0x080B14, 0x6F85AC, 0.3f, 0.9f, 0.45f)
    fun cats(now: Long) {
        follow(paneTap, now, 1500)
        if (!backReady(2)) { catsBack(); backSave(2) }
        for (i in 0 until 6) { val s = 0.5f + 0.5f * sin(lap(now, 5200 + i * 870) + i * 2); ink(winStars[i * 2], winStars[i * 2 + 1], 0xC8D6F0, 0.22f + 0.38f * s) }
        for (i in 0 until 5) {
            val s = 0.85f + 0.15f * sin(lap(now, 6100 + i * 1130) + i)
            glow(bokeh[i * 3], bokeh[i * 3 + 1], bokeh[i * 3 + 2] + 0.8f, if (i and 1 == 1) 0x7E5C38 else 0xB88648, 0.85f * s)
        }
        for (i in 0 until 16) {
            val per = 3300 + i * 190; val at = now + i * 1717
            val p = frac(at, per); val x0 = 6 + dice(i, (at / per).toInt()) * 64; val a = 0.12f + 0.08f * dice(i, 77)
            for (k in 0 until 6) {
                val y = p * 32 - 3 - k * 0.8f; val x = x0 - (p * 32 - k * 0.8f) * 0.42f
                if (x > 5 && x < 57.5f && y > 2 && y < 24.5f) spark(x, y, 0x8FAEDC, a * (1.2f - k * 0.17f))
            }
        }
        if (paneTap.k > 0) {
            val x = paneTap.x.coerceIn(7f, 56f); val y = paneTap.y.coerceIn(4f, 22f); val k = paneTap.k * (0.8f + 0.2f * sin(lap(now, 700)))
            glow(x, y, 3.4f, 0xBFD4F4, 0.30f * k)
            for (d in 1..2) { val a = k * (if (d == 1) 0.55f else 0.2f); spark(x + d, y, 0xDCE8FF, a); spark(x - d, y, 0xDCE8FF, a); spark(x, y + d, 0xDCE8FF, a); spark(x, y - d, 0xDCE8FF, a) }
            spark(x, y, 0xFFFFFF, k)
        }
        for (y in 2 until 26) ink(31, y, 0x182133, 0.75f)
        val look = paneTap.k * 0.6f
        val tA = look * ((paneTap.x - 24) / 10).coerceIn(-1f, 1f); val tB = look * ((paneTap.x - 37) / 10).coerceIn(-1f, 1f)
        val bA = 0.25f * sin(lap(now, 4100)); val bB = 0.25f * sin(lap(now, 3700) + 2.1f)
        val eA = bump((now % 9300).toFloat() - 4000, 170f); val eB = bump((now % 7700).toFloat() - 2600, 160f)
        for (x in 17 until 45) ink(x, 27, 0x0A0810, 0.55f * max(bump(x - 24f, 5f), bump(x - 37f, 4.4f)))
        catTail(20.5f, 25.6f, pif * 0.98f, 0.22f, 1.45f, lap(now, 6500), 0.42f, 1.15f, 0x3A281E, warmTail)
        catTail(40.6f, 25.4f, 0.10f, 0.16f + 0.05f * sin(lap(now, 8300) + 1), 1.45f, lap(now, 8300), 0.34f, 1.0f, 0x161D2D, moonTail)
        catBack(24f, 5.6f, 3.5f, tA + 0.12f * sin(lap(now, 13000)), bA, eA, 0f, 0x2A1D18, warm)
        for (i in 0 until 3) for (x in 21 until 28) ink(x, 18 + i * 2, 0x140D0C, 0.55f * bump(x - 24f, 1.5f + i * 0.5f))
        catBack(37f, 4.9f, 3.0f, tB - 0.4f + 0.12f * sin(lap(now, 11000)), bB, 0f, eB, 0x111724, moon)
        show()
    }

    // ========================================== LAMPIONE NELLA NEVE
    private val gust = Touch()
    fun snowTap(x: Int, y: Int, now: Long) = press(gust, x, y, now)
    private val cone = IntArray(MW * MH)
    private val lampX = 28.5f
    private val pines = floatArrayOf(47f, 17f, 3.2f, 52f, 13f, 4.2f, 57.5f, 16f, 3.4f, 62f, 11f, 4.6f, 43f, 21f, 2.2f, 4f, 19f, 3.4f)
    private fun snowTop(x: Int) = 26.9f - 2.0f * bump(x - 22f, 5f) - 1.2f * bump(x - 52f, 9f) - 0.7f * bump(x - 3f, 6f) - 0.4f * sin(x * 0.21f)
    private fun snowBack() {
        for (y in 0 until MH) for (x in 0 until MW) {
            val k = y / 25.0f; val dy = y - 9.5f; val w = 2.2f + max(0.0f, dy) * 0.62f; val d = x - lampX
            var l = if (dy > 0) bell(d * d / (w * w)) * (0.62f - 0.013f * dy) else 0f
            l = max(l, 0.75f * bell((d * d + (y - 8) * (y - 8)) / 26))
            cone[y * MW + x] = (c01(l) * 255).toInt()
            base(x, y, if (k < 0.5f) mx(0x080F20, 0x121E38, k * 2) else mx(0x121E38, 0x1E2E4E, k * 2 - 1))
        }
        for (i in 0 until 6) {
            val px = pines[i * 3]; val top = pines[i * 3 + 1]
            for (y in top.toInt() until 28) for (x in 0 until MW) {
                val g = (y - top) / (27 - top); val step = (y - top.toInt()) % 4 * 0.28f
                ink(x, y, 0x0B1424, c01(pines[i * 3 + 2] * g + step + 0.3f - abs(x - px)) * 0.9f)
            }
        }
        for (x in 36 until MW) { ink(x, 23, 0x0B1424, 0.85f); if (x % 4 == 0) for (y in 23 until 28) ink(x, y, 0x0B1424, 0.85f) }
        for (x in 0 until MW) {
            val top = snowTop(x)
            for (y in 24 until MH) {
                val e = y - top; val a = c01(e + 0.5f)
                if (a <= 0) continue
                ink(x, y, mx(0x7389AC, 0x344666, e / 4.5f), a)
                ink(x, y, mx(0xC9A672, 0x6F5A42, e / 4.5f), a * 0.95f * bump(x - lampX, 11f))
            }
        }
    }
    private val iron = Look(0x080C16, 0xC08A4A, 0.3f, 0.70f, 0.12f)
    private val post = 0x0D121D.let { c -> arrayOf(
        Cap(22f, 25.6f, 1.5f, 22f, 23.6f, 0.9f, c), Cap(22f, 24f, 0.75f, 22f, 6f, 0.6f, c), Cap(22f, 6f, 0.6f, 23.4f, 3.4f, 0.55f, c),
        Cap(23.4f, 3.4f, 0.55f, 26.2f, 2.7f, 0.5f, c), Cap(26.2f, 2.7f, 0.5f, 28.5f, 4.2f, 0.5f, c)) }
    fun snow(now: Long) {
        follow(gust, now, 500)
        if (!backReady(3)) { snowBack(); backSave(3) }
        val glowK = 1 + 0.04f * sin(lap(now, 5300)) + 0.35f * gust.k
        for (y in 0 until 27) for (x in 8 until 52) if (cone[y * MW + x] > 3) ink(x, y, 0xF0AC58, cone[y * MW + x] * (0.74f / 255) * glowK)
        clay(post, 0.6f, iron)
        for (y in 6..10) for (x in 25..32) {
            val half = 1.9f - (y - 6) * 0.18f
            ink(x, y, mx(0xF2A84B, 0xFFE4A8, 1.15f - abs(x - lampX) * 0.35f - abs(y - 8f) * 0.16f), c01(half + 0.5f - abs(x - lampX)))
        }
        for (x in 25..32) { ink(x, 5, 0x0D121D, c01(2.9f - abs(x - lampX))); ink(x, 4, 0x0D121D, c01(1.6f - abs(x - lampX))); ink(x, 11, 0x0D121D, c01(1.4f - abs(x - lampX)) * 0.8f) }
        val wind = 2.6f * sin(lap(now, 17000)) + 1.2f * sin(lap(now, 7300) + 1)
        for (i in 0 until 58) {
            val z = if (i < 28) 0 else if (i < 48) 1 else 2
            val per = (if (z == 0) 12500 else if (z == 1) 7600 else 5000) + i * 83; val at = now + i * 2647
            val p = frac(at, per); val end = if (z == 0) 27f else if (z == 1) 29f else 32f
            var y = p * (end + 2) - 2
            var x = dice(i, (at / per).toInt()) * 76 - 8 + p * (z * 2 + 2) + wind * (0.4f + z * 0.35f) * (0.3f + 0.7f * p) + (0.5f + z * 0.3f) * sin(lap(now, 2900 + i * 61) + i)
            if (gust.k > 0) {
                val dx = x - gust.x; val dy = y - gust.y; val q = dx * dx + dy * dy; val f = gust.k * 5.5f * bell(q / 90); val l = sqrt(q) + 1.5f
                x += (dx / l + 0.5f) * f; y += dy / l * f * 0.7f
            }
            val cx = (x + 0.5f).toInt().coerceIn(0, MW - 1); val cy = (y + 0.5f).toInt().coerceIn(0, MH - 1)
            val l = cone[cy * MW + cx] / 255.0f; val a = (if (z == 0) 0.34f else if (z == 1) 0.60f else 0.85f) * (1 + 0.5f * l) * ease(p * 12) * ease((1 - p) * 9)
            val c = mx(0xC4D4EE, 0xFFE09A, l * 1.7f)
            spark(x, y, c, a)
            if (z == 2) spark(x + 0.45f, y + 0.3f, c, a * 0.55f)
        }
        show()
    }

    // ====================================================== LUCCIOLE
    private val lure = Touch()
    fun firefliesTap(x: Int, y: Int, now: Long) = press(lure, x, y, now)
    private val shore = 22
    private val slide = FloatArray(MH)
    private fun lakeBack() {
        for (y in 0 until shore) for (x in 0 until MW) { val k = y / 21.0f; base(x, y, if (k < 0.6f) mx(0x060D1A, 0x0E1C2E, k / 0.6f) else mx(0x0E1C2E, 0x22394A, (k - 0.6f) / 0.4f)) }
        for (row in 0..1) for (i in 0 until (if (row == 1) 13 else 15)) {
            val near = row == 1
            val cx = i * (if (near) 5.5f else 4.6f) + dice(i, 31 + row) * 2.2f - 1.5f; val side = c01(abs(cx - 32) / 30)
            val top = if (near) 19.6f - side * 4.6f - dice(i, 47) * 2.6f else 19.4f - dice(i, 59) * 2.8f; val half = if (near) 2.5f + side * 0.6f else 1.9f
            if (near && side < 0.30f) continue
            val c = if (near) mx(0x0D1824, 0x04070D, side * 1.5f) else 0x0D1A26
            for (y in max(0, top.toInt()) until shore) for (x in 0 until MW) {
                val g = (y - top) / (shore - top); val notch = ((y - top.toInt()) and 1) * 0.45f * g
                ink(x, y, c, c01(half * g + notch + 0.45f - abs(x - cx)))
            }
        }
        for (x in 0 until MW) ink(x, shore - 1, 0x1E3844, 0.45f * bump(x - 32f, 17f))
        for (y in shore until MH) for (x in 0 until MW) {
            val m = max(0, shore - 1 - ((y - shore) * 1.7f).toInt())
            for (i in 0..2) pic[(y * MW + x) * 3 + i] = pic[(m * MW + x) * 3 + i]
            ink(x, y, 0x0C2230, 0.42f)
        }
    }
    fun fireflies(now: Long) {
        follow(lure, now, 2600)
        if (!backReady(4)) { lakeBack(); backSave(4) }
        val w1 = lap(now, 9100); val w2 = lap(now, 13700); val w3 = lap(now, 4300)
        for (y in shore until MH) {
            val d = (y - shore).toFloat(); val row = sin(d * 1.25f - w3)
            slide[y] = (0.35f + d * 0.11f) * sin(d * 1.5f + w3 * 2)
            for (x in 0 until MW) {
                val v = row * sin(x * (0.30f - d * 0.012f) + w1 + d * 0.8f) + 0.5f * sin(x * 0.13f - w2 + d * 1.7f)
                if (v > 0) ink(x, y, 0x3C6474, v * (0.10f + d * 0.012f))
            }
        }
        for (i in 0 until 13) {
            val p1 = lap(now, 23000 + i * 1370) + i * 1.7f; val p2 = lap(now, 31000 - i * 890) + i * 2.9f; val p3 = lap(now, 9700 + i * 410) + i
            var x = 4 + i * 4.7f + 7.0f * sin(p1) + 3.2f * sin(p2) + 0.9f * sin(p3)
            var y = 13.2f + (i * 5 % 7 - 3) * 1.2f + 3.4f * sin(p2 + 1.3f) + 1.8f * cos(p1 * 2) + 0.7f * cos(p3)
            var s = sin(lap(now, 4300 + i * 370) + i * 2.4f)
            if (lure.k > 0) {
                val dx = x - lure.x; val dy = y - lure.y; val k = lure.k * bell((dx * dx + dy * dy) / 330); val a = (if (i and 1 == 1) 1 else -1) * lap(now, 3100 + i * 230) + i * 2.1f; val r = 3.2f + i % 4 * 0.9f
                x = lerp(x, lure.x + r * 1.35f * cos(a), ease(k * 1.5f)); y = lerp(y, lure.y + r * 0.8f * sin(a), ease(k * 1.5f))
                s = lerp(s, 0.75f + 0.25f * s, k)
            }
            s = (s + 0.75f) / 1.75f
            val g = if (s > 0) s * s * s else 0f; val lum = 0.05f + 0.95f * g
            val c = if (i % 3 == 0) 0xC9E85A else 0xFFE678
            if (y < shore) {
                val ry = shore + (shore - y) * 0.42f
                for (yy in shore until MH) {
                    val a = 0.62f * g * bump(yy - ry, 2.6f) * (0.72f + 0.28f * sin(yy * 2.1f - w3 * 3 + i))
                    if (a > 0.01f) { spark(x + slide[yy], yy.toFloat(), c, a); ink(fl(x + slide[yy] + 1.5f), yy, c, a * 0.18f); ink(fl(x + slide[yy] - 0.5f), yy, c, a * 0.18f) }
                }
            }
            glow(x, y, 3.4f, mx(0xA8B040, c, 0.6f), 0.55f * g)
            glow(x, y, 1.5f, c, 0.75f * g)
            spark(x, y, mx(c, 0xFFFFF0, g * 0.55f), lum)
        }
        show()
    }

    // ============================================= SOPRA LE NUVOLE
    // ora d'oro dipinta a tempera: ogni nuvola è un mucchio di cupole morbide illuminate dal sole in alto a sinistra
    private val sky = Touch()
    private var starT = 0L
    private var starX = 0f
    private var starY = 0f
    private var starOn = false
    fun cloudsTap(x: Int, y: Int, now: Long) {
        if (y < 13) { if (!starOn || now - starT > 700) { starX = x.toFloat(); starY = y.toFloat(); starT = now; starOn = true } }
        else press(sky, x, y, now)
    }
    private val towers = arrayOf(
        floatArrayOf(1f, -18.0f, 2.9f, -2.2f, -15.6f, 3.4f, 3.4f, -14.6f, 3.3f, -5.2f, -11.6f, 3.6f, 0.6f, -11.4f, 4.6f, 6.0f, -10.0f, 3.7f, -8.0f, -6.6f, 4.0f, 8.6f, -5.6f, 4.0f, -2.6f, -6.4f, 5.0f, 4.0f, -5.4f, 4.6f, -11.0f, -2.6f, 3.2f),
        floatArrayOf(-1f, -13.8f, 2.8f, 2.2f, -12.0f, 3.0f, -4.0f, -10.4f, 3.3f, 0.8f, -8.6f, 4.1f, 5.4f, -7.6f, 3.4f, -7.4f, -5.6f, 3.6f, -2.4f, -4.8f, 4.4f, 3.8f, -4.0f, 4.2f, 9.0f, -3.0f, 3.2f, -11.0f, -2.2f, 2.8f, 12.0f, -1.6f, 2.4f))
    private val heaps = arrayOf(
        floatArrayOf(-1.5f, -8.6f, 3.4f, 3.4f, -7.4f, 3.7f, -5.4f, -5.6f, 3.8f, 0.6f, -4.6f, 4.8f, 7.6f, -4.4f, 3.8f, -9.6f, -2.6f, 3.2f, -3.6f, -1.8f, 3.8f, 4.6f, -1.4f, 4.0f),
        floatArrayOf(2.0f, -6.4f, 3.2f, -2.8f, -5.2f, 3.6f, 6.0f, -4.2f, 3.4f, 1.4f, -3.0f, 4.0f, -7.0f, -2.6f, 3.2f, 9.8f, -1.8f, 2.8f, -3.0f, -0.8f, 3.4f, 5.0f, -0.4f, 3.4f),
        floatArrayOf(-3.0f, -9.6f, 3.0f, 0.8f, -8.0f, 3.8f, -6.0f, -6.2f, 3.6f, 5.4f, -5.0f, 3.9f, -1.0f, -4.2f, 4.7f, -9.4f, -2.2f, 3.2f, 9.6f, -2.0f, 3.1f, 3.0f, -0.8f, 3.8f))
    private val gouache = intArrayOf(0x4E5E91, 0x6779AD, 0xDA9991, 0xFAD1A2, 0xFFF0CE).let { k ->
        IntArray(64) { i -> val p = i * 4 / 63.0f; val a = min(3, p.toInt()); mx(k[a], k[a + 1], ease((p - a - 0.18f) / 0.64f)) }
    }
    private val grain = intArrayOf(-7, 1, -5, 3, 5, -3, 7, -1, -4, 4, -6, 2, 6, -2, 0, -5)
    private fun cloudsBack() {
        for (y in 0 until MH) for (x in 0 until MW) {
            val k = y / 25.0f
            val c = if (k < 0.36f) mx(0x1B3C73, 0x3C72A8, k / 0.36f) else if (k < 0.70f) mx(0x3C72A8, 0x8FB2C9, (k - 0.36f) / 0.34f) else mx(0x8FB2C9, 0xE6BD9E, (k - 0.70f) / 0.30f)
            base(x, y, mx(c, 0xF6D8AE, 0.22f * bell((x * x + (y - 4) * (y - 4)).toFloat() / 700)))
        }
    }
    private fun puff(cx: Float, cy: Float, r: Float, mid: Float, wide: Float, top: Float, bottom: Float, haze: Float, mist: Int) {
        val ir = 1 / r; val iw = 1 / wide; val ih = 1 / (bottom - top); val rr = (r + 0.5f) * (r + 0.5f); val ri = max(0.0f, r - 0.5f); val r2 = ri * ri
        for (y in max(0, fl(cy - r))..min(MH - 1, min(ce(cy + r), bottom.toInt()))) {
            val dy = y - cy; val h = (y - top) * ih; val soft = ease((bottom - y) * 0.40f)
            for (x in max(0, fl(cx - r))..min(MW - 1, ce(cx + r))) {
                val dx = x - cx; val q = dx * dx + dy * dy
                if (q >= rr) continue
                val cov = if (q <= r2) 1f else r + 0.5f - sqrt(q)
                var v = 0.70f - 0.31f * (dx * 0.6f + dy * 0.8f) * ir - 0.46f * h - 0.20f * (x - mid) * iw + grain[(y and 3) * 4 + (x and 3)] * 0.004f
                if (sky.k > 0) { val ex = x - sky.x; val ey = y - sky.y; v += 0.42f * sky.k * bell((ex * ex + ey * ey) / 38) }
                ink(x, y, mx(gouache[(c01(v) * 63).toInt()], mist, haze), cov * soft)
            }
        }
    }
    private fun veil(y0: Int, y1: Int, c: Int, a: Float) { for (y in y0..y1) for (x in 0 until MW) ink(x, y, c, a * (y - y0 + 1) / (y1 - y0 + 1)) }
    fun clouds(now: Long) {
        follow(sky, now, 700)
        if (!backReady(5)) { cloudsBack(); backSave(5) }
        for (i in 0..1) {
            val x = 78 - (frac(now, 160000) * 112 + i * 56 + 30) % 112f; val w = 0.35f * sin(lap(now, 19000) + i * 2); val t = towers[i]
            for (k in 0 until 11) puff(x + t[k * 3] + (if (k and 1 == 1) w else -w) * 0.6f, 27 + t[k * 3 + 1], t[k * 3 + 2], x, 12f, if (i == 1) 10.5f else 6f, 27f, 0.30f, 0xC9B4B8)
        }
        veil(18, 26, 0xE6BD9E, 0.42f)
        val leg = (now % 27000).toInt()
        if (leg < 16500) {
            val x = -8 + leg * 0.0065f; val y = 11.6f - leg * 0.00014f
            for (k in 0 until 19) spark(x - 4 - k, y + 0.1f + k * 0.0215f, 0xFFF4DC, 0.62f * (1 - k / 19.0f) * (1 - k / 19.0f))
            for (k in 0 until 6) spark(x - 3 + k, y - k * 0.02f, 0x2B2E42, if (k == 0 || k == 5) 0.75f else 1f)
            spark(x - 3, y - 1, 0x2B2E42, 0.85f)
            spark(x - 0.8f, y + 1, 0x2B2E42, 0.75f); spark(x + 0.2f, y + 0.6f, 0x2B2E42, 0.55f)
            spark(x + 1, y - 0.75f, 0xFFE6BE, 0.45f)
            val st = (leg % 1800).toFloat(); val fl = max(bump(st - 60, 45f), bump(st - 260, 45f))
            if (fl > 0) { glow(x - 0.8f, y + 1, 2.4f, 0xFFFFFF, 0.5f * fl); spark(x - 0.8f, y + 1, 0xFFFFFF, fl) }
        }
        for (i in 0 until 4) {
            val x = 82 - (frac(now, 75000) * 120 + i * 30 + 9) % 120f; val w = 0.35f * sin(lap(now, 14000 + i * 1700) + i); val h = heaps[i % 3]
            val by = if (i == 1) 29.5f else if (i == 3) 29f else 28f
            for (k in 0 until 8) puff(x + h[k * 3] + (if (k and 1 == 1) w else 0f), by + h[k * 3 + 1] - (if (k and 1 == 1) 0f else w * 0.5f), h[k * 3 + 2], x, 11f, by - 12, by + 1.5f, 0.05f, 0xE6BD9E)
        }
        veil(26, 31, 0x8E88B4, 0.70f)
        for (i in 0 until 9) {
            val x = 72 - (frac(now, 29000) * 90 + i * 10 + dice(i, 5) * 5) % 90f; val r = 3.4f + dice(i, 9) * 1.8f
            puff(x, 31.2f + dice(i, 13) * 1.6f + 0.35f * sin(lap(now, 15000 + i * 600) + i), r, x, 6f, 25f, 36f, 0.10f, 0xB9A6C6)
        }
        if (starOn) {
            val a = now - starT
            if (a > 900) starOn = false
            else if (a >= 0) { val p = a / 900.0f; val e = sin(p * pif); for (k in 0 until 9) spark(starX + p * 22 - k * 0.9f, starY + p * 8 - k * 0.33f, 0xFFF6DE, e * (1 - k / 9.0f) * 0.95f) }
        }
        show()
    }
}
