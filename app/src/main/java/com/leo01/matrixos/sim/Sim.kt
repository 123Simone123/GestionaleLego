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
    var fxName = "fire"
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
                // il banner non si taglia mai: la durata si arrotonda al passaggio intero
                val pass = if (msgAnim == "plane") (MW + 24 + msgText.length * 6 - 1 + 2) * 1000L / 24 else 1L
                msgUntil = if (d > 0) now + (d * 1000L + pass - 1) / pass * pass else 0L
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
            "game" -> switchView(o.optString("name", "snake"), now)
            "gameexit" -> exitArcade()
            "key" -> { lastInput = now; gameKey(o.optString("k", "a")) }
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

    /** Secondi senza input dopo i quali una partita si chiude da sola, come sul display. */
    var arcadeIdleSec = 45
    private var lastInput = 0L
    private var beforeGame = "ambient"

    private fun switchView(v: String, now: Long = System.currentTimeMillis()) {
        val toGame = v == "snake" || v == "flappy"
        if (toGame && view != "snake" && view != "flappy") beforeGame = view
        view = v
        msgOn = false
        if (toGame) { if (game != v) { lastInput = now; gameStart(v) } } else { game = ""; score = 0; over = false }
    }
    private fun exitArcade() { if (view == "snake" || view == "flappy") switchView(beforeGame) }

    fun shown(now: Long): String {
        if (msgOn && msgUntil != 0L && now >= msgUntil) msgOn = false
        if (game.isNotBlank() && now - lastInput >= arcadeIdleSec * 1000L) exitArcade()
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
            "spotify" -> vSpotify(now)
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
        // tre righe come nel firmware: y 2..8 (5x7), y 13..19 (5x7), y 24..28 (3x5)
        val soft = rgb(165, 165, 180)
        val emergency = f.sq == "7700" || f.sq == "7600" || f.sq == "7500"
        val sqNow = emergency && (now / 1200) % 2 == 1L
        val type = if (sqNow) f.sq else f.type
        if (type.isNotBlank()) cv.txtSR(63, 4, type, if (sqNow) Col.RED else soft)
        cv.marquee(0, if (type.isBlank()) 63 else 63 - cv.wS(type), 2, f.fl.ifBlank { f.cs }.ifBlank { f.hex }.uppercase(), rgb(215, 215, 225), true, now, 14)

        drawLogo(0, 13, f.color and 0xFFFFFF, Col.WHITE)
        if (f.from.isNotBlank() && f.to.isNotBlank()) {
            if (cv.wB(f.from) + 6 + cv.wB(f.to) - 1 <= 48) {
                cv.txtB(16, 13, f.from, Col.CYAN)
                routeArrow(16 + cv.wB(f.from), 13, accent(f.color and 0xFFFFFF))
                cv.txtB(16 + cv.wB(f.from) + 6, 13, f.to, Col.CYAN)
            } else cv.marquee(16, 63, 13, "${f.from}>${f.to}", Col.CYAN, true, now, 14)
        } else if (f.from.isNotBlank() || f.to.isNotBlank()) cv.txtB(16, 13, f.from + f.to, Col.CYAN)
        else cv.marquee(16, 63, 13, f.reg.ifBlank { f.hex }.uppercase(), soft, true, now, 14)

        val alt = when {
            f.ground -> "GND"
            f.alt < 50 -> ""
            f.alt < 9950 -> "${(f.alt + 50) / 100 * 100}FT"
            else -> "FL${(f.alt + 50) / 100}"
        }
        val gs = if (f.ground || f.gs > 0) "${f.gs}KT" else ""
        val dist = if (f.dist < 1) "<1KM" else "${f.dist.roundToInt()}KM"
        val wa = maxOf(0, cv.wS(alt) - 1); val wg = maxOf(0, cv.wS(gs) - 1); val wd = cv.wS(dist) - 1
        if (wa + wg + wd + 6 <= 64) {
            cv.txtS(0, 24, alt, altColor(f))
            cv.txtS(wa + (64 - wa - wg - wd) / 2, 24, gs, soft)
            cv.txtS(64 - wd, 24, dist, Col.AMBER)
        } else cv.marquee(0, 63, 24, "$alt $gs $dist", altColor(f), false, now, 14)
        if (emergency && (now / 400) % 2 == 1L) cv.drawRect(0, 0, MW, MH, Col.RED)
    }

    /** Colore della compagnia schiarito quanto basta per vedersi sui LED. */
    private fun accent(c: Int): Int {
        val m = maxOf(rr(c), gg(c), bb(c))
        return if (m in 1 until 200) rgb(rr(c) * 200 / m, gg(c) * 200 / m, bb(c) * 200 / m) else c
    }
    private fun routeArrow(x: Int, y: Int, c: Int) {
        cv.hline(x, y + 3, 5, c); cv.px(x + 2, y + 1, c); cv.px(x + 3, y + 2, c); cv.px(x + 3, y + 4, c); cv.px(x + 2, y + 5, c)
    }

    /** Schermata Spotify senza display: stesso impianto del pannello, con vinile da 24 px e testo d'esempio. */
    private fun vSpotify(now: Long) {
        for (y in 0 until 24) for (x in 0 until 24) {
            val dx = 2 * x - 23; val dy = 2 * y - 23; val d = dx * dx + dy * dy
            if (d > 529) continue
            cv.px(x, 4 + y, if (d <= 2) 0 else if (d < 81) rgb(24, 130, 70) else if (d in 145..195 || d in 290..360) rgb(74, 74, 92) else rgb(40, 40, 52))
        }
        val title = rgb(205, 205, 215)
        spLine(28, 62, 24, 4, "SPOTIFY", title, true, now)
        spLine(28, 62, 25, 14, "PREVIEW", dim(title, 166), false, now)
        cv.fillRect(28, 27, 26, 2, rgb(34, 34, 42))
        cv.fillRect(28, 27, ((now % 180000) * 26 / 180000).toInt(), 2, rgb(24, 170, 80))
        for (i in 0 until 3) {
            val h = 2 + ((sin((now % 10_000_000) / (170.0 + i * 45) + i * 2.1) * 0.5 + 0.5) * 4.99).toInt()
            cv.fillRect(56 + i * 3, 29 - h, 2, h, rgb(24, 170, 80))
        }
    }
    /**
     * Riga di Spotify, come spLine() nel firmware: ferma se entra, ferma e più stretta se esce di 4 px o meno
     * (o se basta accostare le lettere), altrimenti 2 s ferma, scorre a 16 px/s, 1,5 s in fondo, dissolvenza e da capo.
     */
    private fun spLine(x0: Int, x1: Int, xTight: Int, y: Int, s: String, c: Int, big: Boolean, t: Long) {
        val adv = if (big) 6 else 4
        fun put(x: Int, q: String, col: Int) = if (big) cv.txtB(x, y, q, col) else cv.txtS(x, y, q, col)
        val over = s.length * adv - 1 - (x1 - x0 + 1)
        if (over <= 0) { put(x0, s, c); return }
        tight(s, big, x1 - xTight + 1, over)?.let { xs -> for (i in s.indices) if (s[i] != ' ') put(xTight + xs[i], s[i].toString(), c); return }
        val hold = 2000; val end = 1500; val fade = 200; val speed = 16
        val dist = over + 2
        val travel = dist * 1000 / speed
        val p = (t % (hold + travel + end + fade)).toInt()
        val off = if (p < hold) 0 else if (p < hold + travel) (p - hold) * speed / 1000 else dist
        val lum = if (p >= hold + travel + end) 255 - (p - hold - travel - end) * 255 / fade else if (p < fade && t >= hold) p * 255 / fade else 255
        cv.clip(x0, 0, x1, MH - 1)
        if (lum > 0) put(x0 - off, s, dim(c, lum))
        cv.noClip()
    }
    /** Posizione di ogni lettera accostata alla vicina, o null se nemmeno così il testo entra in `room` pixel. */
    private fun tight(s: String, big: Boolean, room: Int, over: Int): IntArray? {
        val n = s.length
        if (n > 16) return null
        val gw = if (big) 5 else 3; val gh = if (big) 7 else 5
        val ink = s.map { ch ->
            val g = if (big) Fonts.big[ch] ?: Fonts.big[ch.uppercaseChar()] ?: Fonts.big['?']!! else Fonts.small[ch.uppercaseChar()] ?: Fonts.small['?']!!
            IntArray(gw) { x -> (0 until gh).fold(0) { m, r -> if (g[r * gw + x] == '#') m or (1 shl r) else m } }
        }
        val lead = IntArray(n) { i -> maxOf(0, ink[i].indexOfFirst { it != 0 }) }
        val w = IntArray(n) { i -> ink[i].indexOfLast { it != 0 }.let { if (it < 0) 0 else it - lead[i] + 1 } }
        val gap = IntArray(n) { if (w[it] > 0 && it < n - 1) 1 else 0 }
        var extra = (0 until n).sumOf { if (w[it] > 0) w[it] + gap[it] else 2 } - room
        if (extra > 0 && over > 4) return null
        while (extra > 0) {
            // si toglie lo spazio tra le due lettere che si toccano meno
            val best = (0 until n - 1).filter { gap[it] > 0 && w[it + 1] > 0 }.minByOrNull {
                val r = ink[it + 1][lead[it + 1]]
                Integer.bitCount(ink[it][lead[it] + w[it] - 1] and (r or (r shl 1) or (r shr 1)))
            } ?: return null
            gap[best] = 0; extra--
        }
        var x = 0
        return IntArray(n) { i -> (x - lead[i]).also { x += if (w[i] > 0) w[i] + gap[i] else 2 } }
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
                // convoglio rigido: aereo X..X+18, cavo X+19..X+21, striscione da X+22; beccheggio di 1 px
                val len = n * 6 - 1
                val total = 24 + len + 2
                val pass = (MW + total) * 1000L / 24
                val p = t % pass
                val x = MW - (p * 24 / 1000).toInt()
                val y = 10 + sin(p * 2 * PI / 2600).roundToInt()
                for (r in bannerPlane.indices) for (k in 0 until 20) {
                    val col = when (bannerPlane[r][k]) { 'W' -> rgb(208, 214, 224); 'C' -> rgb(38, 78, 140); 'B' -> 0x38BDF8; 'G' -> rgb(128, 142, 164); else -> -1 }
                    if (col >= 0) cv.px(x + k, y + r, col)
                }
                cv.hline(x + 19, y + 5, 3, rgb(150, 160, 176))
                if (x + 22 < MW) {
                    cv.clip(maxOf(0, x + 22), 0, MW - 1, MH - 1)
                    cv.fillRect(x + 22, y + 1, len + 4, 9, dim(c, 40))
                    cv.txtB(x + 24, y + 2, s, c)
                    cv.noClip()
                }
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
        if (k == "restart" || (over && (k == "a" || k == "up"))) { if (game.isNotBlank()) gameStart(game); return }
        if (game == "snake") when {
            k == "up" && sdy == 0 -> { ndx = 0; ndy = -1 }
            k == "down" && sdy == 0 -> { ndx = 0; ndy = 1 }
            k == "left" && sdx == 0 -> { ndx = -1; ndy = 0 }
            k == "right" && sdx == 0 -> { ndx = 1; ndy = 0 }
        } else if (game == "flappy" && (k == "a" || k == "up")) bvy = -26f
    }
    private fun gameRender(now: Long) {
        if (game.isBlank()) { lastInput = now; gameStart(view) }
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
        if (game == "flappy") cv.fillRect(MW - s.length * 6 - 1, 0, s.length * 6 + 1, 8, 0x0B0507)  // fondo scuro sopra i tubi
        cv.txtB(MW - s.length * 6, 0, s, Col.WHITE)
        if (over) {
            // riquadro su misura, opaco e per ultimo: 4 px tra le parole, 3 px puliti tra lettere e bordo (come il firmware)
            val word = 4 * 6 - 1; val textW = word + 4 + word; val boxW = textW + 8; val boxH = 7 + 6
            val bx = (MW - boxW) / 2; val top = (MH - boxH) / 2; val tx = bx + (boxW - textW) / 2
            cv.fillRect(bx + 1, top + 1, boxW - 2, boxH - 2, 0x0B0507); cv.drawRect(bx, top, boxW, boxH, 0xFF2828)
            cv.txtB(tx, top + 3, "GAME", 0xFFA818); cv.txtB(tx + word + 4, top + 3, "OVER", 0xFFA818)
        }
    }

    companion object {
        fun parseColor(s: String?, def: Int): Int = try {
            if (s.isNullOrBlank()) def else s.removePrefix("#").toLong(16).toInt() and 0xFFFFFF
        } catch (e: Exception) { def }
    }
}
