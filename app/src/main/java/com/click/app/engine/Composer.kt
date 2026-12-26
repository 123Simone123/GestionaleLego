package com.click.app.engine

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Il rettangolo consigliato e i punteggi (grezzi) del ritaglio e dell'inquadratura attuale. */
data class Suggestion(val crop: Box, val score: Float, val frameScore: Float)

/**
 * Sceglie il ritaglio con la composizione migliore.
 * Tutti i ritagli hanno le stesse proporzioni dell'inquadratura, così si possono
 * "raggiungere" spostando il telefono e zoomando.
 */
class Composer(
    private val scales: FloatArray = floatArrayOf(1f, 0.88f, 0.76f, 0.64f),
    private val step: Float = 0.04f,
) {
    /** Sotto questa energia la scena è piatta (muro, cielo): nessun consiglio. */
    var minEnergy = 0.022f

    fun best(map: SaliencyMap, subjects: List<Subject>): Suggestion? {
        if (map.energy < minEnergy && subjects.isEmpty()) return null
        val ctx = Ctx(map, subjects)
        if (ctx.total < 1e-3f) return null
        var bestBox = Box.FULL
        var bestScore = ctx.score(Box.FULL)
        val frameScore = bestScore
        for (s in scales) {
            if (s >= 1f) continue
            val n = ((1f - s) / step).roundToInt()
            for (iy in 0..n) for (ix in 0..n) {
                val l = (1f - s) * ix / n
                val t = (1f - s) * iy / n
                val b = Box(l, t, l + s, t + s)
                val sc = ctx.score(b)
                if (sc > bestScore) { bestScore = sc; bestBox = b }
            }
        }
        return Suggestion(bestBox, bestScore, frameScore)
    }

    /**
     * Modalità ✦: cerca un dettaglio da fotografare (ritaglio stretto, dal 50% al 20% del quadro),
     * da raggiungere poi zoomando.
     */
    fun detail(map: SaliencyMap, subjects: List<Subject>): Box? {
        if (map.energy < minEnergy && subjects.isEmpty()) return null
        val ctx = Ctx(map, subjects)
        if (ctx.total < 1e-3f) return null
        var best: Box? = null
        var bestScore = -Float.MAX_VALUE
        for (s in floatArrayOf(0.5f, 0.42f, 0.35f, 0.29f, 0.24f, 0.2f)) {
            val n = maxOf(1, ((1f - s) / 0.03f).roundToInt())
            for (iy in 0..n) for (ix in 0..n) {
                val l = (1f - s) * ix / n
                val t = (1f - s) * iy / n
                val b = Box(l, t, l + s, t + s)
                val sc = ctx.detailScore(b)
                if (sc > bestScore) { bestScore = sc; best = b }
            }
        }
        return best
    }

    /** Punteggio di un ritaglio qualsiasi sulla scena attuale (serve per la stabilità). */
    fun scoreOf(map: SaliencyMap, subjects: List<Subject>, box: Box): Float = Ctx(map, subjects).score(box)

    private class Ctx(val map: SaliencyMap, val subjects: List<Subject>) {
        val w = map.w
        val h = map.h
        val stride = w + 1
        val ii = FloatArray(stride * (h + 1))
        val ix = FloatArray(stride * (h + 1))
        val iy = FloatArray(stride * (h + 1))
        val total: Float
        /** Il punto che deve cadere su un punto forte (occhi, centro del soggetto), se c'è. */
        val anchor: Pair<Float, Float>?
        val anchorIsFace: Boolean

        init {
            for (y in 0 until h) {
                var row = 0f; var rowX = 0f; var rowY = 0f
                for (x in 0 until w) {
                    val v = map[x, y]
                    row += v; rowX += v * x; rowY += v * y
                    val i = (y + 1) * stride + (x + 1)
                    ii[i] = ii[i - stride] + row
                    ix[i] = ix[i - stride] + rowX
                    iy[i] = iy[i - stride] + rowY
                }
            }
            total = ii[h * stride + w]

            val faces = subjects.filter { it.isFace }
            if (faces.isNotEmpty()) {
                val u = Box(faces.minOf { it.box.l }, faces.minOf { it.box.t }, faces.maxOf { it.box.r }, faces.maxOf { it.box.b })
                val avgH = faces.map { it.box.h }.average().toFloat()
                anchor = u.cx to (u.t + 0.4f * avgH)
                anchorIsFace = true
            } else {
                val obj = subjects.maxByOrNull { it.weight * kotlin.math.sqrt(it.box.area) }
                anchor = obj?.let { it.box.cx to it.box.cy }
                anchorIsFace = false
            }
        }

        fun sum(a: FloatArray, x0: Int, y0: Int, x1: Int, y1: Int): Float =
            a[y1 * stride + x1] - a[y0 * stride + x1] - a[y1 * stride + x0] + a[y0 * stride + x0]

        fun at(u: Float, v: Float): Float {
            val x = (u * w).toInt().coerceIn(0, w - 1)
            val y = (v * h).toInt().coerceIn(0, h - 1)
            return map[x, y]
        }

        fun score(c: Box): Float {
            val x0 = (c.l * w).roundToInt().coerceIn(0, w - 1)
            val y0 = (c.t * h).roundToInt().coerceIn(0, h - 1)
            val x1 = (c.r * w).roundToInt().coerceIn(x0 + 1, w)
            val y1 = (c.b * h).roundToInt().coerceIn(y0 + 1, h)
            val cells = ((x1 - x0) * (y1 - y0)).toFloat()
            val inside = sum(ii, x0, y0, x1, y1)
            if (inside < 1e-4f) return -1f

            val content = inside / total
            val conc = ((inside / c.area) / total / 2.5f).coerceIn(0f, 1f)

            // dove cade il soggetto dentro il ritaglio
            val (px, py) = anchor?.takeIf { (ax, ay) -> ax in c.l..c.r && ay in c.t..c.b } ?: run {
                val sx = sum(ix, x0, y0, x1, y1) / inside
                val sy = sum(iy, x0, y0, x1, y1) / inside
                ((sx + 0.5f) / w) to ((sy + 0.5f) / h)
            }
            val u = (px - c.l) / c.w
            val v = (py - c.t) / c.h
            val placement = placement(c, u, v)

            // roba importante tagliata sui bordi
            val bw = max(1, ((x1 - x0) * 0.07f).roundToInt())
            val bh = max(1, ((y1 - y0) * 0.07f).roundToInt())
            var borderPen = 0f
            if (x1 - x0 > 2 * bw && y1 - y0 > 2 * bh) {
                val inner = sum(ii, x0 + bw, y0 + bh, x1 - bw, y1 - bh)
                val innerCells = ((x1 - x0 - 2 * bw) * (y1 - y0 - 2 * bh)).toFloat()
                val borderDensity = (inside - inner) / (cells - innerCells)
                val density = inside / cells
                borderPen = (borderDensity / (density + 1e-5f) - 0.7f).coerceIn(0f, 1f)
            }

            // soggetti tagliati a metà, teste attaccate al bordo
            var cut = 0f
            for (s in subjects) {
                val a = s.box.area
                if (a <= 0f) continue
                val ov = c.intersectArea(s.box) / a
                if (ov > 0.03f && ov < 0.97f) cut += s.weight * 0.6f * min(ov, 1f - ov) * 2f
                if (s.isFace && ov >= 0.97f && (s.box.t - c.t) / c.h < 0.04f) cut += 0.15f
            }

            val zoomPen = 0.35f * (1f - c.w)
            return 0.40f * placement + 0.25f * content + 0.15f * conc - 0.15f * borderPen - cut - zoomPen
        }

        private fun g(d: Float, sigma: Float) = exp(-(d * d) / (2f * sigma * sigma))

        fun detailScore(c: Box): Float {
            val x0 = (c.l * w).roundToInt().coerceIn(0, w - 1)
            val y0 = (c.t * h).roundToInt().coerceIn(0, h - 1)
            val x1 = (c.r * w).roundToInt().coerceIn(x0 + 1, w)
            val y1 = (c.b * h).roundToInt().coerceIn(y0 + 1, h)
            val inside = sum(ii, x0, y0, x1, y1)
            if (inside < 1e-4f) return -1f
            val conc = (((inside / c.area) / total) / 5f).coerceAtMost(1f)
            val (px, py) = anchor?.takeIf { (ax, ay) -> ax in c.l..c.r && ay in c.t..c.b } ?: run {
                ((sum(ix, x0, y0, x1, y1) / inside + 0.5f) / w) to ((sum(iy, x0, y0, x1, y1) / inside + 0.5f) / h)
            }
            val u = (px - c.l) / c.w
            val v = (py - c.t) / c.h
            val third = 1f / 3f
            val thirds = max(g(u - third, 0.08f), g(u - 2 * third, 0.08f)) * max(g(v - third, 0.08f), g(v - 2 * third, 0.08f))
            val pl = max(thirds, 0.9f * g(hypot(u - 0.5f, v - 0.5f), 0.08f))
            val bw = max(1, ((x1 - x0) * 0.1f).roundToInt())
            val bh = max(1, ((y1 - y0) * 0.1f).roundToInt())
            val cells = ((x1 - x0) * (y1 - y0)).toFloat()
            var bp = 0f
            if (x1 - x0 > 2 * bw && y1 - y0 > 2 * bh) {
                val inner = sum(ii, x0 + bw, y0 + bh, x1 - bw, y1 - bh)
                val ic = ((x1 - x0 - 2 * bw) * (y1 - y0 - 2 * bh)).toFloat()
                bp = (((inside - inner) / (cells - ic)) / (inside / cells + 1e-5f) - 0.8f).coerceIn(0f, 1f)
            }
            var cut = 0f
            for (s in subjects) {
                if (s.box.area <= 0f) continue
                val ov = c.intersectArea(s.box) / s.box.area
                // un volto va tenuto intero; un oggetto grande può essere un dettaglio
                if (s.isFace && ov > 0.03f && ov < 0.97f) cut += 0.4f * min(ov, 1f - ov) * 2f
            }
            return 0.45f * conc + 0.35f * pl - 0.25f * bp + 0.05f * c.w - cut
        }

        private fun placement(c: Box, u: Float, v: Float): Float {
            val third = 1f / 3f
            val hThirds = max(g(u - third, 0.07f), g(u - 2 * third, 0.07f))
            if (anchorIsFace) {
                // occhi sulla linea del terzo superiore, volto al centro o su un terzo
                return g(v - third, 0.07f) * max(hThirds, g(u - 0.5f, 0.08f))
            }
            val vThirds = max(g(v - third, 0.07f), g(v - 2 * third, 0.07f))
            val thirds = hThirds * vThirds
            val center = g(hypot(u - 0.5f, v - 0.5f), 0.06f) * symmetry(c)
            var p = max(thirds, 0.9f * center)
            val hz = map.horizon
            if (hz != null && hz > c.t && hz < c.b) {
                // orizzonte su una delle due linee orizzontali dei terzi
                val hv = (hz - c.t) / c.h
                p = max(p, max(g(hv - third, 0.06f), g(hv - 2 * third, 0.06f)))
            }
            return p
        }

        /** 1 = destra e sinistra si specchiano (simmetria), 0 = per niente. */
        private fun symmetry(c: Box): Float {
            var diff = 0f; var tot = 0f
            for (gy in 0 until 10) for (gx in 0 until 5) {
                val v = c.t + c.h * (gy + 0.5f) / 10f
                val a = at(c.l + c.w * (gx + 0.5f) / 10f, v)
                val b = at(c.r - c.w * (gx + 0.5f) / 10f, v)
                diff += abs(a - b); tot += a + b
            }
            return if (tot < 1e-4f) 0f else 1f - diff / tot
        }
    }
}

