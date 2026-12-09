package com.leo01.matrixos.sim

import com.leo01.matrixos.data.Flight
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Display virtuale: quando il pannello vero non è collegato l'app disegna da sola
 * le stesse schermate del firmware (screensaver, radar, messaggi, pixel art, giochi…).
 */
class Sim {
    val cv = Canvas64()
    private val fx = Effects(cv)

    var view = "ambient"
    var fxName = "cats"
    var lavaPal: Int
        get() = fx.lavaPal
        set(v) { fx.lavaPal = v }
    var power = true
    var flights: List<Flight> = emptyList()
    var place = ""
    var radius = 25
    var priority = "nearest"
    var focusHex = ""
    var countdowns = JSONArray()
    var wxCode = -1
    var wxTemp = 0.0
    var statCount = 0

    // messaggio
    var msgOn = false
    private var msgText = ""
    private var msgColor = Col.AMBER
    private var msgAnim = "scroll"
    private var msgStart = 0L
    private var msgUntil = 0L

    // pixel art
    val pixel = IntArray(MW * MH)

    // timer
    var timerOn = false
    var timerLabel = "TIMER"
    private var timerStart = 0L
    var timerTotal = 0L

    fun msgLeft(now: Long) = if (msgUntil == 0L) -1 else ((msgUntil - now) / 1000).toInt()
    fun timerLeft(now: Long) = if (!timerOn) 0 else ((timerTotal - (now - timerStart)) / 1000).toInt().coerceAtLeast(0)

    /** Applica un comando nello stesso formato JSON del WebSocket. */
    fun handle(o: JSONObject, now: Long = System.currentTimeMillis()) {
        when (o.optString("cmd")) {
            "view" -> switchView(o.optString("v", "clock"))
            "fx" -> { fxName = o.optString("name", fxName); if (o.has("pal")) lavaPal = o.optInt("pal"); switchView("ambient") }
            "fxtap" -> fx.tap(fxName, o.optInt("x", 32), o.optInt("y", 16), now)
            "msg" -> if (o.optLong("at", 0) * 1000 <= now + 5000) {
                msgOn = true
                msgText = o.optString("text")
                msgColor = parseColor(o.optString("color"), Col.AMBER)
                msgAnim = o.optString("anim", "scroll").ifBlank { "scroll" }
                msgStart = now
                val d = o.optInt("dur", 20)
                msgUntil = if (d > 0) now + d * 1000L else 0L
            }
            "restore" -> { msgOn = false; focusHex = "" }
            "focus" -> { focusHex = o.optString("hex"); switchView("radar") }
            "px" -> {
                val p = o.optJSONArray("p") ?: return
                var i = 0
                while (i + 2 < p.length()) {
                    val x = p.optInt(i); val y = p.optInt(i + 1)
                    if (x in 0 until MW && y in 0 until MH) pixel[y * MW + x] = p.optInt(i + 2) and 0xFFFFFF
                    i += 3
                }
                if (view != "pixel" || msgOn) switchView("pixel")
            }
            "pxclear" -> { pixel.fill(0); switchView("pixel") }
            "pxfill" -> { pixel.fill(o.optInt("c") and 0xFFFFFF); switchView("pixel") }
            "game" -> switchView(o.optString("name", "snake"))
            "key" -> gameKey(o.optString("k", "a"))
            "timer" -> { timerOn = true; timerStart = now; timerTotal = o.optInt("sec", 1500) * 1000L; timerLabel = o.optString("label", "TIMER"); switchView("timer") }
            "timerstop" -> timerOn = false
            "power" -> power = o.optBoolean("on", !power)
            "watch" -> switchView("watch")
        }
    }

    fun canvas(px: IntArray) {
        for (i in pixel.indices) pixel[i] = px[i] and 0xFFFFFF
        switchView("pixel")
    }

    private fun switchView(v: String) {
        view = v
        msgOn = false
        if (v == "snake" || v == "flappy") { if (game != v) gameStart(v) } else game = ""
    }

    fun shown(now: Long): String {
        if (msgOn && msgUntil != 0L && now > msgUntil) msgOn = false
        return if (msgOn) "message" else view
    }

