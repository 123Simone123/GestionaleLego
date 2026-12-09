package com.leo01.matrixos.sim

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private fun rnd(n: Int) = Random.nextInt(n)
private fun rnd(a: Int, b: Int) = Random.nextInt(a, b)
private fun sinf(v: Float) = sin(v)
private fun cosf(v: Float) = cos(v)
private fun rgb24(c: Long) = (c and 0xFFFFFF).toInt()
private fun rgb24(c: Int) = c and 0xFFFFFF

/** Porting in Kotlin degli screensaver del firmware (fx.cpp + fx2.cpp) per l'anteprima senza display. */
class Effects(private val cv: Canvas64) {
    var lavaPal = 0
    private var lastT = 0L
    private fun frameDt(now: Long): Float {
        val dt = if (lastT != 0L) (now - lastT) / 1000f else 0.03f
        lastT = now
        return dt.coerceIn(0f, 0.1f)
    }

    fun render(name: String, now: Long) {
        when (name) {
            "cats" -> cats(now)
            "escalator" -> escalator(now)
            "koi" -> koi(now)
            "jelly" -> jelly(now)
            "matrix" -> matrix(now)
            "aurora" -> aurora(now)
            "lava" -> lava(now)
            "ripples" -> ripples(now)
            "nebula" -> nebula(now)
            "plasma" -> plasma(now)
            "starfield" -> starfield(now)
            else -> fire()
        }
    }

    /** Tocchi e trascinamenti (ogni ~60 ms mentre il dito si muove), come fx2Tap nel firmware. */
    fun tap(name: String, xi: Int, yi: Int, now: Long) {
        val x = xi.coerceIn(0, MW - 1)
        val y = yi.coerceIn(0, MH - 1)
        when (name) {
            "cats" -> {
                if (laserUntil <= now) trailN = 0
                for (k in 3 downTo 1) { trailX[k] = trailX[k - 1]; trailY[k] = trailY[k - 1] }
                trailX[0] = x; trailY[0] = y
                if (trailN < 4) trailN++
                laserX = x; laserY = y; laserUntil = now + 2500
            }
            "koi" -> {
                val slot = rings.minByOrNull { it.t }!!
                if (slot.t == 0L || now - slot.t > 150) { slot.x = x; slot.y = y; slot.t = now }
                if (now - lastFood > 350) {
                    lastFood = now
                    val f = food.firstOrNull { !it.on } ?: food[0]
                    f.x = x.toFloat(); f.y = y.toFloat(); f.t = now; f.on = true
                }
            }
            "nebula" -> if (now - novaT > 500) { novaX = x; novaY = y; novaT = now }
            "jelly" -> jel.minByOrNull { abs(it.x - x) + abs(it.y - y) }?.ph = 0f
            "ripples" -> dropAt(x.coerceIn(1, MW - 2), y.coerceIn(1, MH - 2), 1200)
            "lava" -> if (balls.isNotEmpty()) balls[rnd(balls.size)].x = x.toFloat()
        }
    }

    // ------------------------------------------------------------- fire
    private val heat = IntArray(MW * (MH + 1))
    private val firePal = IntArray(37) { i ->
        val f = i / 36f
        rgb((f * 3f * 255).toInt(), ((f - 0.33f) * 2.2f * 255).toInt(), ((f - 0.8f) * 5f * 255).toInt())
    }
    private fun fire() {
        for (x in 0 until MW) heat[MH * MW + x] = if (rnd(100) < 85) 36 else 20 + rnd(16)
        for (y in 1..MH) for (x in 0 until MW) {
            val src = y * MW + x
            val r = rnd(4)
            val dx = (x - (r and 1) + 1 + MW) % MW
            val v = heat[src] - (if (r == 3) 2 else if (r > 0) 1 else 0)
            heat[(y - 1) * MW + dx] = if (v < 0) 0 else v
        }
        for (y in 0 until MH) for (x in 0 until MW) cv.px(x, y, firePal[heat[y * MW + x]])
    }

