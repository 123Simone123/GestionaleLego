package com.leo01.matrixos.data

import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import okio.ByteString.Companion.toByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

enum class Conn { OFFLINE, CONNECTING, ONLINE }

/** Collegamento con il display: WebSocket per comandi e anteprima live, HTTP per configurazione e firmware. */
class BoardVm(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("matrixos", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    val host = MutableStateFlow(prefs.getString("host", "") ?: "")
    val conn = MutableStateFlow(Conn.OFFLINE)
    val state = MutableStateFlow(BoardState())
    val frame = MutableStateFlow<IntArray?>(null)
    val config = MutableStateFlow(JSONObject())
    val toast = MutableStateFlow<String?>(null)
    val discovering = MutableStateFlow(false)

    private var ws: WebSocket? = null
    private var loop: Job? = null
    private var gen = 0

    init {
        createChannel()
        start()
        if (host.value.isBlank()) discover()
    }

    fun setHost(h: String) {
        val clean = h.trim().removePrefix("http://").removeSuffix("/")
        prefs.edit().putString("host", clean).apply()
        host.value = clean
        restart()
    }

    fun restart() {
        ws?.cancel()
        ws = null
        start()
    }

    private fun start() {
        loop?.cancel()
        val myGen = ++gen
        loop = viewModelScope.launch {
            while (myGen == gen) {
                val h = host.value
                if (h.isBlank()) { conn.value = Conn.OFFLINE; delay(1000); continue }
                if (ws == null) {
                    conn.value = Conn.CONNECTING
                    openWs(h, myGen)
                    loadConfig()
                }
                delay(3000)
            }
        }
    }

    private fun openWs(h: String, myGen: Int) {
        val req = Request.Builder().url("ws://$h/ws").build()
        ws = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (myGen == gen) conn.value = Conn.ONLINE
            }
            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val o = JSONObject(text)
                    when (o.optString("type")) {
                        "state" -> state.value = BoardState.parse(o)
                        "alert" -> notify(o.optString("title"), o.optString("body"))
                    }
                } catch (_: Exception) {}
            }
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (bytes.size != 64 * 32 * 2) return
                val b = bytes.toByteArray()
                val out = IntArray(64 * 32)
                for (i in out.indices) {
                    val v = (b[i * 2].toInt() and 0xFF) or ((b[i * 2 + 1].toInt() and 0xFF) shl 8)
                    val r = ((v shr 11) and 31) * 255 / 31
                    val g = ((v shr 5) and 63) * 255 / 63
                    val bl = (v and 31) * 255 / 31
                    out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
                }
                frame.value = out
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (ws === webSocket) { ws = null; conn.value = Conn.OFFLINE }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (ws === webSocket) { ws = null; conn.value = Conn.OFFLINE }
            }
        })
    }

    // ------------------------------------------------------------ comandi
    fun cmd(name: String, vararg kv: Pair<String, Any?>) {
        val o = JSONObject().put("cmd", name)
        kv.forEach { (k, v) -> o.put(k, v) }
        send(o)
    }

    fun send(o: JSONObject) {
        val s = o.toString()
        if (ws?.send(s) == true) return
        val h = host.value
        if (h.isBlank()) { toast.value = "Display non collegato"; return }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url("http://$h/api/cmd").post(s.toRequestBody(JSON)).build()).execute().close()
            } catch (e: Exception) {
                toast.value = "Display non raggiungibile"
            }
        }
    }

    /** Tela intera 64x32 (ARGB) inviata come RGB565 little-endian. */
    fun sendCanvas(px: IntArray) {
        val b = ByteArray(64 * 32 * 2)
        for (i in 0 until 64 * 32) {
            val c = px[i]
            val r = (c shr 16) and 255
            val g = (c shr 8) and 255
            val bl = c and 255
            val v = ((r and 0xF8) shl 8) or ((g and 0xFC) shl 3) or (bl shr 3)
            b[i * 2] = (v and 255).toByte()
            b[i * 2 + 1] = (v shr 8).toByte()
        }
        if (ws?.send(b.toByteString()) != true) toast.value = "Serve la connessione live (WebSocket)"
    }

    fun loadConfig() {
        val h = host.value
        if (h.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url("http://$h/api/config").build()).execute().use {
                    if (it.isSuccessful) config.value = JSONObject(it.body!!.string())
                }
            } catch (_: Exception) {}
        }
    }

    fun saveConfig(patch: JSONObject, msg: String? = null) {
        val merged = JSONObject(config.value.toString())
        patch.keys().forEach { merged.put(it, patch.get(it)) }
        config.value = merged
        val h = host.value
        viewModelScope.launch(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url("http://$h/api/config").post(patch.toString().toRequestBody(JSON)).build())
                    .execute().use { if (it.isSuccessful && msg != null) toast.value = msg }
            } catch (e: Exception) {
                toast.value = "Salvataggio non riuscito: display offline"
            }
        }
    }

    fun cfgStr(k: String, d: String = "") = config.value.optString(k, d)
    fun cfgInt(k: String, d: Int = 0) = config.value.optInt(k, d)
    fun cfgBool(k: String, d: Boolean = false) = config.value.optBoolean(k, d)
    fun cfgArr(k: String): JSONArray = config.value.optJSONArray(k) ?: JSONArray()

    /** Setup dal hotspot LEO-01-Setup: credenziali Wi-Fi + posizione. */
    suspend fun provision(ssid: String, pass: String, lat: Double?, lon: Double?): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("ssid", ssid).put("pass", pass)
        if (lat != null && lon != null) body.put("cfg", JSONObject().put("lat", lat).put("lon", lon))
        try {
            http.newCall(Request.Builder().url("http://192.168.4.1/api/wifi").post(body.toString().toRequestBody(JSON)).build())
                .execute().use { if (it.isSuccessful) "ok" else "Errore ${it.code}" }
        } catch (e: Exception) {
            "Non trovo il display: sei collegato alla rete LEO-01-Setup?"
        }
    }

    suspend fun uploadFirmware(bytes: ByteArray): String = withContext(Dispatchers.IO) {
        val h = host.value
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("fw", "firmware.bin", bytes.toRequestBody("application/octet-stream".toMediaType()))
            .build()
        val client = http.newBuilder().readTimeout(120, TimeUnit.SECONDS).writeTimeout(120, TimeUnit.SECONDS).build()
        try {
            client.newCall(Request.Builder().url("http://$h/update").post(body).build()).execute().use {
                if (it.isSuccessful) "Firmware caricato: il display si riavvia" else "Errore: ${it.body?.string()}"
            }
        } catch (e: Exception) {
            "Caricamento non riuscito: ${e.message}"
        }
    }

    // --------------------------------------------------- ricerca in rete
    @SuppressLint("MissingPermission")
    fun discover() {
        if (discovering.value) return
        val ctx = getApplication<Application>()
        val nsd = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
        val wifi = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
        val lock = wifi.createMulticastLock("leo01").apply { setReferenceCounted(false); acquire() }
        discovering.value = true
        var listener: NsdManager.DiscoveryListener? = null
        val stop = {
            try { listener?.let { nsd.stopServiceDiscovery(it) } } catch (_: Exception) {}
            try { lock.release() } catch (_: Exception) {}
            discovering.value = false
        }
        listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(t: String) {}
            override fun onDiscoveryStopped(t: String) {}
            override fun onStartDiscoveryFailed(t: String, e: Int) { discovering.value = false }
            override fun onStopDiscoveryFailed(t: String, e: Int) {}
            override fun onServiceLost(s: NsdServiceInfo) {}
            override fun onServiceFound(s: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                nsd.resolveService(s, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(s: NsdServiceInfo, e: Int) {}
                    override fun onServiceResolved(s: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val ip = s.host?.hostAddress ?: return
                        viewModelScope.launch {
                            setHost(ip)
                            toast.value = "Display trovato: $ip"
                            stop()
                        }
                    }
                })
            }
        }
        try {
            nsd.discoverServices("_leo01._tcp", NsdManager.PROTOCOL_DNS_SD, listener)
        } catch (e: Exception) { stop(); return }
        viewModelScope.launch {
            delay(12000)
            if (discovering.value) {
                stop()
                if (conn.value != Conn.ONLINE) toast.value = "Display non trovato: inserisci l'IP mostrato sul pannello"
            }
        }
    }

    // ------------------------------------------------------ notifiche
    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getApplication<Application>().getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("alerts", "Avvisi voli", NotificationManager.IMPORTANCE_HIGH))
        }
    }

    private var notifId = 100
    private fun notify(title: String, body: String) {
        val ctx = getApplication<Application>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val n = NotificationCompat.Builder(ctx, "alerts")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentTitle("✈ $title")
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        ctx.getSystemService(NotificationManager::class.java).notify(notifId++, n)
    }

    override fun onCleared() {
        gen++
        ws?.cancel()
    }

    companion object {
        val JSON = "application/json".toMediaType()
    }
}