/** Indicazioni per l'utente, ricavate dal rettangolo consigliato. */
data class Guidance(
    val target: Box,
    /** Spostamento del centro del rettangolo rispetto al centro dell'inquadratura. */
    val dx: Float,
    val dy: Float,
    val wantsMove: Boolean,
    val wantsZoom: Boolean,
    val aligned: Boolean,
) {
    companion object {
        fun of(b: Box): Guidance {
            val dx = b.cx - 0.5f
            val dy = b.cy - 0.5f
            val d = hypot(dx, dy)
            val move = d > 0.05f
            val zoom = d < 0.08f && b.w < 0.86f
            return Guidance(b, dx, dy, move, zoom, !move && !zoom)
        }
    }
}

/** Tiene fermo il rettangolo: cambia solo se il nuovo è chiaramente migliore, e scorre morbido. */
class SuggestionTracker(private val smoothing: Float = 0.35f, private val margin: Float = 0.03f) {
    var current: Box? = null
        private set
    private var misses = 0

    fun update(s: Suggestion?, rescore: (Box) -> Float): Box? {
        if (s == null) {
            if (++misses > 3) current = null
            return current
        }
        misses = 0
        val cur = current
        current = if (cur == null) s.crop else {
            val target = if (s.score > rescore(cur) + margin) s.crop else cur
            cur.lerp(target, smoothing)
        }
        return current
    }

    fun reset() { current = null; misses = 0 }
}

/** Esposizione della scena (frazioni di celle bruciate / chiuse e luminosità media). */
data class Exposure(val mean: Float, val clippedHigh: Float, val clippedLow: Float)

/** Voto da 1 a 10 dell'inquadratura attuale. */
fun displayScore(frameScore: Float, exposure: Exposure?): Float {
    var s = 1f + 9f * ((frameScore + 0.05f) / 0.75f).coerceIn(0f, 1f)
    if (exposure != null) {
        if (exposure.clippedHigh > 0.12f) s -= 1.5f
        if (exposure.clippedLow > 0.25f) s -= 1f
        if (exposure.mean < 45f) s -= 1f
    }
    return s.coerceIn(1f, 10f)
}