    // ----------------------------------------------------------- matrix
    private class Drop(var y: Float, var v: Float, var len: Int)
    private val drops = Array(MW) { Drop(-rnd(40).toFloat(), 8f + rnd(18), 4 + rnd(10)) }
    private fun matrix(now: Long) {
        val dt = frameDt(now)
        for (x in 0 until MW) {
            val d = drops[x]
            d.y += d.v * dt
            if (d.y - d.len > MH) { d.y = -rnd(20).toFloat(); d.v = 8f + rnd(18); d.len = 4 + rnd(10) }
            val hy = d.y.toInt()
            for (k in 0 until d.len) {
                val y = hy - k
                if (y < 0 || y >= MH) continue
                val v = 255 - k * 230 / d.len
                cv.px(x, y, if (k == 0) rgb(190, 255, 190) else rgb(0, v, v / 6))
            }
        }
    }

    // ----------------------------------------------------------- aurora
    // tende verticali ondeggianti: smeraldo in basso, ciano e viola in alto, pini nordici davanti
    private val pineX = intArrayOf(2, 9, 15, 22, 30, 37, 44, 51, 58, 63)
    private val pineH = intArrayOf(6, 4, 6, 5, 4, 6, 5, 6, 4, 5)
    private fun aurora(now: Long) {
        val t = now / 1000f
        cv.fill(rgb(2, 4, 14))
        for (i in 0 until 16) {
            val x = (i * 37 + 11) % MW; val y = (i * 13 + 3) % 14
            if (sinf(t * 2 + i) > 0.1f) cv.px(x, y, dim(Col.WHITE, 110))
        }
        val em = rgb24(0x10B981); val cy = rgb24(0x06B6D4); val vi = rgb24(0xA855F7)
        for (x in 0 until MW) {
            val yBase = 17 + sinf(x * 0.14f + t * 1.3f) * 3.5f + cosf(x * 0.07f - t * 0.8f) * 2.5f
            val h = 9 + 4 * sinf(x * 0.23f + t * 0.9f) + 2 * sinf(x * 0.51f - t * 1.7f)
            val shimmer = 0.7f + 0.3f * sinf(x * 0.6f + t * 4.0f)
            for (y in 0 until MH) {
                val d = yBase - y
                if (d < -1 || d > h) continue
                val k = (d / h).coerceIn(0f, 1f)
                val c = if (k < 0.5f) mix(em, cy, k * 2) else mix(cy, vi, (k - 0.5f) * 2)
                val inten = (if (d < 0) 0.5f else 1.0f - k * 0.75f) * shimmer
                cv.px(x, y, dim(c, (inten * 255).toInt()))
            }
        }
        for (i in 0 until 10) for (k in 0 until pineH[i]) cv.hline(pineX[i] - k / 2, 32 - pineH[i] + k, k / 2 * 2 + 1, rgb(8, 34, 24))
        cv.hline(0, 31, MW, rgb(30, 40, 50))
    }

    // ------------------------------------------------------------- lava
    private class Ball(var x: Float, var y: Float, var vx: Float, var vy: Float, val r: Float)
    private val balls = Array(5) { Ball(rnd(8, 56).toFloat(), rnd(4, 28).toFloat(), (rnd(20) - 10) / 4f, (rnd(20) - 10) / 3f, 4.5f + rnd(30) / 10f) }
    private val lavaColors = arrayOf(longArrayOf(0xFF6A00, 0xFFD000), longArrayOf(0x00A0FF, 0x80FFFF), longArrayOf(0x9B30FF, 0xFF60FF), longArrayOf(0x60FF00, 0xFFFF40))
    private fun lava(now: Long) {
        val dt = frameDt(now)
        for (b in balls) {
            b.vy += (if (b.y > 20) -6 else 6) * dt * 0.4f
            b.x += b.vx * dt; b.y += b.vy * dt
            if (b.x < 3 || b.x > 60) b.vx = -b.vx
            if (b.y < 2 || b.y > 30) b.vy = -b.vy * 0.8f
            b.vy = b.vy.coerceIn(-8f, 8f)
        }
        val p = lavaPal.coerceIn(0, 3)
        val base = rgb24(lavaColors[p][0])
        val hot = rgb24(lavaColors[p][1])
        for (y in 0 until MH) for (x in 0 until MW) {
            var s = 0f
            for (b in balls) { val dx = x - b.x; val dy = (y - b.y) * 1.3f; s += b.r * b.r / (dx * dx + dy * dy + 0.5f) }
            if (s > 1.6f) cv.px(x, y, if (s > 3) hot else base)
            else if (s > 1.0f) cv.px(x, y, dim(base, ((s - 1.0f) / 0.6f * 160).toInt()))
        }
        cv.hline(0, MH - 1, MW, dim(hot, 90))
    }

