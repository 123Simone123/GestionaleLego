package com.click.app.camera

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import com.click.app.engine.Box
import com.click.app.engine.Composer
import com.click.app.engine.Exposure
import com.click.app.engine.Guidance
import com.click.app.engine.Saliency
import com.click.app.engine.Subject
import com.click.app.engine.SuggestionTracker
import com.click.app.engine.displayScore
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.objects.ObjectDetection
import com.google.mlkit.vision.objects.defaults.ObjectDetectorOptions
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** Quello che l'overlay deve mostrare per l'ultimo fotogramma analizzato. */
data class FrameResult(
    val guidance: Guidance?,
    /** Voto 1..10 dell'inquadratura attuale. */
    val score: Float?,
    val tooDark: Boolean,
    val tooBright: Boolean,
    /** Scena piatta: niente da suggerire. */
    val flat: Boolean = false,
    /** Risposta a una ricerca ✦: il dettaglio da fotografare (null = niente di interessante). */
    val scan: Box? = null,
    val scanDone: Boolean = false,
)

/** Luminosità a bassa risoluzione, già raddrizzata, più le statistiche di esposizione. */
class LumaGrid(val w: Int, val h: Int, val v: FloatArray, val exposure: Exposure) {
    fun flipped() = LumaGrid(w, h, FloatArray(w * h) { i -> v[(i / w) * w + (w - 1 - i % w)] }, exposure)

    /** Solo la zona [r] (il formato scelto), come nuova griglia. */
    fun crop(r: Box): LumaGrid {
        if (r == Box.FULL) return this
        val x0 = (r.l * w).roundToInt().coerceIn(0, w - 1)
        val y0 = (r.t * h).roundToInt().coerceIn(0, h - 1)
        val nw = (r.w * w).roundToInt().coerceIn(4, w - x0)
        val nh = (r.h * h).roundToInt().coerceIn(4, h - y0)
        return LumaGrid(nw, nh, FloatArray(nw * nh) { i -> v[(y0 + i / nw) * w + x0 + i % nw] }, exposure)
    }
}

/** Porta un riquadro dalle coordinate dell'inquadratura intera a quelle della zona [r]. */
fun Box.into(r: Box): Box? {
    val b = Box(
        ((l - r.l) / r.w).coerceIn(0f, 1f), ((t - r.t) / r.h).coerceIn(0f, 1f),
        ((this.r - r.l) / r.w).coerceIn(0f, 1f), ((this.b - r.t) / r.h).coerceIn(0f, 1f),
    )
    return if (b.area > 0f) b else null
}

class FrameAnalyzer(private val onResult: (FrameResult) -> Unit) : ImageAnalysis.Analyzer {