    /** Disegna un fotogramma e lo restituisce in ARGB. */
    fun render(now: Long): IntArray {
        cv.fill(0)
        cv.noClip()
        if (power) when (shown(now)) {
            "radar" -> vRadar(now)
            "map" -> vMap(now)
            "clock" -> vClock(now)
            "countdown" -> vCountdown(now)
            "stats" -> vStats()
            "timer" -> vTimer(now)
            "message" -> vMessage(now)
            "pixel" -> System.arraycopy(pixel, 0, cv.buf, 0, pixel.size)
            "ambient" -> fx.render(fxName, now)
            "snake", "flappy" -> gameRender(now)
            "fids" -> vFids(now)
            else -> vPlaceholder(view)
        }
        return IntArray(cv.buf.size) { if (cv.buf[it] == 0) 0 else (0xFF000000.toInt() or cv.buf[it]) }
    }

    // ------------------------------------------------------------- viste
    private val planeSide = arrayOf("TT...........", "TTT..........", ".TTT...WW....", "BBBBBBBBBBBB.", "BBBBBBBBBBBBB", "......WWW....", ".....EE......")
    private fun drawLogo(x: Int, y: Int, c1: Int, c2i: Int) {
        val c2 = if (c1 == c2i) Col.GREY else c2i
        for (r in planeSide.indices) for (k in planeSide[r].indices) {
            val ch = planeSide[r][k]
            val col = when (ch) { 'T' -> c1; 'B' -> if (r == 4) dim(c2, 200) else c2; 'W' -> dim(c1, 170); 'E' -> Col.GREY; else -> -1 }
            if (col >= 0) cv.px(x + k, y + r, col)
        }
    }
    private fun altColor(f: Flight) = when { f.ground -> Col.GREY; f.alt < 5000 -> Col.GREEN; f.alt < 15000 -> Col.CYAN; else -> Col.YELLOW }
    private fun thousands(v: Int) = "%,d".format(Locale.US, v)
    private fun pick(now: Long): Flight? {
        if (flights.isEmpty()) return null
        if (focusHex.isNotBlank()) flights.firstOrNull { it.hex == focusHex }?.let { return it }
        return when (priority) {
            "lowest" -> flights.filter { !it.ground }.minByOrNull { it.alt } ?: flights[0]
            "cycle" -> flights[((now / 6000) % flights.size).toInt()]
            else -> flights[0]
        }
    }
    private fun arrowUpDown(x: Int, y: Int, vr: Int) {
        if (vr > 300) { cv.px(x + 2, y, Col.GREEN); cv.hline(x + 1, y + 1, 3, Col.GREEN); cv.hline(x, y + 2, 5, Col.GREEN); cv.vline(x + 2, y + 3, 3, Col.GREEN) }
        else if (vr < -300) { cv.vline(x + 2, y, 3, Col.RED); cv.hline(x, y + 3, 5, Col.RED); cv.hline(x + 1, y + 4, 3, Col.RED); cv.px(x + 2, y + 5, Col.RED) }
        else cv.hline(x, y + 3, 5, Col.GREY)
    }

    private fun vRadar(now: Long) {
        val f = pick(now)
        if (f == null) {
            val cx = 52; val cy = 16
            cv.circle(cx, cy, 10, Col.DGREY); cv.circle(cx, cy, 5, Col.DGREY)
            val a = (now % 3000) / 3000.0 * 2 * PI
            cv.line(cx, cy, cx + (10 * sin(a)).toInt(), cy - (10 * cos(a)).toInt(), Col.GREEN)
            cv.txtS(1, 4, "CLEAR SKIES", Col.AMBER)
            cv.txtS(1, 13, place.uppercase().take(11), Col.CYAN)
            cv.txtS(1, 22, "${radius}KM RADIUS", Col.GREY)
            return
        }
        drawLogo(0, 0, f.color and 0xFFFFFF, Col.WHITE)
        cv.marquee(15, 63, 0, f.fl.ifBlank { f.cs }.uppercase(), Col.WHITE, true, now)
        cv.txtS(0, 9, if (f.from.isNotBlank()) "${f.from}>${f.to}" else f.type, Col.CYAN)
        cv.txtSR(63, 9, "%.1fKM".format(Locale.US, f.dist), Col.WHITE)
        val info = (if (f.ground) "ON GROUND - ${f.gs} KT" else "${thousands(f.alt)} FT - ${f.gs} KT") + " - ${f.type} - "
        cv.marquee(0, 56, 16, info, Col.AMBER, true, now, 20)
        arrowUpDown(58, 16, f.vr)
        cv.txtS(0, 26, f.reg.ifBlank { f.hex }.uppercase(), Col.GREY)
        cv.txtSR(63, 26, f.brg, Col.AMBER)
    }