    // ---------------------------------------------------------- ripples
    private var wa = IntArray(MW * MH)
    private var wb = IntArray(MW * MH)
    private var nextDrop = 0L
    private fun dropAt(x: Int, y: Int, v: Int) {
        for (dy in -1..1) for (dx in -1..1) {
            val X = x + dx; val Y = y + dy
            if (X > 0 && X < MW - 1 && Y > 0 && Y < MH - 1) wa[Y * MW + X] = v
        }
    }
    private fun ripples(now: Long) {
        if (now > nextDrop) { nextDrop = now + 900 + rnd(1500); dropAt(rnd(4, 60), rnd(4, 28), 600 + rnd(500)) }
        for (y in 1 until MH - 1) for (x in 1 until MW - 1) {
            val i = y * MW + x
            var v = ((wa[i - 1] + wa[i + 1] + wa[i - MW] + wa[i + MW]) shr 1) - wb[i]
            v -= v shr 5
            wb[i] = v
        }
        val t = wa; wa = wb; wb = t
        for (y in 0 until MH) for (x in 0 until MW) {
            val v = wa[y * MW + x]
            val b = (40 + v / 3).coerceIn(0, 255)
            val g = (20 + v / 4).coerceIn(0, 255)
            val w = (v / 2 - 60).coerceIn(0, 255)
            cv.px(x, y, rgb(w, maxOf(g, w), maxOf(b, w)))
        }
    }

    // ----------------------------------------------------------- nebula
    private var novaX = 0
    private var novaY = 0
    private var novaT = 0L
    private fun nebula(now: Long) {
        val t = now / 1000f
        val vi = rgb24(0x6D28D9); val ma = rgb24(0xEC4899); val cy = rgb24(0x06B6D4)
        for (y in 0 until MH) for (x in 0 until MW) {
            val d = sqrt(((x - 32) * (x - 32) + (y - 16) * (y - 16) * 4).toFloat())
            val v1 = (sinf(x * 0.13f + t * 0.4f) + sinf((x + y) * 0.09f - t * 0.3f) + sinf(d * 0.18f - t * 0.5f) + 3) / 6
            val v2 = (sinf(y * 0.21f - t * 0.35f) + sinf((x - y) * 0.07f + t * 0.25f) + 2) / 4
            val cloud = ((v1 - 0.32f) * 2.4f).coerceIn(0f, 1f)
            val cyA = ((0.4f - v1) * 2.6f).coerceIn(0f, 1f)
            val c = mix(vi, ma, v2)
            cv.px(x, y, rgb(
                (rr(c) * cloud * 0.9f + rr(cy) * cyA * 0.6f + 4).toInt(),
                (gg(c) * cloud * 0.9f + gg(cy) * cyA * 0.6f + 2).toInt(),
                (bb(c) * cloud * 0.9f + bb(cy) * cyA * 0.6f + 14).toInt(),
            ))
        }
        for (i in 0 until 18) {
            val x = (i * 41 + 7) % MW; val y = (i * 23 + 5) % MH
            val v = 0.5f + 0.5f * sinf(t * 3 + i * 1.3f)
            if (v > 0.3f) cv.px(x, y, dim(Col.WHITE, (120 + v * 135).toInt()))
        }
        val ph = now % 7000
        if (ph < 700) {
            val x = (70 - ph / 8).toInt(); val y = (ph / 40).toInt()
            for (k in 0 until 6) cv.px(x + k, y - k / 2, dim(Col.WHITE, 255 - k * 40))
        }
        if (novaT != 0L && now - novaT < 1500) {
            val r = ((now - novaT) / 60).toInt()
            val v = (255 - (now - novaT) * 255 / 1500).toInt()
            cv.circle(novaX, novaY, r, dim(cy, v))
            cv.circle(novaX, novaY, r / 2, dim(Col.WHITE, v))
            cv.fillCircle(novaX, novaY, 1, Col.WHITE)
        }
    }

