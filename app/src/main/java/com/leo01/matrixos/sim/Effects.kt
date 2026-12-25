package com.leo01.matrixos.sim

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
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

private const val PIF = PI.toFloat()

/** Angolo che fa un giro ogni `period` ms, come turn() nel firmware. */
private fun turn(now: Long, period: Int) = (now % period) * (2 * PIF / period)

/** Porting in Kotlin degli screensaver del firmware (fx.cpp + fx2.cpp) per l'anteprima senza display. */
class Effects(private val cv: Canvas64) {
    var lavaPal = 0
    private val scenes = Scenes(cv)
    private var lastT = 0L
    private fun frameDt(now: Long): Float {
        val dt = if (lastT != 0L) (now - lastT) / 1000f else 0.03f
        lastT = now
        return dt.coerceIn(0f, 0.1f)
    }

    /** Colore steso in trasparenza su ciò che c'è già (blend() del firmware). */
    private fun blend(x: Int, y: Int, c: Int, a: Float) {
        if (x < 0 || y < 0 || x >= MW || y >= MH) return
        cv.px(x, y, mix(cv.buf[y * MW + x], c, a))
    }
    private fun softDot(x: Float, y: Float, r: Float, c: Int, a: Float) {
        for (py in floor(y - r).toInt()..ceil(y + r).toInt()) for (px in floor(x - r).toInt()..ceil(x + r).toInt()) {
            val e = r + 0.5f - sqrt((px - x) * (px - x) + (py - y) * (py - y))
            if (e > 0) blend(px, py, c, min(e, 1f) * a)
        }
    }
    private fun softLine(x0: Float, y0: Float, x1: Float, y1: Float, c: Int, a: Float) {
        val n = max(1, ceil(max(abs(x1 - x0), abs(y1 - y0))).toInt())
        for (i in 0..n) blend((x0 + (x1 - x0) * i / n).roundToInt(), (y0 + (y1 - y0) * i / n).roundToInt(), c, a * (1 - 0.45f * i / n))
    }

    fun render(name: String, now: Long) {
        when (name) {
            "cats" -> scenes.cats(now)
            "escalator" -> scenes.escalator(now)
            "snow", "matrix" -> scenes.snow(now)              // il secondo nome è quello della scena sostituita
            "fireflies", "starfield" -> scenes.fireflies(now)
            "clouds", "nebula" -> scenes.clouds(now)
            "koi" -> koi(now)
            "jelly" -> jelly(now)
            "aurora" -> aurora(now)
            "lava" -> lava(now)
            "ripples" -> ripples(now)
            "plasma" -> plasma(now)
            else -> fire()
        }
    }

