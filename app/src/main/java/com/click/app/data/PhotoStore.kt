package com.click.app.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.click.app.engine.Box
import com.click.app.film.EditSpec
import com.click.app.film.Films
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.roundToInt

/** Come salvare lo scatto. */
data class ShotOptions(
    /** Zona da tenere (formato), in coordinate dell'anteprima verticale. */
    val region: Box,
    /** Riquadro ✦ bloccato, dentro il formato: se c'è, la foto viene ritagliata lì. */
    val frame: Box?,
    /** Quarti di giro del telefono al momento dello scatto (1 = girato in senso orario). */
    val quarterTurns: Int,
    val spec: EditSpec,
)

/** [negative] è la foto senza pellicola, tenuta per l'editor. */
data class SavedPhoto(val uri: Uri, val thumb: Bitmap, val negative: Bitmap)

object PhotoStore {
    private const val FOLDER = "Pictures/Click"

    /** Scatta in memoria, raddrizza, ritaglia sul formato, applica la pellicola e salva in Immagini/Click. */
    suspend fun shoot(context: Context, capture: ImageCapture, opts: ShotOptions): SavedPhoto {
        val (raw, rotation) = takeBitmap(context, capture)
        return withContext(Dispatchers.Default) {
            // 1) orientamento dell'anteprima verticale
            var bmp = rotate(raw, rotation)
            // 2) formato
            bmp = crop(bmp, opts.region)
            // se il riquadro è ancora più piccolo del quadro (zoom al massimo), si tiene solo lui
            opts.frame?.takeIf { it.w < 0.97f || it.h < 0.97f }?.let { bmp = crop(bmp, it) }
            // 3) telefono tenuto in orizzontale: foto dritta
            bmp = rotate(bmp, ((opts.quarterTurns % 4) + 4) % 4 * 90)
            // 4) pellicola, regolazioni, data, cornice
            val done = if (opts.spec.isIdentity) bmp else Films.render(bmp, opts.spec)
            val uri = save(context, done)
            val thumb = thumbnail(done, 320)
            if (done !== bmp && thumb !== done) done.recycle()
            SavedPhoto(uri, thumb, bmp)
        }
    }

    private suspend fun takeBitmap(context: Context, capture: ImageCapture): Pair<Bitmap, Int> =
        suspendCancellableCoroutine { cont ->
            capture.takePicture(ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val b = image.toBitmap()
                        val r = image.imageInfo.rotationDegrees
                        image.close()
                        cont.resume(b to r)
                    } catch (e: Throwable) {
                        image.close()
                        cont.resumeWithException(e)
                    }
                }

                override fun onError(exception: ImageCaptureException) = cont.resumeWithException(exception)
            })
        }

    fun rotate(b: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return b
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        val r = Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        if (r !== b) b.recycle()
        return r
    }

    private fun crop(b: Bitmap, region: Box): Bitmap {
        val region = Box(region.l.coerceIn(0f, 1f), region.t.coerceIn(0f, 1f), region.r.coerceIn(0f, 1f), region.b.coerceIn(0f, 1f))
        if (region == Box.FULL) return b
        val x = (region.l * b.width).roundToInt().coerceIn(0, b.width - 1)
        val y = (region.t * b.height).roundToInt().coerceIn(0, b.height - 1)
        val w = (region.w * b.width).roundToInt().coerceIn(1, b.width - x)
        val h = (region.h * b.height).roundToInt().coerceIn(1, b.height - y)
        val r = Bitmap.createBitmap(b, x, y, w, h)
        if (r !== b) b.recycle()
        return r
    }

    fun thumbnail(b: Bitmap, max: Int): Bitmap {
        val s = max.toFloat() / maxOf(b.width, b.height)
        if (s >= 1f) return b
        return Bitmap.createScaledBitmap(b, (b.width * s).roundToInt().coerceAtLeast(1), (b.height * s).roundToInt().coerceAtLeast(1), true)
    }

    /** Salva un JPEG nuovo nella cartella di Click. */
    fun save(context: Context, bmp: Bitmap, prefix: String = "Click"): Uri {
        val name = prefix + "_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            put(MediaStore.Images.Media.DATE_TAKEN, System.currentTimeMillis())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, FOLDER)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            } else {
                val dir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES)
                val folder = java.io.File(dir, "Click").apply { mkdirs() }
                @Suppress("DEPRECATION")
                put(MediaStore.Images.Media.DATA, java.io.File(folder, name).absolutePath)
            }
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("impossibile creare il file")
        resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            ?: error("impossibile scrivere il file")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
        }
        return uri
    }

    /** Le foto della cartella Click, dalla più recente. */
    suspend fun list(context: Context): List<Uri> = withContext(Dispatchers.IO) {
        val out = ArrayList<Uri>()
        val (sel, args) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            "${MediaStore.Images.Media.RELATIVE_PATH} LIKE ?" to arrayOf("$FOLDER%")
        } else {
            @Suppress("DEPRECATION")
            "${MediaStore.Images.Media.DATA} LIKE ?" to arrayOf("%/Pictures/Click/%")
        }
        runCatching {
            context.contentResolver.query(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                arrayOf(MediaStore.Images.Media._ID), sel, args,
                "${MediaStore.Images.Media.DATE_ADDED} DESC"
            )?.use { c ->
                val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                while (c.moveToNext()) out += ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, c.getLong(idCol))
            }
        }
        out
    }

    suspend fun loadThumb(context: Context, uri: Uri, px: Int = 360): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) context.contentResolver.loadThumbnail(uri, Size(px, px), null)
            else load(context, uri, px)
        }.getOrNull()
    }

    /** Legge la foto ridotta a circa [maxPx] di lato, già dritta. */
    fun load(context: Context, uri: Uri, maxPx: Int): Bitmap? {
        val r = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        r.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxPx) sample *= 2
        val bmp = r.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val deg = runCatching {
            r.openInputStream(uri)?.use { ExifInterface(it).rotationDegrees } ?: 0
        }.getOrDefault(0)
        return rotate(bmp, deg)
    }
}
