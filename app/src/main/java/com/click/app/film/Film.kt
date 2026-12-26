package com.click.app.film

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.hypot
import kotlin.random.Random

/** Uno stile "pellicola": colore (matrice), grana, vignettatura. */
class FilmPreset(
    val id: String,
    val name: String,
    val matrix: FloatArray,
    val grain: Float,
    val vignette: Float,
) {
    val isNone get() = id == "none"
}

/** Cornice attorno alla foto. */
enum class FrameStyle(val label: String) { NONE("Nessuna"), POLAROID("Polaroid"), WHITE("Bordo bianco"), FILM("Pellicola") }

/** Tutte le modifiche dell'editor. I valori a 0 lasciano la foto com'è. */
data class EditSpec(
    val preset: FilmPreset = Films.NONE,
    /** -1..1 */
    val brightness: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val warmth: Float = 0f,
    /** null = quelli del preset */
    val grain: Float? = null,
    val vignette: Float? = null,
    val date: Boolean = false,
    val frame: FrameStyle = FrameStyle.NONE,
) {
    val grainValue get() = grain ?: preset.grain
    val vignetteValue get() = vignette ?: preset.vignette
    val isIdentity get() = preset.isNone && brightness == 0f && contrast == 0f && saturation == 0f && warmth == 0f &&
        grainValue == 0f && vignetteValue == 0f && !date && frame == FrameStyle.NONE
}

object Films {
    private fun build(
        saturation: Float = 1f,
        contrast: Float = 1f,
        warmth: Float = 0f,
        tint: Float = 0f,
        lift: Float = 0f,
        brightness: Float = 0f,
    ): FloatArray {
        val m = ColorMatrix()
        m.setSaturation(saturation)
        // contrasto attorno al grigio medio
        val t = (1f - contrast) * 128f
        m.postConcat(ColorMatrix(floatArrayOf(
            contrast, 0f, 0f, 0f, t,
            0f, contrast, 0f, 0f, t,
            0f, 0f, contrast, 0f, t,
            0f, 0f, 0f, 1f, 0f,
        )))
        // caldo/freddo e verde/magenta
        m.postConcat(ColorMatrix(floatArrayOf(
            1f + warmth, 0f, 0f, 0f, 0f,
            0f, 1f + tint, 0f, 0f, 0f,
            0f, 0f, 1f - warmth, 0f, 0f,
            0f, 0f, 0f, 1f, 0f,
        )))
        // neri sollevati (effetto stampa sbiadita) e luminosità
        val k = 1f - lift / 255f
        m.postConcat(ColorMatrix(floatArrayOf(
            k, 0f, 0f, 0f, lift + brightness,
            0f, k, 0f, 0f, lift + brightness,
            0f, 0f, k, 0f, lift + brightness,
            0f, 0f, 0f, 1f, 0f,
        )))
        return m.array.copyOf()
    }

    val NONE = FilmPreset("none", "Nessuno", ColorMatrix().array.copyOf(), 0f, 0f)

    val all: List<FilmPreset> = listOf(
        NONE,
        FilmPreset("portra", "Portra", build(saturation = 0.88f, contrast = 0.92f, warmth = 0.06f, lift = 12f, brightness = 4f), 0.22f, 0.18f),
        FilmPreset("gold", "Gold", build(saturation = 1.15f, contrast = 1.05f, warmth = 0.12f, lift = 6f), 0.28f, 0.25f),
        FilmPreset("vivid", "Vivida", build(saturation = 1.35f, contrast = 1.12f, warmth = 0.02f), 0.12f, 0.15f),
        FilmPreset("cine", "Cinema", build(saturation = 1.05f, contrast = 1.10f, warmth = -0.05f, tint = 0.02f, lift = 8f), 0.18f, 0.30f),
        FilmPreset("fade", "Sbiadita", build(saturation = 0.78f, contrast = 0.84f, warmth = 0.03f, lift = 28f), 0.20f, 0.12f),
        FilmPreset("bw", "B&N", build(saturation = 0f, contrast = 1.22f), 0.42f, 0.30f),
    )

    fun byId(id: String?) = all.firstOrNull { it.id == id } ?: NONE

    /** Matrice colore finale: preset + regolazioni. */
    fun matrixFor(e: EditSpec): FloatArray {
        val m = ColorMatrix(e.preset.matrix)
        if (e.brightness != 0f || e.contrast != 0f || e.saturation != 0f || e.warmth != 0f) {
            m.postConcat(ColorMatrix(build(
                saturation = 1f + e.saturation,
                contrast = 1f + e.contrast * 0.5f,
                warmth = e.warmth * 0.15f,
                brightness = e.brightness * 50f,
            )))
        }
        return m.array.copyOf()
    }