    /** Tocchi e trascinamenti (ogni ~60 ms mentre il dito si muove), come fx2Tap nel firmware. */
    fun tap(name: String, xi: Int, yi: Int, now: Long) {
        val x = xi.coerceIn(0, MW - 1)
        val y = yi.coerceIn(0, MH - 1)
        when (name) {
            "cats" -> scenes.catsTap(x, y, now)
            "koi" -> {
                val slot = rings.minByOrNull { it.t }!!
                if (slot.t == 0L || now - slot.t > 150) { slot.x = x; slot.y = y; slot.t = now }
                if (now - lastFood > 350) {
                    lastFood = now
                    val f = food.firstOrNull { !it.on } ?: food[0]
                    f.x = x.toFloat(); f.y = y.toFloat(); f.t = now; f.on = true
                }
            }
            "snow", "matrix" -> scenes.snowTap(x, y, now)
            "fireflies", "starfield" -> scenes.firefliesTap(x, y, now)
            "clouds", "nebula" -> scenes.cloudsTap(x, y, now)
            "jelly" -> jel.minByOrNull { abs(it.x - x) + abs(it.y - y) }?.let { it.ph = 0f }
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

    // ----------------------------------------------------------- aurora
    // due sipari verticali: orlo smeraldo netto, raggi che salgono in ciano, viola e indaco
    private val pineX = intArrayOf(2, 9, 15, 22, 30, 37, 44, 51, 58, 63)
    private val pineH = intArrayOf(6, 4, 6, 5, 4, 6, 5, 6, 4, 5)
    private val aurStars = intArrayOf(4, 3, 13, 1, 19, 6, 27, 2, 36, 4, 43, 1, 50, 6, 57, 2, 61, 8, 9, 9)
    private val ar = FloatArray(MH)
    private val ag = FloatArray(MH)
    private val ab = FloatArray(MH)
    private fun aurora(now: Long) {
        for (y in 0 until MH) cv.hline(0, y, MW, mix(rgb(4, 6, 22), rgb(6, 16, 30), y / 31f))
        for (i in 0 until 10) blend(aurStars[i * 2], aurStars[i * 2 + 1], rgb(200, 210, 235), 0.28f + 0.22f * sinf(turn(now, 4200 + i * 510) + i * 2f))
        val a1 = turn(now, 31000); val a2 = turn(now, 19000); val a3 = turn(now, 47000); val a4 = turn(now, 23000); val a5 = turn(now, 17000)
        for (x in 0 until MW) {
            ar.fill(0f); ag.fill(0f); ab.fill(0f)
            for (s in 0..1) {
                val o = s * 2.4f
                val u = x + 5 * sinf(x * 0.07f + a1 + o)
                val base = (if (s == 1) 18f else 24.5f) + 2.6f * sinf(x * 0.085f + a2 + o) + 1.3f * sinf(x * 0.19f - a4 + o)
                val high = (if (s == 1) 14f else 20f) + 3f * sinf(x * 0.12f - a3 + o)
                val fold = 0.5f + 0.5f * sinf(u * 0.42f + a5 + o)
                val ray = 0.5f + 0.5f * sinf(u * 1.15f - a2 * 2 + o)
                val drape = 0.5f + 0.5f * sinf(x * 0.055f - a1 + o * 1.7f)
                val power = (0.22f + 0.58f * fold * fold + 0.20f * ray) * (0.35f + 0.65f * drape) * (if (s == 1) 0.95f else 1.45f)
                for (y in max(0, (base - high).toInt())..min(MH - 1, base.toInt() + 1)) {
                    var k = (base - y) / high
                    val v = power * (if (k < 0) max(0f, 1 + k * high) * 0.7f else (1 - k) * (1 - k * 0.12f))
                    if (k < 0) k = 0f
                    val cr: Float; val cg: Float; val cb: Float
                    if (k < 0.30f) { val q = k / 0.30f; cr = 30 + 8 * q; cg = 190 - 24 * q; cb = 112 + 66 * q }
                    else if (k < 0.55f) { val q = (k - 0.30f) / 0.25f; cr = 38 + 112 * q; cg = 166 - 86 * q; cb = 178 + 42 * q }
                    else { val q = (k - 0.55f) / 0.45f; cr = 150 - 50 * q; cg = 80 - 26 * q; cb = 220 - 40 * q }
                    ar[y] += cr * v; ag[y] += cg * v; ab[y] += cb * v
                }
            }
            for (y in 0 until MH) {
                if (ar[y] + ag[y] + ab[y] < 1) continue
                val p = cv.buf[y * MW + x]
                cv.px(x, y, rgb(min(205, rr(p) + ar[y].toInt()), min(215, gg(p) + ag[y].toInt()), min(210, bb(p) + ab[y].toInt())))
            }
        }
        for (i in 0 until 10) for (k in 0 until pineH[i]) cv.hline(pineX[i] - k / 2, 32 - pineH[i] + k, k / 2 * 2 + 1, rgb(5, 22, 20))
        cv.hline(0, 31, MW, rgb(20, 34, 40))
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

    // ----------------------------------------------------------- plasma
    // quattro onde (orizzontale 38 px, verticale 22, diagonale 27, radiale 17) su tavolozza ciclica
    private val plasmaPal = IntArray(256).also { pal ->
        val k = arrayOf(intArrayOf(14, 26, 92), intArrayOf(18, 96, 142), intArrayOf(30, 140, 146), intArrayOf(104, 56, 150), intArrayOf(176, 70, 122), intArrayOf(206, 122, 72))
        for (i in 0 until 256) {
            val p = i * 6 / 256f
            val a = k[p.toInt() % 6]; val b = k[(p.toInt() + 1) % 6]
            var f = p - p.toInt()
            f = f * f * (3 - 2 * f)
            pal[i] = rgb((a[0] + (b[0] - a[0]) * f).toInt(), (a[1] + (b[1] - a[1]) * f).toInt(), (a[2] + (b[2] - a[2]) * f).toInt())
        }
    }
    private fun plasma(now: Long) {
        val a1 = turn(now, 21000); val a2 = turn(now, 17000); val a3 = turn(now, 26000); val a4 = turn(now, 13000)
        val cx = 32 + 17 * sinf(turn(now, 37000)); val cy = 16 + 9 * sinf(turn(now, 29000) + 1)
        val cyc = (now % 48000) * 256f / 48000
        for (y in 0 until MH) {
            val v = sinf(y * (2 * PIF / 22) - a2)
            for (x in 0 until MW) {
                val d = sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                val s = sinf(x * (2 * PIF / 38) + a1) + v + sinf((x + y) * 0.7071f * (2 * PIF / 27) + a3) + sinf(d * (2 * PIF / 17) - a4)
                cv.px(x, y, plasmaPal[(s * 30 + cyc + 512).toInt() and 255])
            }
        }
    }

    // ============================================================== KOI
    // due carpe da 10 nodi in danza Yin-Yang; acqua > ombre > carpe > cibo > ninfee
    private class Koi(val x: FloatArray, val y: FloatArray, var ang: Float, var bend: Float = 0f)
    private val koi = Array(2) { f ->
        Koi(FloatArray(10) { if (f == 1) 16f else 48f }, FloatArray(10) { 16 + (if (f == 1) it else -it) * 1.55f }, if (f == 1) -PIF / 2 else PIF / 2)
    }
    private var koiLast = 0L
    private class Ripple(var x: Int = 0, var y: Int = 0, var t: Long = 0)
    private val rings = Array(4) { Ripple() }
    private class Food(var x: Float = 0f, var y: Float = 0f, var t: Long = 0, var on: Boolean = false)
    private val food = Array(6) { Food() }
    private var lastFood = 0L
    private val koiRad = floatArrayOf(0.9f, 1.45f, 1.75f, 1.8f, 1.65f, 1.4f, 1.1f, 0.8f, 0.55f, 0.4f)
    private val koiX = Array(2) { FloatArray(10) }
    private val koiY = Array(2) { FloatArray(10) }
    private val shade = FloatArray(MW * MH)
    private val skin = arrayOf(
        intArrayOf(0xE2D8CC, 0xE2D8CC, 0xE0603A, 0xE0603A, 0xE2D8CC, 0xE2D8CC, 0xE0603A, 0xE2D8CC, 0xE2D8CC, 0xD8CCC0),
        intArrayOf(0xE8AA3C, 0x5C5A92, 0x5C5A92, 0xE8AA3C, 0x5C5A92, 0x5C5A92, 0x5C5A92, 0xE8AA3C, 0x7674AC, 0x8E8CC0),
    )
    private fun koiMove(k: Koi, tx: Float, ty: Float, dt: Float) {
        var d = atan2(ty - k.y[0], tx - k.x[0]) - k.ang
        while (d > PIF) d -= 2 * PIF
        while (d < -PIF) d += 2 * PIF
        k.bend += ((d * 3f).coerceIn(-1.9f, 1.9f) - k.bend) * min(1f, dt * 4)
        k.ang += k.bend * dt
        if (k.ang > PIF) k.ang -= 2 * PIF else if (k.ang < -PIF) k.ang += 2 * PIF
        val far = sqrt((tx - k.x[0]) * (tx - k.x[0]) + (ty - k.y[0]) * (ty - k.y[0]))
        val v = (far * 1.3f).coerceIn(3.5f, 11f)
        k.x[0] += cosf(k.ang) * v * dt; k.y[0] += sinf(k.ang) * v * dt
        for (i in 1 until 10) {
            var dx = k.x[i] - k.x[i - 1]; var dy = k.y[i] - k.y[i - 1]
            var l = sqrt(dx * dx + dy * dy)
            if (l < 0.01f) { dx = -cosf(k.ang); dy = -sinf(k.ang); l = 1f }
            k.x[i] = k.x[i - 1] + dx / l * 1.55f; k.y[i] = k.y[i - 1] + dy / l * 1.55f
        }
    }
    private fun lily(x: Float, y: Float, r: Float, notch: Float, flower: Boolean) {
        val nx = cosf(notch); val ny = sinf(notch)
        for (py in (y - r - 1).toInt()..(y + r + 1).toInt()) for (px in (x - r - 1).toInt()..(x + r + 1).toInt()) {
            val dx = px - x; val dy = py - y; val d = sqrt(dx * dx + dy * dy); val e = r + 0.5f - d
            if (e <= 0) continue
            if (d > 0.8f && (dx * nx + dy * ny) / d > 0.90f) continue
            blend(px, py, mix(rgb(18, 84, 54), rgb(70, 160, 96), 0.5f - (dx + dy) / (3.2f * r)), min(e, 1f))
        }
        if (flower) { softDot(x, y, 1.7f, rgb(226, 132, 160), 0.95f); blend(x.roundToInt(), y.roundToInt(), rgb(244, 208, 120), 1f) }
    }
    private fun koi(now: Long) {
        val dt = if (koiLast != 0L) ((now - koiLast) / 1000f).coerceIn(0f, 0.05f) else 0.025f
        koiLast = now
        for (f in food) if (f.on && now - f.t > 9000) f.on = false
        val bite = food.filter { it.on }.minByOrNull { it.t }
        var hungry = -1
        if (bite != null) {
            fun d(f: Int) = abs(koi[f].x[0] - bite.x) + abs(koi[f].y[0] - bite.y)
            hungry = if (d(1) < d(0)) 1 else 0
        }
        val orbit = turn(now, 15000); val breathe = 1 + 0.12f * sinf(turn(now, 23000))
        for (f in 0..1) {
            val a = orbit + f * PIF + 0.45f
            if (f == hungry && bite != null) koiMove(koi[f], bite.x, bite.y, dt)
            else koiMove(koi[f], 32 + 18 * breathe * cosf(a), 16 + 9 * breathe * sinf(a), dt)
            for (fd in food) if (fd.on && abs(fd.x - koi[f].x[0]) < 2.5f && abs(fd.y - koi[f].y[0]) < 2.5f) fd.on = false
        }
        val w1 = turn(now, 5700); val w2 = turn(now, 7100); val w3 = turn(now, 10500)
        for (y in 0 until MH) for (x in 0 until MW) {
            val v = (sinf(x * 0.31f + w1) + sinf(y * 0.45f - w2) + sinf((x + y) * 0.2f + w3)) * 0.333f
            cv.px(x, y, mix(rgb(5, 26, 44), rgb(26, 86, 112), if (v > 0) v * v * 0.9f else 0f))
        }
        for (r in rings) {
            if (r.t == 0L) continue
            val a = now - r.t
            if (a > 1400) { r.t = 0; continue }
            for (ring in 0..1) {
                val age = a - ring * 400
                if (age < 0) continue
                val rad = age / 170f; val al = (1 - a / 1400f) * (if (ring == 1) 0.4f else 0.65f)
                for (k in 0 until 24) blend((r.x + rad * cosf(k * PIF / 12)).roundToInt(), (r.y + rad * sinf(k * PIF / 12)).roundToInt(), rgb(150, 200, 230), al)
            }
        }
        val swim = turn(now, 1150)
        shade.fill(0f)
        for (f in 0..1) for (i in 0 until 10) {
            val k = koi[f]; val p = max(i - 1, 0); val q = min(i + 1, 9)
            val dx = k.x[p] - k.x[q]; val dy = k.y[p] - k.y[q]; val l = sqrt(dx * dx + dy * dy) + 0.001f
            val lat = sinf(swim - i * 0.62f + f * 2.1f) * i * i * 0.021f
            koiX[f][i] = k.x[i] - dy / l * lat; koiY[f][i] = k.y[i] + dx / l * lat
            val cx = koiX[f][i] + 2.5f; val cy = koiY[f][i] + 3f; val r = koiRad[i] + 0.4f
            for (y in max(0, (cy - r).toInt())..min(MH - 1, (cy + r + 1).toInt())) for (x in max(0, (cx - r).toInt())..min(MW - 1, (cx + r + 1).toInt())) {
                val e = r + 0.5f - sqrt((x - cx) * (x - cx) + (y - cy) * (y - cy))
                if (e > 0) shade[y * MW + x] = max(shade[y * MW + x], min(e, 1f) * 0.686f)
            }
        }
        for (i in shade.indices) if (shade[i] > 0) blend(i % MW, i / MW, rgb(1, 7, 14), shade[i])
        for (f in 0..1) {
            val bx = koiX[f]; val by = koiY[f]
            val fin = if (f == 1) rgb(150, 146, 200) else rgb(236, 206, 190)
            val ta = atan2(by[9] - by[7], bx[9] - bx[7]) + sinf(swim - 6f + f * 2.1f) * 0.45f
            for (s in intArrayOf(-1, 1)) softLine(bx[9], by[9], bx[9] + cosf(ta + s * 0.45f) * 3, by[9] + sinf(ta + s * 0.45f) * 3, fin, 0.8f)
            val ha = atan2(by[1] - by[3], bx[1] - bx[3])
            for (s in intArrayOf(-1, 1)) {
                val open = 2f + 0.32f * sinf(swim + (if (s > 0) 0f else 0.9f) + f) - s * koi[f].bend * 0.22f
                val rx = bx[2] - sinf(ha) * s * 1.6f; val ry = by[2] + cosf(ha) * s * 1.6f
                softLine(rx, ry, rx + cosf(ha + s * open) * 2.8f, ry + sinf(ha + s * open) * 2.8f, fin, 0.8f)
            }
            for (i in 9 downTo 0) softDot(bx[i], by[i], koiRad[i], skin[f][i], 1f)
        }
        for (fd in food) if (fd.on) blend(fd.x.toInt(), fd.y.toInt(), rgb(255, 209, 102), 0.75f + 0.25f * sinf(turn(now, 900)))
        val bob = sinf(turn(now, 6100)) * 0.4f
        lily(7f, 5 + bob, 4.6f, 0.7f, false)
        lily(56f, 26 - bob, 5f, 3.7f, true)
        lily(60f, 4 + bob, 3.2f, 2.2f, false)
    }

    // ============================================================ MEDUSE
    // nuoto a due tempi e 5 tentacoli Verlet da 7 nodi per ogni medusa (passo fisso 25 ms, 3 giri di vincoli)
    private class Jelly(var x: Float, var y: Float, var vy: Float, var ph: Float, val sp: Float, val size: Float, val col: Int) {
        val tx = Array(5) { FloatArray(7) }; val ty = Array(5) { FloatArray(7) }
        val ox = Array(5) { FloatArray(7) }; val oy = Array(5) { FloatArray(7) }
    }
    private val jel = Array(3) { i ->
        Jelly(12f + i * 20, 10f + (i * 9) % 20, 0f, i * 0.37f, 0.30f + i * 0.035f, 5.4f - i * 0.6f, intArrayOf(0x62D2DE, 0xA98CF0, 0x56C8AE)[i]).also { jelHang(it) }
    }
    private class Plank(var x: Float, var y: Float)
    private val plank = Array(27) { Plank(rnd(MW * 10) / 10f, rnd(MH * 10) / 10f) }
    private var jelLast = 0L
    private var jelRest = 0f
    private fun jelSqueeze(ph: Float): Float {
        if (ph < 0.2f) return sinf(ph / 0.2f * PIF / 2)
        val k = (ph - 0.2f) / 0.8f
        return (1 - k) * (1 - k) * (1 - k * 0.5f)
    }
    private fun jelAnchorX(j: Jelly, k: Int, c: Float) = j.x + (k - 2) * j.size * (1 - 0.30f * c) * 0.42f
    private fun jelHang(j: Jelly) {
        for (k in 0 until 5) for (s in 0 until 7) {
            j.tx[k][s] = jelAnchorX(j, k, 0f); j.ox[k][s] = j.tx[k][s]
            j.ty[k][s] = j.y + 0.5f + s * 1.45f; j.oy[k][s] = j.ty[k][s]
        }
    }
    private fun jelStep(j: Jelly, i: Int, now: Long, dt: Float) {
        j.ph += dt * j.sp
        if (j.ph >= 1) j.ph -= 1
        val c = jelSqueeze(j.ph)
        if (j.ph < 0.2f) j.vy -= 46 * dt
        j.vy += (1.1f - j.vy) * dt * 1.25f
        j.y += j.vy * dt
        j.x = (j.x + sinf(turn(now, 13000 + i * 2900) + i * 1.7f) * dt * 1.6f).coerceIn(6f, 57f)
        if (j.y < -14) { j.y = MH + 5f; j.vy = -2f; jelHang(j) } else if (j.y > MH + 8) { j.y = MH + 5f; j.vy = -4f }
        val drift = sinf(turn(now, 4700) + i * 2f) * 5
        for (k in 0 until 5) {
            val tx = j.tx[k]; val ty = j.ty[k]; val ox = j.ox[k]; val oy = j.oy[k]
            for (s in 1 until 7) {
                val vx = (tx[s] - ox[s]) * 0.90f; val vy = (ty[s] - oy[s]) * 0.90f
                ox[s] = tx[s]; oy[s] = ty[s]
                tx[s] += vx + (drift + (k - 2) * 1.2f) * dt * dt * s
                ty[s] += vy + 16 * dt * dt
            }
            tx[0] = jelAnchorX(j, k, c); ty[0] = j.y + 0.5f
            repeat(3) {
                for (s in 1 until 7) {
                    val dx = tx[s] - tx[s - 1]; val dy = ty[s] - ty[s - 1]
                    val l = sqrt(dx * dx + dy * dy) + 0.0001f; val e = (l - 1.45f) / l
                    if (s == 1) { tx[s] -= dx * e; ty[s] -= dy * e }
                    else { tx[s] -= dx * e * 0.5f; ty[s] -= dy * e * 0.5f; tx[s - 1] += dx * e * 0.5f; ty[s - 1] += dy * e * 0.5f }
                }
            }
            if (!(abs(tx[6] - j.x) + abs(ty[6] - j.y) < 30)) { jelHang(j); return }
        }
    }
    private fun jelly(now: Long) {
        val dt = if (jelLast != 0L) ((now - jelLast) / 1000f).coerceIn(0f, 0.05f) else 0.025f
        jelLast = now
        jelRest += dt
        while (jelRest >= 0.025f) { jelRest -= 0.025f; jel.forEachIndexed { i, j -> jelStep(j, i, now, 0.025f) } }
        for (y in 0 until MH) cv.hline(0, y, MW, mix(rgb(10, 20, 62), rgb(4, 5, 26), y / 31f))
        plank.forEachIndexed { i, p ->
            val z = i % 3
            p.y -= dt * (0.35f + z * 0.35f)
            p.x += sinf(turn(now, 9000 + i * 370) + i) * dt * (0.3f + z * 0.3f)
            if (p.y < 0) { p.y += MH; p.x = rnd(MW * 10) / 10f }
            if (p.x < 0) p.x += MW else if (p.x >= MW) p.x -= MW
            val v = 0.5f + 0.5f * sinf(turn(now, 3100 + i * 230) + i * 1.9f)
            blend(p.x.toInt(), p.y.toInt(), if (z == 2) rgb(120, 220, 220) else rgb(100, 130, 230), (0.18f + z * 0.13f) * (0.4f + 0.6f * v))
        }
        for (j in jel) {
            val c = jelSqueeze(j.ph); val glow = 0.62f + 0.38f * c
            val pale = mix(j.col, rgb(214, 232, 240), 0.55f)
            for (k in 0 until 5) for (s in 1 until 7)
                blend(j.tx[k][s].roundToInt(), j.ty[k][s].roundToInt(), if (k == 2) pale else j.col, (if (k == 2) 0.85f else 0.62f) * (1 - s / 8f) * (0.6f + 0.4f * glow))
            val a = j.size * (1 - 0.30f * c); val b = j.size * (0.82f + 0.24f * c)
            for (py in floor(j.y - b - 1).toInt()..ceil(j.y).toInt()) for (px in floor(j.x - a - 1).toInt()..ceil(j.x + a + 1).toInt()) {
                val dx = (px - j.x) / a; val dy = (py - j.y) / b; val d = sqrt(dx * dx + dy * dy)
                val edge = ((1.12f - d) * 4).coerceIn(0f, 1f)
                if (edge <= 0) continue
                blend(px, py, j.col, edge * (0.30f + 0.55f * d * d) * (0.75f + 0.25f * glow))
                if (d < 0.5f) blend(px, py, pale, (0.5f - d) * 1.3f * glow)
            }
            for (k in 0 until 5) blend(j.tx[k][0].roundToInt(), j.ty[k][0].roundToInt(), pale, 0.55f + 0.3f * c)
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
