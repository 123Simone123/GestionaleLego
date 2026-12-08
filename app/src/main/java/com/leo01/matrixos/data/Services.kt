package com.leo01.matrixos.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Location
import android.location.LocationManager
import android.net.Uri
import android.os.Build
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

private val client = OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()

/** Fermate SL (API Transport, gratuita e senza chiave). */
object SlSites {
    data class Site(val id: String, val name: String)
    private var cache: List<Site>? = null

    suspend fun search(q: String): List<Site> = withContext(Dispatchers.IO) {
        val all = cache ?: run {
            val body = client.newCall(Request.Builder().url("https://transport.integration.sl.se/v1/sites?expand=false").build())
                .execute().use { it.body?.string() ?: "[]" }
            val a = JSONArray(body)
            (0 until a.length()).map { a.getJSONObject(it) }
                .map { Site(it.optLong("id").toString(), it.optString("name")) }
                .also { cache = it }
        }
        val qq = q.trim().lowercase()
        if (qq.length < 2) emptyList()
        else all.filter { it.name.lowercase().contains(qq) }
            .sortedBy { if (it.name.lowercase().startsWith(qq)) 0 else 1 }
            .take(25)
    }
}

/** Login Spotify con PKCE: il browser torna su http://127.0.0.1:8765/callback, dove l'app ascolta. */
object SpotifyAuth {
    const val REDIRECT = "http://127.0.0.1:8765/callback"
    private const val SCOPES = "user-read-currently-playing user-read-playback-state user-modify-playback-state"

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)

    /** Restituisce il refresh token oppure lancia un'eccezione con il motivo. */
    suspend fun login(ctx: Context, clientId: String): String {
        val verifierBytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = b64(verifierBytes)
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val url = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("redirect_uri", REDIRECT)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()
        val server = withContext(Dispatchers.IO) { ServerSocket(8765, 1, InetAddress.getByName("127.0.0.1")).apply { soTimeout = 180_000 } }
        try {
            ctx.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val code = run {
                withContext(Dispatchers.IO) {
                    server.accept().use { s ->
                        val line = s.getInputStream().bufferedReader().readLine() ?: ""
                        val path = line.split(" ").getOrNull(1) ?: ""
                        val q = Uri.parse("http://x$path")
                        val ok = q.getQueryParameter("code") != null
                        val html = "<html><body style='background:#0b0f17;color:#5ac8fa;font-family:monospace;padding:30px'>" +
                            (if (ok) "<h2>Spotify collegato ✓</h2><p>Torna nell'app Matrix OS.</p>" else "<h2>Accesso annullato</h2>") +
                            "</body></html>"
                        val bytes = html.toByteArray()
                        s.getOutputStream().write(
                            ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n").toByteArray() + bytes
                        )
                        q.getQueryParameter("code") ?: throw IllegalStateException(q.getQueryParameter("error") ?: "accesso negato")
                    }
                }
            }
            return withContext(Dispatchers.IO) {
                val form = FormBody.Builder()
                    .add("grant_type", "authorization_code").add("code", code).add("redirect_uri", REDIRECT)
                    .add("client_id", clientId).add("code_verifier", verifier).build()
                client.newCall(Request.Builder().url("https://accounts.spotify.com/api/token").post(form).build()).execute().use {
                    val o = JSONObject(it.body?.string() ?: "{}")
                    o.optString("refresh_token").ifBlank { throw IllegalStateException(o.optString("error_description", "token non ricevuto")) }
                }
            }
        } finally {
            withContext(Dispatchers.IO) { try { server.close() } catch (_: Exception) {} }
        }
    }
}

/** Posizione attuale del telefono ("usa la mia posizione"). */
object PhoneLocation {
    @SuppressLint("MissingPermission")
    suspend fun get(ctx: Context): Location? {
        val lm = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).filter {
            try { lm.isProviderEnabled(it) } catch (_: Exception) { false }
        }
        if (Build.VERSION.SDK_INT >= 30) {
            for (p in providers) {
                val l = withTimeoutOrNull(10_000) {
                    suspendCancellableCoroutine<Location?> { cont ->
                        lm.getCurrentLocation(p, null, ctx.mainExecutor) { cont.resume(it) }
                    }
                }
                if (l != null) return l
            }
        }
        return providers.mapNotNull { try { lm.getLastKnownLocation(it) } catch (_: Exception) { null } }.maxByOrNull { it.time }
    }
}

/** Immagini <-> tela 64x32 e galleria locale. */
object PixelImages {
    fun fromUri(ctx: Context, uri: Uri): IntArray? {
        val src = ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return null
        // ritaglio centrale 2:1
        val targetRatio = 2f
        var w = src.width
        var h = src.height
        var x = 0
        var y = 0
        if (w.toFloat() / h > targetRatio) { val nw = (h * targetRatio).toInt(); x = (w - nw) / 2; w = nw }
        else { val nh = (w / targetRatio).toInt(); y = (h - nh) / 2; h = nh }
        val crop = Bitmap.createBitmap(src, x, y, w, h)
        val small = Bitmap.createScaledBitmap(crop, 64, 32, true)
        val px = IntArray(64 * 32)
        small.getPixels(px, 0, 64, 0, 0, 64, 32)
        return px
    }

    private fun dir(ctx: Context) = File(ctx.filesDir, "gallery").apply { mkdirs() }

    fun save(ctx: Context, px: IntArray): File {
        val bmp = Bitmap.createBitmap(px, 64, 32, Bitmap.Config.ARGB_8888)
        val f = File(dir(ctx), "art_${System.currentTimeMillis()}.png")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    fun list(ctx: Context): List<File> = dir(ctx).listFiles()?.filter { it.extension == "png" }?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun load(f: File): IntArray? {
        val b = BitmapFactory.decodeFile(f.absolutePath) ?: return null
        if (b.width != 64 || b.height != 32) return null
        return IntArray(64 * 32).also { b.getPixels(it, 0, 64, 0, 0, 64, 32) }
    }
}