    private fun brgDeg(c: String) = when (c) { "N" -> 0; "NE" -> 45; "E" -> 90; "SE" -> 135; "S" -> 180; "SW" -> 225; "W" -> 270; "NW" -> 315; else -> 0 }
    private fun vMap(now: Long) {
        val cx = 15; val cy = 16; val r = 15
        cv.circle(cx, cy, r, dim(Col.GREEN, 70)); cv.circle(cx, cy, r / 2, dim(Col.GREEN, 50))
        cv.hline(cx - r, cy, 2 * r + 1, dim(Col.GREEN, 30)); cv.vline(cx, cy - r, 2 * r + 1, dim(Col.GREEN, 30))
        cv.px(cx, cy - r, Col.RED); cv.txtS(cx + 2, 0, "N", Col.RED)
        val a = (now % 4000) / 4000.0 * 2 * PI
        cv.line(cx, cy, cx + (r * sin(a)).toInt(), cy - (r * cos(a)).toInt(), dim(Col.GREEN, 110))
        cv.px(cx, cy, Col.WHITE)
        for (f in flights) {
            val d = (f.dist / radius * r)
            val br = Math.toRadians((if (f.brgDeg >= 0) f.brgDeg else brgDeg(f.brg)).toDouble())
            val x = cx + (d * sin(br)).roundToInt(); val y = cy - (d * cos(br)).roundToInt()
            val tr = Math.toRadians(f.trk.toDouble())
            val c = altColor(f)
            cv.line(x, y, x + (3 * sin(tr)).roundToInt(), y - (3 * cos(tr)).roundToInt(), dim(c, 110))
            cv.px(x, y, c)
        }
        cv.txtS(34, 0, "RADAR", Col.CYAN)
        cv.txtSR(63, 0, "${flights.size}", Col.WHITE)
        val f = pick(now)
        if (f != null) {
            cv.txtS(34, 8, f.fl.ifBlank { f.cs }.uppercase().take(7), Col.WHITE)
            cv.txtS(34, 15, if (f.ground) "GND" else "%03dFL".format(f.alt / 100), altColor(f))
            cv.txtS(34, 22, "%.1fKM".format(Locale.US, f.dist), Col.AMBER)
        } else cv.txtS(34, 12, "EMPTY", Col.GREY)
        cv.fillRect(34, 29, 3, 2, Col.GREEN); cv.fillRect(40, 29, 3, 2, Col.CYAN); cv.fillRect(46, 29, 3, 2, Col.YELLOW)
    }

    private fun vClock(now: Long) {
        val c = Calendar.getInstance()
        val hm = SimpleDateFormat(if ((now / 1000) % 2 == 0L) "HH:mm" else "HH mm", Locale.US).format(Date(now))
        cv.txtB(0, 0, hm, Col.WHITE, 2)
        cv.txtS(0, 17, SimpleDateFormat("EEE dd MMM", Locale.US).format(c.time).uppercase(), Col.GREY)
        if (wxCode >= 0) {
            cv.txtSR(63, 17, "${wxTemp.roundToInt()}C", if (wxTemp < 0) Col.CYAN else Col.AMBER)
            if (wxCode <= 1) {
                cv.fillCircle(56, 26, 3, Col.YELLOW)
                for (i in 0 until 8) {
                    val a = i * PI / 4 + now / 3000.0
                    cv.px(56 + (6 * cos(a)).roundToInt(), 26 + (6 * sin(a)).roundToInt(), Col.AMBER)
                }
            }
        }
    }

