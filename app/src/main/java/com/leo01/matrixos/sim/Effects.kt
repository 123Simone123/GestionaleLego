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

    fun tap(name: String, xi: Int, yi: Int, now: Long) {
        val x = xi.coerceIn(1, MW - 2)
        val y = yi.coerceIn(1, MH - 2)
        when (name) {
            "cats" -> { laserX = x; laserY = y; laserUntil = now + 4500 }
            "koi" -> { foodX = x; foodY = y; koiTx = x.toFloat(); koiTy = y.toFloat(); koiFoodUntil = now + 4000 }
            "jelly" -> jel.minByOrNull { abs(it.x - x) + abs(it.y - y) }?.ph = 0f
            "ripples" -> dropAt(x, y, 1200)
            "nebula" -> { novaX = x; novaY = y; novaT = now }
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
    private fun aurora(now: Long) {
        val t = now / 1000f
        for (i in 0 until 18) {
            val x = (i * 37 + 11) % MW
            val y = (i * 13 + 3) % 12
            if (sinf(t * 2 + i) > 0.2f) cv.px(x, y, dim(Col.WHITE, 120))
        }
        for (x in 0 until MW) {
            val c1 = 11 + 4 * sinf(x * 0.11f + t * 0.6f) + 2 * sinf(x * 0.29f - t * 1.1f)
            val c2 = c1 + 6 + 2 * sinf(x * 0.17f + t * 0.9f)
            for (y in 0 until MH) {
                val d1 = abs(y - c1)
                val d2 = abs(y - c2)
                val g = if (d1 < 4) 1 - d1 / 4 else 0f
                val v = if (d2 < 3) 1 - d2 / 3 else 0f
                val sh = 0.75f + 0.25f * sinf(x * 0.5f + t * 3)
                if (g > 0 || v > 0) cv.px(x, y, rgb((v * 150 * sh).toInt(), (g * 230 * sh).toInt(), ((v * 220 + g * 90) * sh).toInt()))
            }
        }
        for (i in 0 until 9) {
            val cx = (i * 7 + 3) % MW
            val h = 4 + (i * 5) % 5
            for (k in 0 until h) cv.hline(cx - k / 2, MH - h + k, k / 2 * 2 + 1, rgb(4, 20, 10))
        }
        cv.hline(0, MH - 1, MW, rgb(4, 20, 10))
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
        for (y in 0 until MH) for (x in 0 until MW) {
            var v = sinf(x * 0.13f + t * 0.4f) + sinf((x + y) * 0.09f - t * 0.3f) +
                sinf(sqrt(((x - 32) * (x - 32) + (y - 16) * (y - 16) * 4).toFloat()) * 0.18f - t * 0.5f)
            v = (v + 3) / 6
            val m = ((v - 0.45f) * 2.2f).coerceIn(0f, 1f)
            val c = ((0.55f - v) * 2.0f).coerceIn(0f, 1f)
            cv.px(x, y, rgb((m * 150).toInt(), (c * 60).toInt(), (m * 120 + c * 140).toInt()))
        }
        for (i in 0 until 22) {
            val x = (i * 41 + 7) % MW
            val y = (i * 23 + 5) % MH
            if (sinf(t * 3 + i * 1.3f) > -0.3f) cv.px(x, y, Col.WHITE)
        }
        val ph = now % 7000
        if (ph < 700) {
            val x = (70 - ph / 8).toInt(); val y = (ph / 40).toInt()
            for (k in 0 until 6) cv.px(x + k, y - k / 2, dim(Col.WHITE, 255 - k * 40))
        }
        if (novaT != 0L && now - novaT < 1500) {
            val r = ((now - novaT) / 60).toInt()
            val v = (255 - (now - novaT) * 255 / 1500).toInt()
            cv.circle(novaX, novaY, r, dim(Col.CYAN, v))
            cv.circle(novaX, novaY, r / 2, dim(Col.WHITE, v))
            cv.fillCircle(novaX, novaY, 1, Col.WHITE)
        }
    }

    // ----------------------------------------------------------- plasma
    private fun plasma(now: Long) {
        val t = now / 1000f
        for (y in 0 until MH) for (x in 0 until MW) {
            val v = sinf(x * 0.12f + t) + sinf(y * 0.2f + t * 1.3f) + sinf((x + y) * 0.08f + t * 0.7f)
            cv.px(x, y, hsv((((v + 3) * 42 + t * 20).toInt()) and 255, 255, 170))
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
    private val catTabby = arrayOf(
        ".O.......O.", ".OP.....PO.", ".OOOOOOOOO.", "OOODOOODOOO", "OOOODDDOOOO", ".OOOOOOOOO.", "..WWOOOWW..",
        ".WWWODOWWW.", "WWWOOOOOWWW", "WWWWODOWWWW", "WWWWOOOWWWW", "WWWWWDWWWWW", "WWWWWWWWWWW", "WWWWWWWWWWW",
    )
    private val catTux = arrayOf(
        ".K.......K.", ".KP.....PK.", ".KKKKKKKKK.", "KKKKKKKKKKK", "KKKKKKKKKKK", ".KKKKKKKKK.", "..KKKKKKK..",
        ".WKKKKKKKW.", "WWKKKKKKKWW", "WWKKKKKKKWW", "WWWKKKKKWWW", "WWWKKKKKWWW", "WWWWKKKWWWW", "WWWWWWWWWWW",
    )
    private fun catCol(c: Char) = when (c) {
        'O' -> rgb(200, 110, 45); 'D' -> rgb(110, 55, 20); 'W' -> rgb(235, 232, 220)
        'K' -> rgb(62, 62, 78); 'P' -> rgb(255, 120, 150); else -> 0
    }
    private fun drawCat(spr: Array<String>, x: Int, y: Int, headDx: Int) {
        for (r in 0 until 14) for (k in 0 until 11) {
            val c = spr[r][k]
            if (c == '.') continue
            cv.px(x + k + (if (r < 6) headDx else 0), y + r, catCol(c))
        }
    }
    private fun heart3(x: Int, y: Int, c: Int) {
        cv.px(x, y, c); cv.px(x + 2, y, c); cv.hline(x, y + 1, 3, c); cv.px(x + 1, y + 2, c)
    }
    private var laserX = 32
    private var laserY = 10
    private var laserUntil = 0L
    private class FloatHeart(var x: Float = 0f, var y: Float = 0f, var born: Long = 0, var on: Boolean = false)
    private val fhearts = Array(4) { FloatHeart() }
    private var nextHeart = 0L
    private fun cats(now: Long) {
        val t = now / 1000f
        for (y in 0 until MH) cv.hline(0, y, MW, rgb(3, 5 + y / 5, 16 + y / 2))
        for (i in 0 until 26) {
            val x = (i * 29 + 5) % MW
            val y = (i * 17 + 2) % 21
            val v = 0.5f + 0.5f * sinf(t * 1.7f + i * 2.1f)
            if (v < 0.25f) continue
            val base = if (i % 7 == 0) rgb(255, 150, 200) else if (i % 5 == 0) rgb(140, 170, 255) else Col.WHITE
            cv.px(x, y, dim(base, (50 + v * 200).toInt()))
        }
        cv.fillCircle(55, 6, 4, rgb(250, 225, 90))
        cv.fillCircle(57, 5, 4, rgb(3, 5, 17))
        val ph = now % 9000
        if (ph < 600) {
            val x = (6 + ph / 20).toInt(); val y = (1 + ph / 90).toInt()
            for (k in 0 until 5) cv.px(x - k, y - k / 2, dim(Col.WHITE, 255 - k * 50))
        }
        cv.fillRoundRect(13, 26, 38, 6, 3, rgb(205, 185, 145))
        cv.hline(15, 26, 34, rgb(240, 225, 185))
        cv.hline(15, 31, 34, rgb(140, 115, 80))
        val laser = laserUntil > now
        val lx = laserX + if (laser) (2 * sinf(t * 9)).toInt() else 0
        val ly = laserY + if (laser) (1.5f * cosf(t * 7)).toInt() else 0
        var hd1 = 0
        var hd2 = 0
        if (laser) {
            hd1 = if (lx < 22) -1 else if (lx > 30) 1 else 0
            hd2 = if (lx < 34) -1 else if (lx > 42) 1 else 0
        } else if (sinf(t * 0.35f) > 0.85f) { hd1 = 1; hd2 = -1 }
        for (k in 0 until 7) {
            val s = sinf(t * 1.8f + k * 0.55f) * (k * 0.25f)
            cv.px(18 - k, 25 + s.roundToInt() + (if (k > 3) 1 else 0), catCol(if (k % 3 == 2) 'D' else 'O'))
            cv.px(46 + k, 25 - s.roundToInt() + (if (k > 3) 1 else 0), catCol('K'))
        }
        drawCat(catTabby, 19, 13, hd1)
        drawCat(catTux, 34, 13, hd2)
        if ((now / 1700) % 5 == 0L) cv.px(20 + hd1, 13, rgb(3, 5, 17))
        if ((now / 2300) % 4 == 1L) cv.px(44 + hd2, 13, rgb(3, 5, 17))
        if (now > nextHeart) {
            nextHeart = now + 2200 + rnd(2000)
            fhearts.firstOrNull { !it.on }?.let { it.x = 30f + rnd(5) - 2; it.y = 13f; it.born = now; it.on = true }
        }
        for (h in fhearts) {
            if (!h.on) continue
            val a = (now - h.born) / 1000f
            if (a > 4) { h.on = false; continue }
            heart3((h.x + sinf(a * 3) * 1.5f).toInt(), (h.y - a * 3.2f).toInt(), dim(Col.PINK, (255 - a * 55).toInt()))
        }
        if (laser) { cv.px(lx, ly, Col.RED); cv.px(lx + 1, ly, dim(Col.RED, 120)); cv.px(lx, ly + 1, dim(Col.RED, 120)) }
    }

    // ===================================================== SCALA MOBILE
    private val couple = arrayOf(
        "...##.......", "..####..##..", "..####.####.", "...##..####.", "..######.##.", ".###########", ".###########",
        ".##########.", "..#########.", "..########..", "..########..", "...#######..", "...###.###..", "...###.###..",
        "...##...##..", "...##...##..", "...##...##..", "...##...##..", "..###...##..", "........###.",
    )
    private val bands = longArrayOf(0x1A2C8C, 0x2448B4, 0x3A78D8, 0x62B4EE, 0xA8DCF0, 0xF4E08A, 0xF8C84A, 0xF4A830, 0xEE8A1E, 0xE07014, 0xD0600E)
    private fun escY(x: Float) = 31.5f - (x - 4) * 0.47f
    private fun escalator(now: Long) {
        val t = now / 1000f
        for (y in 0 until MH) cv.hline(0, y, MW, rgb24(bands[minOf(10, y / 3)]))
        val off = (t * 7f) % 18f
        for (i in -1 until 6) {
            val x0 = i * 18 + 18 - off
            val x = x0.toInt()
            val top = escY(x0).toInt() - 18
            val tt = maxOf(0, top)
            cv.fillRect(x, tt, 2, 31 - tt, rgb(150, 175, 210))
            cv.px(x + 4, top + 3, rgb(255, 245, 190))
            cv.px(x + 7, top + 6, rgb(255, 210, 120))
            cv.fillRect(x + 9, top + 1, 5, 3, rgb(190, 215, 235))
        }
        cv.fillCircle(29, 13, 13, rgb(246, 238, 205))
        for (k in 0 until 5) cv.circle(29, 13, 13 - k, mix(rgb(222, 210, 170), rgb(246, 238, 205), k / 5f))
        cv.fillCircle(31, 11, 9, rgb(248, 242, 215))
        for (x in 0 until MW) {
            val ys = escY(x.toFloat()).toInt()
            for (y in ys + 1 until MH) cv.px(x, y, if (y - ys < 3) rgb(38, 34, 48) else rgb(16, 14, 26))
            cv.px(x, ys - 8, rgb(30, 28, 36))
        }
        val lo = (t * 7f) % 11f
        var lx = -lo
        while (lx < 70) { val y = escY(lx).toInt() + 6; if (y < MH) cv.px(lx.toInt(), y, rgb(90, 120, 170)); lx += 11 }
        val so = (t * 6f) % 6f
        var s = -so
        while (s < 70) { val x = s.toInt(); val y = escY(s).toInt(); cv.px(x, y, rgb(255, 190, 60)); cv.px(x + 1, y, rgb(200, 130, 30)); s += 6 }
        val cx = 26
        val base = escY((cx + 4).toFloat()).toInt()
        for (r in 0 until 20) for (k in 0 until 12) if (couple[r][k] == '#') cv.px(cx + k, base - 19 + r, rgb(12, 10, 20))
        cv.px(cx + 3, base - 19, rgb(60, 40, 40))
        val beat = abs(sinf(t * 2.6f))
        heart3(cx + 5, base - 23 - (if (beat > 0.7f) 1 else 0), dim(rgb(255, 40, 80), (150 + beat * 105).toInt()))
    }

    // ============================================================== KOI
    private var koiCx = 32f
    private var koiCy = 16f
    private var koiTx = 32f
    private var koiTy = 16f
    private var koiFoodUntil = 0L
    private var foodX = 0
    private var foodY = 0
    private fun koiPos(f: Int, tt: Float): Pair<Float, Float> =
        if (f == 0) Pair(koiCx + 22 * sinf(tt * 0.42f), koiCy + 10 * sinf(tt * 0.84f + 0.6f))
        else Pair(koiCx + 20 * sinf(-tt * 0.37f + 2.2f), koiCy + 9 * sinf(tt * 0.61f + 1.3f))
    private fun pad(x: Int, y: Int, r: Int, notch: Float, flower: Boolean) {
        cv.fillCircle(x, y, r, rgb(25, 120, 60))
        cv.circle(x, y, r, rgb(40, 170, 85))
        for (k in 0..r) cv.px(x + (k * cosf(notch)).roundToInt(), y + (k * sinf(notch)).roundToInt(), rgb(4, 14, 42))
        if (flower) {
            cv.px(x - 1, y - 1, rgb(255, 130, 190)); cv.px(x + 1, y - 1, rgb(255, 130, 190))
            cv.px(x, y - 2, rgb(255, 160, 210)); cv.px(x, y, rgb(255, 130, 190)); cv.px(x, y - 1, Col.YELLOW)
        }
    }
    private val skin = arrayOf(
        intArrayOf(rgb(250, 250, 245), rgb(250, 250, 245), rgb(240, 70, 30), rgb(250, 250, 245), rgb(240, 90, 30), rgb(240, 70, 30), rgb(250, 250, 245), rgb(255, 140, 60)),
        intArrayOf(rgb(255, 200, 40), rgb(255, 190, 40), rgb(255, 170, 30), rgb(30, 30, 30), rgb(255, 170, 30), rgb(255, 150, 20), rgb(255, 170, 30), rgb(255, 210, 90)),
    )
    private fun koi(now: Long) {
        val t = now / 1000f
        koiCx += (koiTx - koiCx) * 0.02f; koiCy += (koiTy - koiCy) * 0.02f
        if (koiFoodUntil <= now) { koiTx = 32f; koiTy = 16f }
        for (y in 0 until MH) for (x in 0 until MW) {
            val v = sinf(x * 0.33f + t * 1.1f) + sinf(y * 0.47f - t * 0.9f) + sinf((x + y) * 0.21f + t * 0.6f)
            cv.px(x, y, if (v > 2.15f) rgb(22, 62, 120) else if (v > 1.5f) rgb(12, 38, 86) else rgb(4, 14, 42))
        }
        pad(9, 6, 4, 0.6f + sinf(t * 0.3f) * 0.1f, false)
        pad(54, 24, 5, 3.6f, true)
        pad(58, 5, 2, 2.0f, false)
        if (koiFoodUntil > now) {
            val a = 4000 - (koiFoodUntil - now)
            if (a < 1200) cv.circle(foodX, foodY, (a / 200).toInt(), dim(rgb(120, 180, 255), (255 - a / 5).toInt()))
            cv.px(foodX, foodY, rgb(230, 190, 120))
        }
        for (f in 0..1) {
            val px = FloatArray(8)
            val py = FloatArray(8)
            for (s in 0 until 8) { val p = koiPos(f, t - s * 0.11f); px[s] = p.first; py[s] = p.second }
            val dx = px[6] - px[7]; val dy = py[6] - py[7]
            val len = sqrt(dx * dx + dy * dy) + 0.001f
            val nx = -dy / len; val ny = dx / len
            val flap = sinf(t * 8 + f) * 1.4f
            cv.px((px[7] + nx * (1.5f + flap)).roundToInt(), (py[7] + ny * (1.5f + flap)).roundToInt(), skin[f][7])
            cv.px((px[7] - nx * (1.5f - flap)).roundToInt(), (py[7] - ny * (1.5f - flap)).roundToInt(), skin[f][7])
            for (s in 7 downTo 0) {
                cv.px(px[s].roundToInt(), py[s].roundToInt(), skin[f][s])
                if (s <= 5) {
                    val a = if (s == 0) 1 else s - 1
                    val b = if (s == 0) 1 else s
                    val ddx = if (s == 0) px[0] - px[1] else px[a] - px[b]
                    val ddy = if (s == 0) py[0] - py[1] else py[a] - py[b]
                    val l = sqrt(ddx * ddx + ddy * ddy) + 0.001f
                    val w = if (s <= 3) 1.0f else 0.6f
                    cv.px((px[s] - ddy / l * w).roundToInt(), (py[s] + ddx / l * w).roundToInt(), skin[f][s])
                    if (s in 1..3) cv.px((px[s] + ddy / l * w).roundToInt(), (py[s] - ddx / l * w).roundToInt(), skin[f][s])
                }
            }
            cv.px(px[0].roundToInt(), py[0].roundToInt(), if (f == 0) rgb(255, 255, 255) else rgb(255, 230, 120))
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