    private val objects = ObjectDetection.getClient(
        ObjectDetectorOptions.Builder()
            .setDetectorMode(ObjectDetectorOptions.STREAM_MODE)
            .enableMultipleObjects()
            .build()
    )
    private val faces = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.08f)
            .build()
    )
    private val composer = Composer()
    private val tracker = SuggestionTracker()
    private val worker = Executors.newSingleThreadExecutor()
    private var lastRun = 0L
    @Volatile private var closed = false

    /** Zona del formato scelto (3:4, 1:1, 9:16) dentro l'inquadratura. I risultati sono relativi a questa zona. */
    @Volatile var region: Box = Box.FULL
    /** Fotocamera frontale: l'anteprima è a specchio, quindi anche i risultati. */
    @Volatile var mirror: Boolean = false
    @Volatile private var resetRequested = false

    @Volatile private var scanRequested = false

    /** Dimentica il rettangolo attuale e ne cerca uno nuovo da zero. */
    fun resetTarget() { resetRequested = true }

    /** Pulsante ✦: al prossimo fotogramma cerca un dettaglio da fotografare. */
    fun requestScan() { scanRequested = true }

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(proxy: ImageProxy) {
        val now = SystemClock.elapsedRealtime()
        val media = proxy.image
        // ~8 analisi al secondo bastano e risparmiano batteria
        if (closed || media == null || now - lastRun < 120) { proxy.close(); return }
        lastRun = now

        val rot = proxy.imageInfo.rotationDegrees
        val grid = try { lumaGrid(proxy, rot) } catch (e: Exception) { proxy.close(); return }
        val uw = (if (rot % 180 == 0) proxy.width else proxy.height).toFloat()
        val uh = (if (rot % 180 == 0) proxy.height else proxy.width).toFloat()

        val input = InputImage.fromMediaImage(media, rot)
        val tObj = objects.process(input)
        val tFace = faces.process(input)
        Tasks.whenAllComplete(tObj, tFace).addOnCompleteListener(worker) {
            val subjects = ArrayList<Subject>()
            if (tFace.isSuccessful) for (f in tFace.result) {
                val r = f.boundingBox
                subjects += Subject(Box(r.left / uw, r.top / uh, r.right / uw, r.bottom / uh).clamp(), 1.3f, true)
            }
            if (tObj.isSuccessful) for (o in tObj.result) {
                val r = o.boundingBox
                val b = Box(r.left / uw, r.top / uh, r.right / uw, r.bottom / uh).clamp()
                // un "oggetto" grande come mezzo quadro di solito è lo sfondo
                if (b.area in 0.004f..0.5f) subjects += Subject(b, 0.7f, false)
            }
            proxy.close()
            if (closed) return@addOnCompleteListener
            val reg = region
            val flip = mirror
            val g = (if (flip) grid.flipped() else grid).crop(reg)
            val subs = subjects.mapNotNull { s ->
                val b = if (flip) Box(1f - s.box.r, s.box.t, 1f - s.box.l, s.box.b) else s.box
                b.into(reg)?.let { s.copy(box = it) }
            }
            onResult(compose(g, subs))
        }
    }

    private fun compose(grid: LumaGrid, subjects: List<Subject>): FrameResult {
        if (resetRequested) { tracker.reset(); resetRequested = false }
        val map = Saliency.compute(grid.v, grid.w, grid.h, subjects)
        val s = composer.best(map, subjects)
        val box = tracker.update(s) { composer.scoreOf(map, subjects, it) }
        val e = grid.exposure
        val scanning = scanRequested
        if (scanning) scanRequested = false
        return FrameResult(
            guidance = box?.let { Guidance.of(it) },
            score = s?.let { displayScore(it.frameScore, e) },
            tooDark = e.mean < 45f || e.clippedLow > 0.35f,
            tooBright = e.clippedHigh > 0.12f,
            flat = s == null,
            scan = if (scanning) composer.detail(map, subjects) else null,
            scanDone = scanning,
        )
    }

    fun close() {
        closed = true
        objects.close()
        faces.close()
        worker.shutdown()
    }

    private fun Box.clamp() = Box(l.coerceIn(0f, 1f), t.coerceIn(0f, 1f), r.coerceIn(0f, 1f), b.coerceIn(0f, 1f))

    companion object {
        /** Riduce il piano Y a una griglia piccola (36x48 in verticale) e la raddrizza. */
        fun lumaGrid(proxy: ImageProxy, rot: Int): LumaGrid {
            val plane = proxy.planes[0]
            val buf = plane.buffer
            val rs = plane.rowStride
            val ps = plane.pixelStride
            val iw = proxy.width
            val ih = proxy.height
            val upright = rot % 180 != 0
            val uprightPortrait = if (upright) ih <= iw else iw <= ih
            val gw = if (uprightPortrait) 36 else 48
            val gh = if (uprightPortrait) 48 else 36
            // dimensioni della griglia nell'orientamento del sensore
            val sw = if (upright) gh else gw
            val sh = if (upright) gw else gh
            val sensor = FloatArray(sw * sh)
            var hi = 0; var lo = 0; var sum = 0f; var count = 0
            for (cy in 0 until sh) for (cx in 0 until sw) {
                val x0 = cx * iw / sw; val x1 = (cx + 1) * iw / sw
                val y0 = cy * ih / sh; val y1 = (cy + 1) * ih / sh
                var acc = 0f
                for (j in 0 until 3) for (i in 0 until 3) {
                    val x = x0 + (x1 - x0) * (2 * i + 1) / 6
                    val y = y0 + (y1 - y0) * (2 * j + 1) / 6
                    val p = buf.get(y * rs + x * ps).toInt() and 0xFF
                    acc += p
                    if (p > 245) hi++
                    if (p < 10) lo++
                }
                val m = acc / 9f
                sensor[cy * sw + cx] = m
                sum += m; count++
            }
            val out = FloatArray(gw * gh)
            for (y in 0 until gh) for (x in 0 until gw) {
                out[y * gw + x] = when (rot) {
                    90 -> sensor[(sh - 1 - x) * sw + y]
                    180 -> sensor[(sh - 1 - y) * sw + (sw - 1 - x)]
                    270 -> sensor[x * sw + (sw - 1 - y)]
                    else -> sensor[y * sw + x]
                }
            }
            val n = count * 9f
            return LumaGrid(gw, gh, out, Exposure(sum / count, hi / n, lo / n))
        }
    }
}