    private fun vCountdown(now: Long) {
        val nowS = now / 1000
        var best: JSONObject? = null
        for (i in 0 until countdowns.length()) {
            val o = countdowns.optJSONObject(i) ?: continue
            if (o.optLong("t") > nowS && (best == null || o.optLong("t") < best.optLong("t"))) best = o
        }
        if (best == null) { cv.txtSC(8, "COUNTDOWN", Col.AMBER); cv.txtSC(18, "NO EVENTS", Col.GREY); return }
        val left = best.optLong("t") - nowS
        when (best.optString("i")) {
            "heart" -> drawHeart(0, 0, Col.PINK, 1)
            "star" -> cv.fillCircle(4, 3, 3, Col.YELLOW)
            else -> drawLogo(0, 0, rgb(0, 60, 160), Col.WHITE)
        }
        cv.marquee(15, 63, 1, best.optString("n").uppercase(), Col.CYAN, false, now)
        val days = left / 86400
        if (days > 0) {
            cv.txtB(0, 10, "$days", Col.WHITE, 2)
            cv.txtS(cv.wB("$days", 2) + 2, 18, if (days == 1L) "DAY" else "DAYS", Col.AMBER)
            cv.txtS(0, 27, "%02d:%02d:%02d".format((left % 86400) / 3600, (left % 3600) / 60, left % 60), Col.GREY)
        } else {
            cv.txtBC(10, "%02d:%02d".format(left / 3600, (left % 3600) / 60), Col.WHITE, 2)
            cv.txtSC(27, "%02d SEC".format(left % 60), Col.AMBER)
        }
    }

    private fun vStats() {
        cv.txtS(0, 0, "SKY TODAY", Col.CYAN)
        cv.txtB(0, 8, "$statCount", Col.WHITE, 2)
        cv.txtS(cv.wB("$statCount", 2) + 2, 16, "FLIGHTS", Col.GREY)
    }

    private fun vTimer(now: Long) {
        cv.txtSC(1, timerLabel.uppercase(), Col.AMBER)
        if (!timerOn) { cv.txtBC(12, "--:--", Col.GREY, 2); return }
        val el = now - timerStart
        if (el >= timerTotal) {
            val v = 80 + (175 * (0.5 + 0.5 * sin(now / 300.0))).toInt()
            cv.txtBC(10, "DONE", dim(Col.GREEN, v), 2)
            cv.fillRect(0, 28, MW, 3, dim(Col.GREEN, v))
            return
        }
        val left = (timerTotal - el + 999) / 1000
        cv.txtBC(9, "%02d:%02d".format(left / 60, left % 60), Col.WHITE, 2)
        cv.drawRect(0, 27, MW, 5, Col.DGREY)
        cv.fillRect(1, 28, (el * 62 / timerTotal).toInt(), 3, Col.CYAN)
    }

    private val heart = arrayOf(".XX...XX.", "XXXX.XXXX", "XXXXXXXXX", "XXXXXXXXX", ".XXXXXXX.", "..XXXXX..", "...XXX...", "....X....")
    private fun drawHeart(x: Int, y: Int, c: Int, s: Int) {
        for (r in heart.indices) for (k in heart[r].indices) if (heart[r][k] == 'X') cv.fillRect(x + k * s, y + r * s, s, s, c)
    }

    private val bannerPlane = arrayOf(
        "................BBB.",
        "...............BBBB.",
        "........WW....BBBBB.",
        ".......WWW...BBBBBB.",
        "...CCWWWWWWWWWWWWWW.",
        ".WWWWWWWWWWWWWWWWWW.",
        "WWWWWWWWWWWWWWWWWW..",
        "...GGGGGGGGGGGGGGG..",
        ".......GGGG.........",
        "........BBB.........",
        ".........BB.........",
    )

