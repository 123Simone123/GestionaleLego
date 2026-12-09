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

/**
 * Login Spotify con OAuth PKCE direttamente dal browser, senza server locale:
 * Spotify rimanda a leo01matrixos://callback, che riapre l'app (intent-filter in MainActivity).
 */
object SpotifyAuth {
    const val REDIRECT = "leo01matrixos://callback"
    private const val SCOPES = "user-read-currently-playing user-read-playback-state user-modify-playback-state"

    /** Ultimo ritorno dal browser in attesa di essere scambiato con il token. */
    val pending = kotlinx.coroutines.flow.MutableStateFlow<Uri?>(null)

    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("spotify", Context.MODE_PRIVATE)

    fun isCallback(uri: Uri?) = uri != null && uri.scheme == "leo01matrixos" && uri.host == "callback"

    /** Apre la pagina di consenso di Spotify nel browser. */
    fun start(ctx: Context, clientId: String) {
        val verifier = b64(ByteArray(48).also { SecureRandom().nextBytes(it) })
        val stateTok = b64(ByteArray(12).also { SecureRandom().nextBytes(it) })
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        prefs(ctx).edit().putString("verifier", verifier).putString("state", stateTok).putString("client", clientId).apply()
        val url = Uri.parse("https://accounts.spotify.com/authorize").buildUpon()
            .appendQueryParameter("response_type", "code")
            .appendQueryParameter("client_id", clientId)
            .appendQueryParameter("scope", SCOPES)
            .appendQueryParameter("redirect_uri", REDIRECT)
            .appendQueryParameter("state", stateTok)
            .appendQueryParameter("code_challenge_method", "S256")
            .appendQueryParameter("code_challenge", challenge)
            .build()
        ctx.startActivity(Intent(Intent.ACTION_VIEW, url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Scambia il codice del redirect con il refresh token. Restituisce (clientId, refreshToken). */
    suspend fun finish(ctx: Context, uri: Uri): Pair<String, String> = withContext(Dispatchers.IO) {
        val p = prefs(ctx)
        uri.getQueryParameter("error")?.let { throw IllegalStateException(it) }
        val code = uri.getQueryParameter("code") ?: throw IllegalStateException("code")
        if (uri.getQueryParameter("state") != p.getString("state", null)) throw IllegalStateException("state")
        val clientId = p.getString("client", "") ?: ""
        val form = FormBody.Builder()
            .add("grant_type", "authorization_code").add("code", code).add("redirect_uri", REDIRECT)
            .add("client_id", clientId).add("code_verifier", p.getString("verifier", "") ?: "").build()
        client.newCall(Request.Builder().url("https://accounts.spotify.com/api/token").post(form).build()).execute().use {
            val o = JSONObject(it.body?.string() ?: "{}")
            val rt = o.optString("refresh_token").ifBlank { throw IllegalStateException(o.optString("error_description", o.optString("error", "token"))) }
            p.edit().remove("verifier").remove("state").apply()
            clientId to rt
        }
    }
}

/** Traffico aereo per l'anteprima senza display (stessa API gratuita del firmware). */
object SkyFetch {
    suspend fun flights(lat: Double, lon: Double, radiusKm: Int, altMin: Int, altMax: Int): List<Flight>? = withContext(Dispatchers.IO) {
        try {
            val nm = maxOf(1, (radiusKm / 1.852).toInt() + 1)
            val body = client.newCall(Request.Builder().url("https://api.airplanes.live/v2/point/$lat/$lon/$nm").build())
                .execute().use { it.body?.string() } ?: return@withContext null
            val ac = JSONObject(body).optJSONArray("ac") ?: return@withContext emptyList()
            val out = ArrayList<Flight>()
            for (i in 0 until ac.length()) {
                val a = ac.optJSONObject(i) ?: continue
                if (!a.has("lat")) continue
                val ground = a.optString("alt_baro") == "ground"
                val alt = if (ground) 0 else a.optInt("alt_baro", a.optInt("alt_geom", 0))
                if (!ground && (alt < altMin || alt > altMax)) continue
                val la = a.optDouble("lat"); val lo = a.optDouble("lon")
                val d = distKm(lat, lon, la, lo)
                if (d > radiusKm) continue
                val brg = bearing(lat, lon, la, lo)
                val cs = a.optString("flight").trim()
                val op = if (cs.length >= 4 && cs.take(3).all { it.isLetter() } && cs[3].isDigit()) cs.take(3) else ""
                out += Flight(
                    cs, cs, a.optString("hex"), a.optString("t"), a.optString("r"), op, alt,
                    a.optInt("baro_rate", a.optInt("geom_rate", 0)), a.optDouble("gs", 0.0).toInt(),
                    Math.round(d * 10) / 10.0, CARD[((brg + 22) % 360) / 45], a.optDouble("track", 0.0).toInt(),
                    "", "", a.optString("squawk"), ground, Airlines.color(op), brg,
                )
            }
            out.sortedBy { it.dist }
        } catch (e: Exception) { null }
    }

    private val CARD = arrayOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    private fun distKm(a1: Double, o1: Double, a2: Double, o2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(a2 - a1); val dLon = Math.toRadians(o2 - o1)
        val h = Math.sin(dLat / 2).let { it * it } + Math.cos(Math.toRadians(a1)) * Math.cos(Math.toRadians(a2)) * Math.sin(dLon / 2).let { it * it }
        return 2 * r * Math.atan2(Math.sqrt(h), Math.sqrt(1 - h))
    }
    private fun bearing(a1: Double, o1: Double, a2: Double, o2: Double): Int {
        val y = Math.sin(Math.toRadians(o2 - o1)) * Math.cos(Math.toRadians(a2))
        val x = Math.cos(Math.toRadians(a1)) * Math.sin(Math.toRadians(a2)) - Math.sin(Math.toRadians(a1)) * Math.cos(Math.toRadians(a2)) * Math.cos(Math.toRadians(o2 - o1))
        return ((Math.toDegrees(Math.atan2(y, x)).toInt()) + 360) % 360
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
