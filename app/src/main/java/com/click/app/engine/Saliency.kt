package com.click.app.engine

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Mappa di "interesse" a bassa risoluzione: quanto ogni zona dell'immagine attira l'occhio.
 * [energy] dice quanto la scena è ricca di dettagli (vicino a 0 = muro bianco, cielo uniforme).
 */
class SaliencyMap(
    val w: Int,
    val h: Int,
    val v: FloatArray,
    val energy: Float,
    /** Altezza (0..1) di un orizzonte netto che attraversa tutta la scena, se c'è. */
    val horizon: Float? = null,
) {
    operator fun get(x: Int, y: Int) = v[y * w + x]
}

object Saliency {

    /**
     * @param luma luminosità 0..255, w*h celle, già raddrizzata.
     * @param subjects volti e oggetti riconosciuti, che vengono "accesi" nella mappa.
     */
    fun compute(luma: FloatArray, w: Int, h: Int, subjects: List<Subject>): SaliencyMap {
        val n = w * h
        // 1) contorni: differenza con le celle vicine
        val grad = FloatArray(n)
        for (y in 0 until h) for (x in 0 until w) {
            val xl = max(0, x - 1); val xr = min(w - 1, x + 1)
            val yt = max(0, y - 1); val yb = min(h - 1, y + 1)
            val gx = luma[y * w + xr] - luma[y * w + xl]
            val gy = luma[yb * w + x] - luma[yt * w + x]
            grad[y * w + x] = (abs(gx) + abs(gy)) / 255f
        }
        // 2) contrasto centro-dintorni: quanto una zona si stacca da ciò che la circonda
        val surround = boxBlur(luma, w, h, max(2, w / 8))
        val raw = FloatArray(n)
        var sum = 0f
        for (i in 0 until n) {
            val cs = abs(luma[i] - surround[i]) / 128f
            raw[i] = 0.55f * grad[i] + 0.45f * cs
            sum += raw[i]
        }
        val energy = sum / n
        val s = boxBlur(raw, w, h, 1)

        // 3) normalizza al 97° percentile e toglie il rumore di fondo
        val sorted = s.copyOf().also { it.sort() }
        val ref = max(sorted[(n * 0.97f).toInt().coerceAtMost(n - 1)], 1e-4f)
        for (i in 0 until n) {
            val x = min(1f, s[i] / ref)
            s[i] = max(0f, x - 0.15f) / 0.85f
        }

        // 4) accende i soggetti riconosciuti
        for (sub in subjects) {
            val x0 = (sub.box.l * w).toInt().coerceIn(0, w - 1)
            val x1 = (sub.box.r * w).toInt().coerceIn(0, w - 1)
            val y0 = (sub.box.t * h).toInt().coerceIn(0, h - 1)
            val y1 = (sub.box.b * h).toInt().coerceIn(0, h - 1)
            for (y in y0..y1) for (x in x0..x1) s[y * w + x] += sub.weight
        }
        return SaliencyMap(w, h, s, energy, findHorizon(luma, w, h))
    }

    /** Cerca un salto di luminosità orizzontale che attraversa quasi tutta la larghezza (cielo/terra, mare). */
    fun findHorizon(luma: FloatArray, w: Int, h: Int): Float? {
        val rows = FloatArray(h) { y -> var a = 0f; for (x in 0 until w) a += luma[y * w + x]; a / w }
        var best = 0f
        var found: Float? = null
        for (y in 1 until h - 1) {
            val step = rows[y + 1] - rows[y - 1]
            if (abs(step) <= 18f) continue
            var ok = 0
            for (x in 0 until w) {
                val d = luma[(y + 1) * w + x] - luma[(y - 1) * w + x]
                if (abs(d) > 6f && (d > 0) == (step > 0)) ok++
            }
            if (ok > 0.7f * w && abs(step) > best) { best = abs(step); found = (y + 0.5f) / h }
        }
        return found
    }

    fun boxBlur(src: FloatArray, w: Int, h: Int, r: Int): FloatArray {
        val tmp = FloatArray(w * h)
        val out = FloatArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            var acc = 0f; var c = 0
            for (k in -r..r) { val xx = x + k; if (xx in 0 until w) { acc += src[y * w + xx]; c++ } }
            tmp[y * w + x] = acc / c
        }
        for (y in 0 until h) for (x in 0 until w) {
            var acc = 0f; var c = 0
            for (k in -r..r) { val yy = y + k; if (yy in 0 until h) { acc += tmp[yy * w + x]; c++ } }
            out[y * w + x] = acc / c
        }
        return out
    }
}