    private fun vMessage(now: Long) {
        val s = msgText
        val c = msgColor
        val t = now - msgStart
        val n = s.length
        when (msgAnim) {
            "plane" -> {
                // aereo stilizzato fermo a sinistra (x 1..20, y 10..20), cavo e striscione da destra
                for (r in bannerPlane.indices) for (k in 0 until 20) {
                    val col = when (bannerPlane[r][k]) { 'W' -> 0xF8FAFC; 'C' -> 0x0F172A; 'B' -> 0x38BDF8; 'G' -> 0x94A3B8; else -> -1 }
                    if (col >= 0) cv.px(1 + k, 10 + r, col)
                }
                cv.hline(20, 15, 3, 0x64748B)
                val w = cv.wB(s)
                val x = 64 - ((t * 24 / 1000) % (41 + w)).toInt()
                cv.clip(23, 12, 63, 19)
                cv.fillRect(x - 2, 12, w + 4, 8, dim(c, 40))
                cv.txtB(x, 12, s, c)
                cv.noClip()
            }
            "heart" -> {
                val beat = abs(sin(t / 260.0)).toFloat()
                drawHeart(2, if (beat > 0.6f) 11 else 12, dim(Col.RED, 120 + (135 * beat).toInt()), 1)
                cv.marquee(13, 63, 9, s, c, true, t, 26, 2, always = true)
            }
            "ticker" -> {
                cv.txtSC(0, "ATC DISPATCH", Col.GREEN)
                var x = 0
                while (x < MW) { cv.px(x, 7, if ((x / 2 + t / 120) % 4 != 0L) dim(Col.AMBER, 90) else Col.AMBER); x += 2 }
                cv.marquee(0, 63, 13, s, c, true, t, 26, 2, always = true)
            }
            "static" -> when {
                n <= 5 -> cv.txtBC(9, s, c, 2)
                n <= 10 -> cv.txtBC(12, s, c)
                else -> { var line = 0; while (line < 4 && line * 10 < n) { cv.txtB(1, line * 8, s.substring(line * 10, minOf(n, line * 10 + 10)), c); line++ } }
            }
            else -> if (n <= 5) cv.txtBC(9, s, c, 2) else cv.marquee(0, 63, 9, s, c, true, t, 30, 2, always = true)
        }
    }

    /** Anteprima del tabellone partenze (il display vero usa i dati Swedavia). */
    private fun vFids(now: Long) {
        cv.fillRect(0, 0, MW, 7, rgb(20, 20, 30))
        cv.txtS(1, 1, "DEPARTURES ARN", Col.AMBER)
        val rows = arrayOf(arrayOf("SK1420", "CPH", "14:25"), arrayOf("LH2415", "MUC", "15:10"))
        rows.forEachIndexed { i, r ->
            val y = 10 + i * 11
            cv.txtS(1, y, r[0], Col.WHITE)
            cv.txtS(27, y, r[1], Col.CYAN)
            cv.txtSR(63, y, r[2], Col.YELLOW)
        }
        // "flip" dei caratteri come in un tabellone split-flap
        val flip = ((now / 90) % 40).toInt()
        if (flip < 6) cv.fillRect(27 + (flip % 3) * 4, 10, 3, 5, rgb(60, 60, 70))
        cv.hline(0, 20, MW, rgb(30, 30, 40))
    }

    private fun vPlaceholder(v: String) {
        cv.txtSC(9, v.uppercase().take(15), Col.CYAN)
        cv.txtSC(18, "PREVIEW", Col.GREY)
    }

    // ------------------------------------------------------------- giochi
    var game = ""
    var score = 0
    var over = false
    private val snake = ArrayDeque<IntArray>()
    private var sdx = 1; private var sdy = 0; private var ndx = 1; private var ndy = 0
    private var foodX = 20; private var foodY = 8
    private var sTick = 0L
    private var by = 16f; private var bvy = 0f
    private class Pipe(var x: Float, var gap: Int, var scored: Boolean)
    private val pipes = Array(3) { Pipe(0f, 10, false) }
    private var gameT = 0L