    // ----------------------------------------------------------- plasma
    private fun plasma(now: Long) {
        val t = now / 1000f
        for (y in 0 until MH) for (x in 0 until MW) {
            val v = sinf(x * 0.14f + t * 1.1f) + sinf(y * 0.18f - t * 0.9f) + sinf((x + y) * 0.11f + t * 0.7f) +
                sinf(sqrt(((x - 32) * (x - 32) + (y - 16) * (y - 16)).toFloat()) * 0.22f - t * 1.3f)
            cv.px(x, y, rgb((128 + 127 * sinf(v)).toInt(), (128 + 127 * sinf(v + 2.094f)).toInt(), (128 + 127 * sinf(v + 4.188f)).toInt()))
        }
    }

    // -------------------------------------------------------- starfield
    private class Star(var x: Float, var y: Float, var z: Float)
    private val stars = Array(60) { Star(rnd(-100, 100) / 10f, rnd(-100, 100) / 10f, rnd(1, 100) / 10f) }
    private fun starfield(now: Long) {
        val dt = frameDt(now)
        for (s in stars) {
            s.z -= dt * 4
            if (s.z < 0.2f) { s.x = rnd(-100, 100) / 10f; s.y = rnd(-100, 100) / 10f; s.z = 10f }
            val x = 32 + (s.x / s.z * 12).toInt()
            val y = 16 + (s.y / s.z * 12).toInt()
            if (x < 0 || x >= MW || y < 0 || y >= MH) { s.z = 0f; continue }
            val v = (255 - s.z * 22).coerceIn(40f, 255f).toInt()
            cv.px(x, y, rgb(v, v, 255))
        }
    }

    // ============================================================ GATTI
    // vista frontale: tigrato e tuxedo sul trespolo; il laser segue il dito e sfuma in 2,5 s
    private fun heart3(x: Int, y: Int, c: Int) {
        cv.px(x, y, c); cv.px(x + 2, y, c); cv.hline(x, y + 1, 3, c); cv.px(x + 1, y + 2, c)
    }
    private var laserX = 32
    private var laserY = 6
    private var laserUntil = 0L
    private val trailX = IntArray(4)
    private val trailY = IntArray(4)
    private var trailN = 0
    private val catStars = arrayOf(intArrayOf(4, 3), intArrayOf(11, 6), intArrayOf(7, 14), intArrayOf(16, 2), intArrayOf(27, 4), intArrayOf(45, 12),
        intArrayOf(58, 9), intArrayOf(61, 3), intArrayOf(53, 15), intArrayOf(2, 9), intArrayOf(14, 11), intArrayOf(38, 2))
    private fun sgn(v: Int) = if (v > 0) 1 else if (v < 0) -1 else 0