    /** Foto finale con tutte le modifiche e la cornice. */
    fun render(src: Bitmap, e: EditSpec, date: Date = Date()): Bitmap {
        val look = FilmPreset("custom", "", matrixFor(e), e.grainValue, e.vignetteValue)
        val img = apply(src, look, e.date, date)
        return if (e.frame == FrameStyle.NONE) img else frame(img, e.frame).also { img.recycle() }
    }

    private fun frame(img: Bitmap, style: FrameStyle): Bitmap {
        val w = img.width
        val h = img.height
        val u = minOf(w, h)
        val (l, t, r, b) = when (style) {
            FrameStyle.POLAROID -> listOf(u * 0.06f, u * 0.06f, u * 0.06f, u * 0.22f)
            FrameStyle.WHITE -> listOf(u * 0.035f, u * 0.035f, u * 0.035f, u * 0.035f)
            FrameStyle.FILM -> listOf(u * 0.05f, u * 0.09f, u * 0.05f, u * 0.09f)
            FrameStyle.NONE -> listOf(0f, 0f, 0f, 0f)
        }
        val out = Bitmap.createBitmap((w + l + r).toInt(), (h + t + b).toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(if (style == FrameStyle.FILM) Color.rgb(16, 14, 12) else Color.rgb(250, 248, 243))
        c.drawBitmap(img, l, t, Paint(Paint.FILTER_BITMAP_FLAG))
        if (style == FrameStyle.FILM) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(224, 138, 60)
                typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                textSize = u * 0.032f
            }
            c.drawText("CLICK 400", l, t * 0.66f, p)
            c.drawText("▸ 24A", out.width - r - p.measureText("▸ 24A"), t * 0.66f, p)
            // perforazioni
            val hole = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(60, 54, 48) }
            val step = u * 0.06f
            var x = step / 2
            while (x < out.width) {
                c.drawRoundRect(x, t + h + b * 0.35f, x + step * 0.5f, t + h + b * 0.7f, u * 0.006f, u * 0.006f, hole)
                x += step
            }
        }
        return out
    }

    private val grainTile: Bitmap by lazy {
        val size = 256
        val rnd = Random(7)
        val px = IntArray(size * size) {
            val v = (128 + rnd.nextInt(-90, 91)).coerceIn(0, 255)
            Color.rgb(v, v, v)
        }
        Bitmap.createBitmap(px, size, size, Bitmap.Config.ARGB_8888)
    }

    /** Applica lo stile su una copia modificabile della foto (l'originale non si tocca). */
    fun apply(src: Bitmap, preset: FilmPreset, dateStamp: Boolean, date: Date = Date()): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true)
        val w = out.width.toFloat()
        val h = out.height.toFloat()
        val canvas = Canvas(out)
        if (!preset.isNone) {
            val p = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(preset.matrix) }
            canvas.drawBitmap(src, 0f, 0f, p)
            if (preset.vignette > 0f) {
                val r = hypot(w, h) / 2f
                val g = RadialGradient(
                    w / 2f, h / 2f, r,
                    intArrayOf(Color.TRANSPARENT, Color.TRANSPARENT, Color.argb((255 * preset.vignette).toInt(), 0, 0, 0)),
                    floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, Paint().apply { shader = g })
            }
            if (preset.grain > 0f) {
                val scale = (out.width / 1500f).coerceAtLeast(1f)
                val shader = BitmapShader(grainTile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
                shader.setLocalMatrix(android.graphics.Matrix().apply { setScale(scale, scale) })
                canvas.drawRect(0f, 0f, w, h, Paint().apply {
                    this.shader = shader
                    alpha = (preset.grain * 90).toInt()
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
                })
            }
        }
        if (dateStamp) drawDate(canvas, w, h, date)
        return out
    }

    /** Data arancione in basso a destra, come le vecchie compatte a pellicola. */
    private fun drawDate(canvas: Canvas, w: Float, h: Float, date: Date) {
        val text = SimpleDateFormat("dd MM ''yy", Locale.US).format(date)
        val size = minOf(w, h) * 0.045f
        val base = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            textSize = size
            textAlign = Paint.Align.RIGHT
            letterSpacing = 0.08f
        }
        val x = w - minOf(w, h) * 0.06f
        val y = h - minOf(w, h) * 0.06f
        val glow = Paint(base).apply {
            color = Color.argb(150, 255, 110, 20)
            maskFilter = BlurMaskFilter(size * 0.35f, BlurMaskFilter.Blur.NORMAL)
        }
        canvas.drawText(text, x, y, glow)
        canvas.drawText(text, x, y, Paint(base).apply { color = Color.rgb(255, 150, 60) })
    }
}