    private fun placeFood() {
        repeat(50) {
            foodX = Random.nextInt(32); foodY = Random.nextInt(16)
            if (snake.none { it[0] == foodX && it[1] == foodY }) return
        }
    }
    private fun gameStart(name: String) {
        game = name; score = 0; over = false; gameT = 0
        if (name == "snake") {
            snake.clear()
            for (i in 0 until 4) snake.addLast(intArrayOf(10 - i, 8))
            sdx = 1; ndx = 1; sdy = 0; ndy = 0
            placeFood()
        } else {
            by = 14f; bvy = 0f
            for (i in 0 until 3) { pipes[i].x = 70f + i * 24; pipes[i].gap = 8 + Random.nextInt(14); pipes[i].scored = false }
        }
    }
    private fun gameKey(k: String) {
        if (over && (k == "a" || k == "up")) { gameStart(game); return }
        if (game == "snake") when {
            k == "up" && sdy == 0 -> { ndx = 0; ndy = -1 }
            k == "down" && sdy == 0 -> { ndx = 0; ndy = 1 }
            k == "left" && sdx == 0 -> { ndx = -1; ndy = 0 }
            k == "right" && sdx == 0 -> { ndx = 1; ndy = 0 }
        } else if (game == "flappy" && (k == "a" || k == "up")) bvy = -26f
    }
    private fun gameRender(now: Long) {
        if (game.isBlank()) gameStart(view)
        val dt = if (gameT != 0L) ((now - gameT) / 1000f).coerceIn(0f, 0.05f) else 0f
        gameT = now
        if (game == "snake") {
            if (!over && now - sTick > maxOf(70, 140 - score * 3)) {
                sTick = now
                sdx = ndx; sdy = ndy
                val hx = (snake.first[0] + sdx + 32) % 32
                val hy = (snake.first[1] + sdy + 16) % 16
                if (snake.any { it[0] == hx && it[1] == hy }) over = true
                if (!over) {
                    snake.addFirst(intArrayOf(hx, hy))
                    if (hx == foodX && hy == foodY) { score++; placeFood() } else snake.removeLast()
                }
            }
            cv.drawRect(0, 0, MW, MH, rgb(10, 30, 20))
            var head = true
            for (s in snake) { cv.fillRect(s[0] * 2, s[1] * 2, 2, 2, if (head) Col.YELLOW else Col.GREEN); head = false }
            if ((now / 250) % 2 == 1L) cv.fillRect(foodX * 2, foodY * 2, 2, 2, Col.RED) else cv.px(foodX * 2, foodY * 2, Col.RED)
        } else {
            if (!over) {
                bvy += 70 * dt
                by += bvy * dt
                if (by < 0) { by = 0f; bvy = 0f }
                for (p in pipes) {
                    p.x -= 18 * dt
                    if (p.x < -5) { p.x = pipes.maxOf { it.x } + 24; p.gap = 6 + Random.nextInt(16); p.scored = false }
                    if (!p.scored && p.x + 4 < 12) { p.scored = true; score++ }
                    if (16 > p.x && 12 < p.x + 4 && (by < p.gap - 6 || by + 3 > p.gap + 6)) over = true
                }
                if (by > MH - 3) over = true
            }
            for (y in 0 until MH) cv.hline(0, y, MW, rgb(0, 10 + y, 30 + y * 2))
            for (p in pipes) {
                val x = p.x.toInt()
                cv.fillRect(x, 0, 4, p.gap - 6, Col.GREEN)
                cv.fillRect(x, p.gap + 6, 4, MH - p.gap - 6, Col.GREEN)
                cv.vline(x, 0, p.gap - 6, rgb(120, 255, 120))
            }
            val y = by.toInt()
            cv.hline(10, y + 1, 6, Col.WHITE); cv.px(10, y, Col.RED); cv.vline(13, y, 3, dim(Col.WHITE, 160)); cv.px(15, y + 1, Col.CYAN)
        }
        val s = "$score"
        cv.txtB(MW - s.length * 6, 0, s, Col.WHITE)
        if (over) {
            cv.fillRect(8, 9, 48, 14, rgb(30, 0, 0)); cv.drawRect(8, 9, 48, 14, Col.RED)
            cv.txtB(11, 12, "GAME OVER", Col.AMBER)
        }
    }

    companion object {
        fun parseColor(s: String?, def: Int): Int = try {
            if (s.isNullOrBlank()) def else s.removePrefix("#").toLong(16).toInt() and 0xFFFFFF
        } catch (e: Exception) { def }
    }
}