    private fun catTabby(ex: Int, ey: Int, blink: Boolean) {
        val b = rgb24(0x8C5832); val s = rgb24(0x6B4024); val w = rgb24(0xF5F2EE)
        cv.px(20, 8, b); cv.px(20, 9, b); cv.px(21, 9, b)
        cv.px(26, 8, b); cv.px(26, 9, b); cv.px(25, 9, b)
        cv.fillRect(20, 10, 7, 5, b)
        cv.px(22, 10, s); cv.px(24, 10, s); cv.px(23, 11, s)
        cv.fillRect(22, 13, 3, 2, w)
        cv.fillRect(20, 15, 7, 9, w)
        cv.vline(20, 15, 9, b); cv.vline(26, 15, 9, b)
        cv.px(20, 18, s); cv.px(26, 19, s)
        cv.hline(21, 24, 2, w); cv.hline(24, 24, 2, w)
        cv.px(19, 22, b); cv.px(18, 23, b); cv.px(18, 24, b); cv.px(19, 24, b)
        if (!blink) { cv.px(21 + ex, 12 + ey, rgb24(0xBEFF46)); cv.px(25 + ex, 12 + ey, rgb24(0xBEFF46)) }
    }
    private fun catTux(ex: Int, ey: Int, blink: Boolean) {
        val k = rgb24(0x181B24); val w = rgb24(0xF5F2EE)
        cv.px(35, 8, k); cv.px(35, 9, k); cv.px(36, 9, k)
        cv.px(41, 8, k); cv.px(41, 9, k); cv.px(40, 9, k)
        cv.fillRect(35, 10, 7, 5, k)
        cv.vline(38, 13, 2, w)
        cv.fillRect(35, 15, 7, 9, k)
        cv.fillRect(37, 15, 3, 8, w)
        cv.hline(36, 24, 2, w); cv.hline(39, 24, 2, w)
        cv.px(42, 24, k); cv.px(43, 23, k); cv.px(44, 22, k); cv.px(44, 21, k)
        if (!blink) { cv.px(36 + ex, 11 + ey, rgb24(0xBEFF46)); cv.px(40 + ex, 11 + ey, rgb24(0xBEFF46)) }
    }
    private fun cats(now: Long) {
        val t = now / 1000f
        cv.fill(rgb24(0x0A0E1E))
        cv.vline(31, 0, 22, rgb24(0x182238))
        catStars.forEachIndexed { i, p ->
            val v = 0.5f + 0.5f * sinf(t * 1.6f + i * 2.3f)
            cv.px(p[0], p[1], dim(rgb24(0xDCE6FF), (70 + v * 185).toInt()))
        }
        val m = rgb24(0xFFE047)
        cv.hline(50, 4, 2, m); cv.px(49, 5, m); cv.px(50, 5, m)
        cv.vline(49, 6, 2, m); cv.px(50, 6, m); cv.px(50, 7, m)
        cv.px(50, 8, m); cv.hline(50, 9, 3, m)
        cv.fillRoundRect(18, 22, 28, 7, 3, rgb24(0xDFC79E))
        cv.hline(20, 22, 24, rgb24(0xF2E2C4))
        cv.hline(20, 28, 24, rgb24(0x9C7E54))
        cv.fillRect(29, 29, 6, 2, rgb24(0x9C7E54))
        val left = laserUntil - now
        val a = if (left > 0) (left / 2500f).coerceIn(0f, 1f) else 0f
        var ex1 = 0; var ey1 = 0; var ex2 = 0; var ey2 = 0
        if (a > 0) { ex1 = sgn(laserX - 23); ey1 = sgn(laserY - 12); ex2 = sgn(laserX - 38); ey2 = sgn(laserY - 11) }
        catTabby(ex1, ey1, now % 3500 < 140)
        catTux(ex2, ey2, (now + 1700) % 3700 < 140)
        for (i in 0..1) {
            val p = (t * 0.25f + i * 0.5f) % 1f
            val x = (if (i == 1) 37 else 23) + (sinf(t * 2 + i) * 1.2f).roundToInt()
            heart3(x, 7 - (p * 7).toInt(), dim(rgb24(0xFF4D79), (255 * (1 - p)).toInt()))
        }
        if (a > 0) {
            for (k in 1 until trailN) cv.px(trailX[k], trailY[k], dim(rgb24(0x6E1426), (a * (220 - k * 50)).toInt()))
            val halo = dim(rgb24(0x6E1426), (a * 255).toInt())
            cv.px(laserX - 1, laserY, halo); cv.px(laserX + 1, laserY, halo); cv.px(laserX, laserY - 1, halo); cv.px(laserX, laserY + 1, halo)
            cv.px(laserX, laserY, dim(rgb24(0xFF2A4B), (a * 255).toInt()))
        }
    }

