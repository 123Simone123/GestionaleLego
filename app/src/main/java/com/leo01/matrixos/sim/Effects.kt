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
                if (!laserOn || laserUntil <= now) trailN = 0
                for (k in 3 downTo 1) { trailX[k] = trailX[k - 1]; trailY[k] = trailY[k - 1] }
                trailX[0] = x; trailY[0] = y
                if (trailN < 4) trailN++
                laserX = x; laserY = y; laserUntil = now + 2500; laserOn = true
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

    // ----------------------------------------------------------- nebula
    // nubi da rumore a più scale e stelle sparse su tre piani (stessa sequenza casuale del firmware)
    private var novaX = 0
    private var novaY = 0
    private var novaT = 0L
    private class NebStar(var x: Int = 0, var y: Int = 0, var beat: Int = 1, var shift: Int = 0)
    private val nebStars = Array(34) { NebStar() }
    private val nebLat = IntArray(32 * 32)
    private val bayer = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
    init {
        var s = 0x9E3779B9.toInt()
        fun next(): Int { s = s xor (s shl 13); s = s xor (s ushr 17); s = s xor (s shl 5); return s ushr 8 }
        for (i in nebLat.indices) nebLat[i] = next() and 255
        for (i in 0 until 34) {
            var best = -1
            for (tries in 0 until 12) {
                val x = next() % MW; val y = next() % MH
                var near = 9999
                for (k in 0 until i) { val dx = x - nebStars[k].x; val dy = y - nebStars[k].y; near = min(near, dx * dx + dy * dy) }
                if (near > best) { best = near; nebStars[i].x = x; nebStars[i].y = y }
                if (near > 30 && tries > 2) break
            }
            nebStars[i].beat = 2600 + next() % 5200; nebStars[i].shift = next() and 255
        }
    }
    private fun nebNoise(x: Float, y: Float): Float {
        val ix = floor(x).toInt(); val iy = floor(y).toInt()
        var fx = x - ix; var fy = y - iy
        fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy)
        val r0 = (iy and 31) * 32; val r1 = ((iy + 1) and 31) * 32
        val c0 = ix and 31; val c1 = (ix + 1) and 31
        val a = nebLat[r0 + c0] + (nebLat[r0 + c1] - nebLat[r0 + c0]) * fx
        val b = nebLat[r1 + c0] + (nebLat[r1 + c1] - nebLat[r1 + c0]) * fx
        return (a + (b - a) * fy) / 255
    }
    private fun nebula(now: Long) {
        val d1 = (now % 640000) / 20000f; val d2 = (now % 1280000) / 40000f
        val breathe = 0.05f * sinf(turn(now, 19000))
        for (y in 0 until MH) for (x in 0 until MW) {
            val far = nebNoise(x * 0.055f + d2, y * 0.075f + 7)
            val gas = nebNoise(x * 0.085f + d1 + far * 1.3f, y * 0.11f + 19) * 0.65f + nebNoise(x * 0.21f - d1, y * 0.25f + 3) * 0.35f
            val dust = nebNoise(x * 0.10f + 11 + d2, y * 0.13f - d2)
            val m = ((gas - 0.34f + breathe) * 2.1f).coerceIn(0f, 1f)
            val c = ((dust - 0.48f) * 2f).coerceIn(0f, 1f) * (1 - m * 0.6f)
            val r = 20 + 46 * far + 104 * m * m + 14 * c
            val g = 16 + 14 * far + 30 * m * m + 78 * c
            val b = 48 + 74 * far + 44 * m + 62 * c
            val q = (bayer[(y and 3) * 4 + (x and 3)] - 7.5f) * 0.5f
            cv.px(x, y, rgb((r + q).coerceIn(0f, 200f).toInt(), (g + q * 0.5f).coerceIn(0f, 190f).toInt(), (b + q).coerceIn(0f, 205f).toInt()))
        }
        nebStars.forEachIndexed { i, s ->
            val z = if (i < 6) 2 else if (i < 16) 1 else 0
            val v = 0.5f + 0.5f * sinf(turn(now, s.beat) + s.shift * 0.0245f)
            blend(s.x, s.y, if (z == 2) rgb(226, 226, 236) else if (z == 1) rgb(196, 206, 236) else rgb(170, 170, 214),
                if (z == 2) 0.65f + 0.35f * v else if (z == 1) 0.35f + 0.4f * v else 0.18f + 0.25f * v)
            if (z == 2 && v > 0.55f) {
                val h = (v - 0.55f) * 0.55f; val c = rgb(190, 200, 235)
                blend(s.x - 1, s.y, c, h); blend(s.x + 1, s.y, c, h); blend(s.x, s.y - 1, c, h); blend(s.x, s.y + 1, c, h)
            }
        }
        val ph = now % 13000
        if (ph < 800) {
            val p = ph / 800f
            for (k in 0 until 6) blend((66 - p * 60).toInt() + k, (p * 16).toInt() - k / 3, rgb(224, 230, 245), (1 - k / 6f) * sinf(p * PIF) * 0.9f)
        }
        if (novaT != 0L && now - novaT < 1500) {
            val p = (now - novaT) / 1500f
            for (ring in 1..2) for (k in 0 until 40)
                blend((novaX + p * 25 / ring * cosf(k * PIF / 20)).roundToInt(), (novaY + p * 25 / ring * sinf(k * PIF / 20)).roundToInt(),
                    if (ring == 1) rgb(90, 200, 214) else rgb(224, 220, 236), (1 - p) * 0.8f)
            softDot(novaX.toFloat(), novaY.toFloat(), 1.2f, rgb(236, 230, 240), 1 - p)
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

    // -------------------------------------------------------- starfield
    // viaggio 3D: z scende, la prospettiva accelera, la scia unisce la posizione di adesso a quella di poco prima
    private class Star(var x: Float = 0f, var y: Float = 0f, var z: Float = 1f)
    private fun starSpawn(s: Star, z: Float) {
        do { s.x = rnd(-1500, 1501) / 100f; s.y = rnd(-800, 801) / 100f } while (abs(s.x) < 0.5f && abs(s.y) < 0.5f)
        s.z = z
    }
    private val stars = Array(56) { Star().also { s -> starSpawn(s, 0.35f + rnd(1, 866) / 100f) } }
    private fun starPixel(x: Int, y: Int, r: Int, g: Int, b: Int) {
        if (x < 0 || y < 0 || x >= MW || y >= MH) return
        val p = cv.buf[y * MW + x]
        cv.px(x, y, rgb(max(r, rr(p)), max(g, gg(p)), max(b, bb(p))))
    }
    private fun starfield(now: Long) {
        val dt = frameDt(now)
        cv.fill(rgb(1, 2, 10))
        for (s in stars) {
            s.z -= dt * 1.15f
            if (!(s.z > 0.35f)) starSpawn(s, 9f)
            val x1 = 31.5f + s.x / s.z * 13f; val y1 = 15.5f + s.y / s.z * 13f
            val zp = s.z + 0.55f
            val x0 = 31.5f + s.x / zp * 13f; val y0 = 15.5f + s.y / zp * 13f
            if (x0 < -1 || x0 > MW || y0 < -1 || y0 > MH) { starSpawn(s, 9f); continue }
            val near = (1 - (s.z - 0.35f) / 8.65f).coerceIn(0f, 1f)
            val lum = (0.14f + 0.86f * near * sqrt(near)) * min(1f, (9f - s.z) * 0.8f)
            val len = max(abs(x1 - x0), abs(y1 - y0))
            val n = ceil(len).toInt().coerceIn(1, 12)
            for (i in 0..n) {
                if (len < 1 && i < n) continue
                val k = i.toFloat() / n
                val v = lum * k * k
                starPixel((x0 + (x1 - x0) * k).roundToInt(), (y0 + (y1 - y0) * k).roundToInt(), (v * (150 + 62 * k)).toInt(), (v * (180 + 36 * k)).toInt(), (v * 236).toInt())
            }
        }
    }

    // ============================================================ GATTI
    // tigrato e bianco e nero accucciati sul davanzale; da soli respirano, sbattono gli occhi e guardano il cielo
    private fun heart3(x: Int, y: Int, c: Int) {
        cv.px(x, y, c); cv.px(x + 2, y, c); cv.hline(x, y + 1, 3, c); cv.px(x + 1, y + 2, c)
    }
    private var laserX = 32
    private var laserY = 6
    private var laserUntil = 0L
    private var laserOn = false
    private val trailX = IntArray(4)
    private val trailY = IntArray(4)
    private var trailN = 0
    private fun sgn(v: Int) = if (v > 0) 1 else if (v < 0) -1 else 0

    private val catTabby = arrayOf(
        "....B.........B....",
        "....BB.......BB....",
        "...BPBB.....BBPB...",
        "...BPPBBSBSBBPPB...",
        "...BBBBBSBSBBBBB...",
        "..LBBBBBBSBBBBBBL..",
        "..BBBEEBBBBBEEBBB..",
        "..SBBEEBBLBBEEBBS..",
        "..BBBBBWWNWWBBBBB..",
        "..SSBBWWWSWWWBBSS..",
        "...BBBWWWWWWWBBB...",
        "...BBBBWWWWWBBBB...",
        "..BBSBBLWWWLBBSBB..",
        ".BBSBBBWWWWWBBBSBB.",
        ".BSBBBBWWWWWBBBBSB.",
        "BBSBBLLWWWWWLLBBSBB",
        "BBBBWWWWLSLWWWWBBBB",
        ".BBBWWWWWSWWWWWBBB.",
    )
    private val catTux = arrayOf(
        "...................",
        "....B.........B....",
        "...BBB.......BBB...",
        "...BPBB.....BBPB...",
        "...BBBBBBBBBBBBB...",
        "..LBBBBBBBBBBBBBL..",
        "..BBBEEBBWBBEEBBB..",
        "..BBBEEBBWBBEEBBB..",
        "..BBBBBWWNWWBBBBB..",
        "..LBBBWWWSWWWBBBL..",
        "...BBBBWWWWWBBBB...",
        "...LBBBBWWWBBBBL...",
        "..LBBBBWWWWWBBBBL..",
        ".LBBBBBWWWWWBBBBBL.",
        ".BBBBBBWWWWWBBBBBB.",
        "LBBBBBBBWWWBBBBBBBL",
        "LBBBWWWWLBLWWWWBBBL",
        ".BBBWWWWWBWWWWWBBB.",
    )
    private class CatPal(val b: Int, val l: Int, val s: Int, val w: Int, val p: Int, val n: Int, val iris: Int)
    private val tabbyPal = CatPal(0x9A6236, 0xBF8A56, 0x5E3A20, 0xD8D0C4, 0xC47C78, 0xC86E6A, 0x9ED84A)
    private val tuxPal = CatPal(0x3A405C, 0x626C94, 0x242838, 0xD0D2D8, 0x8A5C6C, 0xC07880, 0xE0B83C)
    private val catStars = intArrayOf(4, 4, 9, 10, 5, 17, 15, 2, 22, 5, 27, 2, 29, 12, 33, 6, 38, 3, 45, 5, 51, 2, 61, 14, 59, 20, 34, 17, 3, 22, 12, 6)
    private val sill = intArrayOf(0xDCC8A0, 0xCDB68A, 0xC6AE82, 0xBCA478, 0x9A8258, 0x5E4C34)

    private fun catRand(v: Long): Int {
        var n = v.toInt()
        n = (n xor 61) xor (n ushr 16); n *= 9; n = n xor (n ushr 4); n *= 0x27d4eb2d
        return (n xor (n ushr 15)) and 255
    }
    private fun blinkLid(now: Long, every: Int, shift: Int): Float {
        val t = ((now + shift) % every).toInt()
        return if (t < 90) t / 90f else if (t < 170) 1f else if (t < 260) 1 - (t - 170) / 90f else 0f
    }
    private fun drawCat(art: Array<String>, p: CatPal, x0: Int, y0: Int, gx: Int, gy: Int, lid: Float, breath: Float) {
        for (y in art.indices) for (x in art[y].indices) {
            val c = when (art[y][x]) { '.' -> continue; 'L' -> p.l; 'S' -> p.s; 'W' -> p.w; 'P' -> p.p; 'N' -> p.n; else -> p.b }
            cv.px(x0 + x, y0 + y, dim(c, 255 - max(0, y - 10) * 6))
        }
        for (y in 12 until 15) {
            val e = art[y].indexOfFirst { it != '.' }
            blend(x0 + e - 1, y0 + y, p.b, breath); blend(x0 + 19 - e, y0 + y, p.b, breath)
        }
        for (ex in intArrayOf(5, 12)) {
            val px = if (gx > 0) 1 else if (gx < 0) 0 else if (ex == 5) 1 else 0
            for (y in 0..1) for (x in 0..1) {
                val pupil = x == px && (gy == 0 || y == (if (gy > 0) 1 else 0))
                val closed = lid > (if (y == 1) 0.75f else 0.25f)
                cv.px(x0 + ex + x, y0 + 6 + y, if (closed) (if (y == 1) p.s else p.b) else if (pupil) rgb(14, 16, 22) else p.iris)
            }
        }
    }
    private fun cats(now: Long) {
        val t = (now % 100_000_000L) / 1000f
        for (y in 0 until 26) cv.hline(0, y, MW, mix(0x080C1C, 0x1C2446, y / 25f))
        for (i in 0 until 16) {
            val v = 0.5f + 0.5f * sinf(t * (0.9f + (i % 5) * 0.22f) + i * 2.3f)
            blend(catStars[i * 2], catStars[i * 2 + 1], if (i % 4 == 1) 0xFFE2B0 else 0xC8D6FF, 0.2f + 0.7f * v * v)
        }
        for (y in 2 until 9) for (x in 55 until 62) {
            val dx = x - 58; val dy = y - 5; val ex = x - 60; val ey = y - 4
            if (dx * dx + dy * dy <= 10 && ex * ex + ey * ey > 8) cv.px(x, y, 0xE8D9A0)
        }
        // stella cadente
        val n = now / 9000
        val st = (now % 9000).toInt() - (1500 + catRand(n) * 20)
        val dirL = catRand(n + 77) and 1 == 1
        val sp = (st / 900f).coerceIn(0f, 1f)
        val hx = 12 + catRand(n + 31) * 40 / 255f + (if (dirL) -1 else 1) * sp * 24
        val hy = 1 + sp * 9
        if (st in 0 until 900) for (k in 0 until 7)
            blend((hx - (if (dirL) -k else k)).roundToInt(), (hy - k * 0.375f).roundToInt(), 0xE6ECFF, (1 - k / 7f) * sinf(sp * PIF))
        // telaio, davanzale, ombre
        cv.hline(0, 0, MW, 0x3A2E28); cv.vline(0, 0, 26, 0x3A2E28); cv.vline(MW - 1, 0, 26, 0x3A2E28); cv.vline(31, 0, 26, 0x2C2524)
        for (y in 0 until 6) cv.hline(0, 26 + y, MW, sill[y])
        for (c in intArrayOf(17, 46)) for (x in -11..11) {
            val a = 1 - x * x / 132f
            blend(c + x, 26, 0x3A2E22, a * 0.75f); blend(c + x, 27, 0x3A2E22, a * 0.35f)
        }
        val left = laserUntil - now
        if (left <= 0) laserOn = false
        val a = if (laserOn) (left / 2500f).coerceIn(0f, 1f) else 0f
        for (i in 0..1) {
            val cx = if (i == 1) 46 else 17; val cy = 15
            var tx = cx; var ty = cy
            if (a > 0) { tx = laserX; ty = laserY }
            else if (st in 0 until 1500) { tx = hx.toInt(); ty = hy.toInt() }
            else {
                val m = catRand((now + i * 1300) / 2800 * 2 + i)
                if (m < 60) ty = 2 else if (m < 100) { tx = cx - 12; ty = 3 } else if (m < 140) { tx = cx + 12; ty = 3 }
                else if (m < 165) tx = if (i == 1) 17 else 46
            }
            val gx = if (abs(tx - cx) <= 3) 0 else sgn(tx - cx)
            val gy = if (abs(ty - cy) <= 3) 0 else sgn(ty - cy)
            if (i == 0) drawCat(catTabby, tabbyPal, 8, 8, gx, gy, blinkLid(now, 4300, 0), (0.5f + 0.5f * sinf(t * 1.7f)) * 0.7f)
            else drawCat(catTux, tuxPal, 37, 8, gx, gy, blinkLid(now, 5100, 1900), (0.5f + 0.5f * sinf(t * 1.45f + 2)) * 0.7f)
        }
        for (k in 0 until 6) {
            val w = sinf(t * 1.3f - k * 0.35f) * k * 0.4f; val v = sinf(t * 1.1f + 1.5f - k * 0.35f) * k * 0.4f
            cv.hline(27 + (min(k, 2) + w).roundToInt(), 25 + k, 2, if (k % 2 == 1) tabbyPal.s else tabbyPal.b)
            cv.hline(56 + (min(k, 2) + v).roundToInt(), 25 + k, 2, if (k == 5) tuxPal.w else tuxPal.b)
        }
        // laser in trasparenza: sfumando ritorna il pixel di sotto
        if (a > 0) {
            val h = 0xC01E3A
            for (k in 1 until trailN) blend(trailX[k], trailY[k], h, a * (0.75f - k * 0.18f))
            blend(laserX - 1, laserY, h, a * 0.6f); blend(laserX + 1, laserY, h, a * 0.6f)
            blend(laserX, laserY - 1, h, a * 0.6f); blend(laserX, laserY + 1, h, a * 0.6f)
            blend(laserX, laserY, 0xFF4460, a)
        }
    }

    // ===================================================== SCALA MOBILE
    // la camera sale con la coppia; cielo > pilastri > balaustra e corrimano > gradini > coppia
    private fun treadY(x: Int) = 30 - (x / 6) * 2
    private val escStars = intArrayOf(5, 2, 17, 5, 41, 1, 58, 3, 11, 8, 62, 7, 20, 1, 47, 9)
    private val duo = arrayOf(
        "..HHH........",
        ".HHHH...RRR..",
        ".HHFF..RRRRR.",
        ".HFFF..FFRRR.",
        "..FFF..FFRRR.",
        "..gF....FRRr.",
        ".NNNN..CCRRr.",
        "gNNNNNCCCCRr.",
        "gNNNNNNNNnCr.",
        "gNNNCCCCCnCg.",
        "gNNNNnCCCCCg.",
        "gNNNNnCCCCCg.",
        ".NNNN.CCCCCg.",
        ".TTTT..CCCc..",
        ".TT.TT.JJ.JJ.",
        ".TT.TT.QQ.QQ.",
        ".TT.TT.......",
        ".QQ.QQ.......",
    )
    private fun escalator(now: Long) {
        val t = (now % 100_000_000L) / 1000f
        for (y in 0 until MH) cv.hline(0, y, MW, if (y < 16) mix(0x0E1430, 0x5A3350, y / 16f) else mix(0x5A3350, 0xB86A3C, (y - 16) / 15f))
        val so = (now / 700 % MW).toInt()
        for (i in 0 until 8) blend((escStars[i * 2] - so + MW) % MW, escStars[i * 2 + 1], 0xFFE9C8, 0.35f + 0.35f * (0.5f + 0.5f * sinf(t * 1.2f + i)))
        cv.fillCircle(11, 6, 3, 0xF2DDA4)
        val slide = (now / 110 % 18).toInt()
        var x0 = -slide
        while (x0 < MW) {
            val d = min(max(x0, 0) / 6 * 2, 20)
            for (k in 0..1) if (x0 + k in 0 until MW) cv.vline(x0 + k, 9, max(0, 21 - d), if (k == 1) 0x2E2A44 else 0x3E3858)
            blend(x0 + 9, 12, 0xFFD890, 0.9f); blend(x0 + 8, 12, 0xFFD890, 0.35f); blend(x0 + 10, 12, 0xFFD890, 0.35f)
            x0 += 18
        }
        val flow = (now / 110 % 9).toInt()
        for (x in 0 until MW) {
            val ry = 22 - x / 3
            for (y in ry + 2 until treadY(x)) blend(x, y, 0x8FA6C8, 0.16f)
            cv.px(x, ry, if ((x + flow) % 9 < 2) 0xFFC765 else 0x8A6A4C)
            cv.px(x, ry + 1, 0x3A2C2A)
        }
        for (x in 0 until MW) {
            val y = treadY(x); val edge = x % 6 == 0
            cv.px(x, y, if (edge) 0xE8C27A else 0xA9A8B4)
            cv.px(x, y + 1, if (edge) 0x4A4652 else 0x6E6C7A)
            if (y + 2 < MH) cv.vline(x, y + 2, MH - y - 2, 0x262433)
            if (y + 4 < MH && (x + slide) % 18 == 0) cv.px(x, y + 4, 0xD89A4E)
        }
        for (y in duo.indices) for (x in duo[y].indices) {
            val c = when (duo[y][x]) {
                'H' -> 0x3A2418; 'F' -> 0xE0A67E; 'N' -> 0x2E4A86; 'n' -> 0x20345E; 'T' -> 0x46527A; 'R' -> 0xA04A24; 'r' -> 0x7A3418
                'C' -> 0xC23A48; 'c' -> 0x8E2834; 'J' -> 0x86566A; 'Q' -> 0x1C1A24; 'g' -> 0xFFC870; else -> continue
            }
            cv.px(24 + x, 4 + y, c)
        }
        heart3(29, 0, dim(0xF0506E, (165 + 60 * sinf(t * 2.2f)).toInt()))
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