    // ===================================================== SCALA MOBILE
    private val escStars = arrayOf(intArrayOf(5, 2), intArrayOf(17, 5), intArrayOf(29, 1), intArrayOf(41, 4), intArrayOf(58, 2),
        intArrayOf(11, 8), intArrayOf(36, 7), intArrayOf(62, 6), intArrayOf(23, 9), intArrayOf(47, 9))
    private fun rampY(x: Int) = (30 - x * 20f / 63).roundToInt()
    private fun escalator(now: Long) {
        val t = now / 1000f
        val top = rgb24(0x0B132B); val bot = rgb24(0xC86D3B)
        for (y in 0 until MH) cv.hline(0, y, MW, mix(top, bot, y / 31f))
        val so = kotlin.math.floor(t * 1.5f).toInt()
        escStars.forEachIndexed { i, p ->
            val x = ((p[0] - so) % MW + MW) % MW
            cv.px(x, p[1], dim(Col.WHITE, (110 + 90 * (0.5f + 0.5f * sinf(t * 2 + i))).toInt()))
        }
        cv.fillCircle(50, 6, 3, rgb24(0xFFF3C4))
        val po = (t * 9f) % 16f
        for (i in -1 until 6) {
            val x = (i * 16 - po + 16).toInt()
            val ry = rampY(x.coerceIn(0, 63))
            cv.fillRect(x, 12, 2, ry - 12, rgb24(0x3B4A66))
            cv.px(x + 6, 13, rgb24(0xFFE8A3))
            cv.px(x + 10, 15, rgb24(0xFFC46B))
        }
        val step = ((now / 75) % 8).toInt()
        for (x in 0 until MW) {
            val led = ((x - step) % 8 + 8) % 8 == 0
            cv.px(x, rampY(x) - 7, if (led) rgb24(0xFFD166) else rgb24(0x1B2233))
        }
        for (x in 0 until MW) {
            val y = rampY(x)
            cv.vline(x, y, MH - y, rgb24(0x2B3342))
            cv.px(x, y, rgb24(0x94A3B8))
            if (((x - step) % 8 + 8) % 8 == 0) { cv.px(x, y + 1, rgb24(0x94A3B8)); cv.px(x, y + 2, rgb24(0x475569)) }
        }
        cv.hline(24, 22, 7, rgb24(0x94A3B8))
        cv.hline(30, 20, 6, rgb24(0x94A3B8))
        val d = rgb24(0x0F1420); val g = rgb24(0xFFD166)
        cv.fillRect(27, 8, 3, 3, d); cv.fillRect(26, 11, 4, 1, d); cv.fillRect(26, 12, 5, 7, d)
        cv.vline(26, 19, 3, d); cv.vline(28, 19, 3, d); cv.px(25, 21, d); cv.px(29, 21, d)
        cv.fillRect(31, 6, 3, 3, d); cv.fillRect(31, 9, 4, 1, d); cv.fillRect(30, 10, 5, 7, d)
        cv.hline(27, 12, 4, d); cv.hline(27, 13, 4, d)
        cv.vline(31, 17, 3, d); cv.vline(33, 17, 3, d); cv.px(34, 19, d); cv.px(30, 19, d)
        cv.px(27, 8, g); cv.px(26, 9, g); cv.vline(25, 12, 6, g); cv.px(26, 11, g)
        cv.px(33, 6, g); cv.px(34, 7, g); cv.vline(35, 10, 6, g); cv.px(35, 9, g)
        val beat = abs(sinf(t * 2.6f))
        heart3(29, 2 - (if (beat > 0.7f) 1 else 0), dim(rgb24(0xFF4D79), (150 + beat * 105).toInt()))
    }

    // ============================================================== KOI
    // due koi da 7 segmenti, ondulazione crescente verso la coda; tocco = onde + cibo dorato
    private var koiCx = 32f
    private var koiCy = 16f
    private class Ripple(var x: Int = 0, var y: Int = 0, var t: Long = 0)
    private val rings = Array(4) { Ripple() }
    private class Food(var x: Float = 0f, var y: Float = 0f, var t: Long = 0, var on: Boolean = false)
    private val food = Array(6) { Food() }
    private var lastFood = 0L
    private fun koiPath(f: Int, tt: Float): Pair<Float, Float> =
        if (f == 0) Pair(koiCx + 21 * sinf(tt * 0.45f), koiCy + 9 * sinf(tt * 0.9f + 0.6f))
        else Pair(koiCx + 19 * sinf(-tt * 0.39f + 2.2f), koiCy + 8 * sinf(tt * 0.66f + 1.3f))
    private fun lily(x: Int, y: Int, r: Int, notch: Float, flower: Boolean) {
        cv.fillCircle(x, y, r, rgb24(0x1E7A46))
        cv.circle(x, y, r, rgb24(0x34A866))
        for (k in 0..r) {
            cv.px(x + (k * cosf(notch)).roundToInt(), y + (k * sinf(notch)).roundToInt(), rgb24(0x051B2C))
            cv.px(x + (k * cosf(notch + 0.35f)).roundToInt(), y + (k * sinf(notch + 0.35f)).roundToInt(), rgb24(0x051B2C))
        }
        if (flower) {
            val p = rgb24(0xFF8FAB)
            cv.px(x - 1, y, p); cv.px(x + 1, y, p); cv.px(x, y - 1, p); cv.px(x, y + 1, p); cv.px(x, y, Col.YELLOW)
        }
    }
    private val skin = arrayOf(
        intArrayOf(rgb24(0xF8FAFC), rgb24(0xFF551A), rgb24(0xF8FAFC), rgb24(0xFF551A), rgb24(0xFF551A), rgb24(0xF8FAFC), rgb24(0xF8FAFC), rgb24(0xF8FAFC)),
        intArrayOf(rgb24(0xFFB81C), rgb24(0xFFB81C), rgb24(0x1E2430), rgb24(0xFFB81C), rgb24(0xFFB81C), rgb24(0x1E2430), rgb24(0xFFB81C), rgb24(0xFFD166)),
    )
    private fun koi(now: Long) {
        val t = now / 1000f
        val target = food.filter { it.on }.minByOrNull { it.t }
        val tx = target?.x ?: 32f
        val ty = target?.y ?: 16f
        koiCx += (tx - koiCx) * 0.025f; koiCy += (ty - koiCy) * 0.025f
        for (y in 0 until MH) for (x in 0 until MW) {
            val v = sinf(x * 0.31f + t * 1.1f) + sinf(y * 0.45f - t * 0.9f) + sinf((x + y) * 0.2f + t * 0.6f)
            cv.px(x, y, if (v > 2.2f) rgb(24, 70, 110) else if (v > 1.6f) rgb(12, 46, 78) else rgb24(0x051B2C))
        }
        lily(8, 6, 4, 0.6f + sinf(t * 0.3f) * 0.1f, false)
        lily(55, 24, 4, 3.6f, true)
        lily(57, 5, 3, 2.0f, false)
        for (r in rings) {
            if (r.t == 0L) continue
            val a = now - r.t
            if (a > 1400) { r.t = 0; continue }
            cv.circle(r.x, r.y, (a / 180).toInt(), dim(rgb(140, 190, 255), (220 - a * 220 / 1400).toInt()))
            if (a > 400) cv.circle(r.x, r.y, ((a - 400) / 180).toInt(), dim(rgb(140, 190, 255), (150 - (a - 400) * 150 / 1000).toInt()))
        }
        for (f in 0..1) {
            val px = FloatArray(7)
            val py = FloatArray(7)
            for (i in 0 until 7) {
                val (x0, y0) = koiPath(f, t - i * 0.17f)
                val (x1, y1) = koiPath(f, t - i * 0.17f - 0.05f)
                val dx = x0 - x1; val dy = y0 - y1
                val l = sqrt(dx * dx + dy * dy) + 0.001f
                val lat = sinf(t * 7.5f - i * 0.8f + f * 2.1f) * (i * 0.38f)
                px[i] = x0 - dy / l * lat; py[i] = y0 + dx / l * lat
            }
            for (i in 6 downTo 0) {
                val dx = if (i > 0) px[i - 1] - px[i] else px[0] - px[1]
                val dy = if (i > 0) py[i - 1] - py[i] else py[0] - py[1]
                val l = sqrt(dx * dx + dy * dy) + 0.001f
                val nx = -dy / l; val ny = dx / l
                val w = if (i <= 1) 2 else if (i <= 4) 3 else 1
                for (k in 0 until w) {
                    val o = k - (w - 1) / 2f
                    cv.px((px[i] + nx * o).roundToInt(), (py[i] + ny * o).roundToInt(), skin[f][i])
                }
            }
            val dx = px[5] - px[6]; val dy = py[5] - py[6]
            val l = sqrt(dx * dx + dy * dy) + 0.001f
            val wag = sinf(t * 9 + f * 2) * 1.5f
            cv.px((px[6] - dx / l - dy / l * wag).roundToInt(), (py[6] - dy / l + dx / l * wag).roundToInt(), skin[f][7])
            for (fd in food) if (fd.on && abs(fd.x - px[0]) < 2 && abs(fd.y - py[0]) < 2) fd.on = false
        }
        for (fd in food) {
            if (!fd.on) continue
            if (now - fd.t > 9000) { fd.on = false; continue }
            cv.px(fd.x.toInt(), fd.y.toInt(), if ((now / 300) % 2 == 1L) rgb24(0xFFD166) else rgb24(0xE0A82E))
        }
    }

    // ============================================================ MEDUSE
    private class Jelly(var x: Float, var y: Float, var ph: Float, val sp: Float, val col: Int)
    private val jel = listOf(rgb(230, 70, 230), rgb(70, 120, 255), rgb(40, 225, 225), rgb(50, 230, 120)).mapIndexed { i, c ->
        Jelly(8f + i * 15 + rnd(5), (i * 9 % 30).toFloat() - 4, rnd(100) / 100f, 0.38f + rnd(15) / 100f, c)
    }
    private class Plank(var x: Float, var y: Float)
    private val plank = Array(22) { Plank(rnd(MW).toFloat(), rnd(MH).toFloat()) }
    private var jelLast = 0L
    private fun jelly(now: Long) {
        val t = now / 1000f
        val dt = if (jelLast != 0L) ((now - jelLast) / 1000f).coerceIn(0f, 0.1f) else 0.03f
        jelLast = now
        cv.fill(rgb(2, 3, 12))
        for (y in 20 until MH) cv.hline(0, y, MW, rgb(2, 4, 14 + (y - 20)))
        plank.forEachIndexed { i, p ->
            p.y -= dt * (0.6f + (i % 3) * 0.3f)
            p.x += sinf(t * 0.5f + i) * dt * 0.8f
            if (p.y < 0) { p.y = MH.toFloat(); p.x = rnd(MW).toFloat() }
            val v = 0.5f + 0.5f * sinf(t * 2 + i * 1.9f)
            cv.px(p.x.toInt() and 63, p.y.toInt(), dim(rgb(80, 120, 255), (30 + v * 70).toInt()))
        }
        jel.forEachIndexed { i, j ->
            j.ph += dt * j.sp
            if (j.ph >= 1) j.ph -= 1
            val contract = j.ph < 0.28f
            val c = if (contract) sinf(j.ph / 0.28f * PI.toFloat()) else 0f
            j.y += (if (contract) -11f * c else 1.3f) * dt
            j.x += sinf(t * 0.4f + i * 1.7f) * dt * 2f
            if (j.y < -14) { j.y = MH + 3f; j.x = 6f + rnd(52) }
            val x = j.x.roundToInt(); val y = j.y.roundToInt()
            val w = 7 - (c * 2).roundToInt()
            val h = 4 + c.roundToInt()
            for (k in 0 until 4) {
                val tx = x - 3 + k * 2
                val len = 6 + (k % 2) * 2 + (c * 3).roundToInt()
                for (s in 1..len) {
                    val sway = sinf(t * 2.6f - s * 0.55f + k + i) * s * 0.18f
                    cv.px(tx + sway.roundToInt(), y + h - 1 + s, dim(j.col, 200 - s * 160 / len))
                }
            }
            for (s in 1..4) cv.px(x + (sinf(t * 3 - s) * 0.6f).roundToInt(), y + h - 1 + s, mix(j.col, Col.WHITE, 0.35f))
            for (r in 0 until h) {
                val rw = maxOf(1, if (r == 0) w - 4 else if (r == 1) w - 2 else w)
                cv.hline(x - rw / 2, y + r, rw, dim(j.col, if (r == 0) 255 else 170))
                cv.px(x - rw / 2, y + r, j.col)
                cv.px(x - rw / 2 + rw - 1, y + r, j.col)
            }
            var k = -w / 2
            while (k <= w / 2) { cv.px(x + k, y + h, mix(j.col, Col.WHITE, 0.4f)); k += 2 }
            cv.px(x - 1, y + 1, mix(j.col, Col.WHITE, 0.7f))
        }
    }

    companion object {
        fun hsv(h: Int, s: Int, v: Int): Int {
            val region = h / 43
            val rem = (h - region * 43) * 6
            val p = (v * (255 - s)) shr 8
            val q = (v * (255 - ((s * rem) shr 8))) shr 8
            val t = (v * (255 - ((s * (255 - rem)) shr 8))) shr 8
            return when (region) { 0 -> rgb(v, t, p); 1 -> rgb(q, v, p); 2 -> rgb(p, v, t); 3 -> rgb(p, q, v); 4 -> rgb(t, p, v); else -> rgb(v, p, q) }
        }
    }
}
