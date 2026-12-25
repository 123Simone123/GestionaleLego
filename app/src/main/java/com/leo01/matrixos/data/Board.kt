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
import com.leo01.matrixos.i18n.S
import com.leo01.matrixos.sim.Sim
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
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

/** OFFLINE = anteprima simulata, ONLINE = Wi-Fi di casa, CLOUD = via broker MQTT da fuori casa. */
enum class Conn { OFFLINE, CONNECTING, ONLINE, CLOUD }

/**
 * Collegamento con il display: WebSocket in casa, MQTT (EMQX Cloud) fuori casa,
 * e un display simulato quando il pannello non risponde.
 */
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
    val config = MutableStateFlow(loadCachedConfig())
    val toast = MutableStateFlow<String?>(null)
    val discovering = MutableStateFlow(false)
    val cloudCfg = MutableStateFlow(loadCloudCfg())
    val cloudLink = MutableStateFlow(false)
    val headerOpen = MutableStateFlow(prefs.getBoolean("headerOpen", false))

    /** Display virtuale usato quando quello vero non è raggiungibile. */
    val sim = Sim()

    private var ws: WebSocket? = null
    @Volatile private var wsOnline = false
    @Volatile private var boardOnlineCloud = false
    @Volatile private var lastCloudState = 0L
    private var lastBoard = BoardState()
    private var loop: Job? = null
    private var gen = 0
    private var pendingCfg = JSONObject(prefs.getString("pendingCfg", "{}") ?: "{}")

    private val cloud = Cloud(onMessage = ::onCloudMessage, onLink = { cloudLink.value = it; if (!it) boardOnlineCloud = false })


    fun setHeaderOpen(v: Boolean) { headerOpen.value = v; prefs.edit().putBoolean("headerOpen", v).apply() }

    fun setHost(h: String) {
        val clean = h.trim().removePrefix("http://").removeSuffix("/")
        prefs.edit().putString("host", clean).apply()
        host.value = clean
        restart()
    }

    fun restart() {
        ws?.cancel()
        ws = null
        wsOnline = false
        start()
    }

    private fun start() {
        loop?.cancel()
        val myGen = ++gen
        loop = viewModelScope.launch {
            var tick = 0
            while (myGen == gen) {
                val h = host.value
                if (h.isNotBlank() && ws == null && tick % 3 == 0) {
                    openWs(h, myGen)
                    loadConfig()
                }
                // fuori dalla rete di casa: prova il cloud
                val cc = cloudCfg.value
                if (!wsOnline && cc.usable) cloud.connect(cc) else if (wsOnline || !cc.usable) cloud.close()
                if (conn.value == Conn.CLOUD && tick % 10 == 0) {
                    cloud.publish("cmd", """{"cmd":"hello"}""".toByteArray(), 0)
                    cloud.publish("cmd", """{"cmd":"live"}""".toByteArray(), 0)
                }
                updateConn()
                tick++
                delay(1000)
            }
        }
    }

    private fun updateConn() {
        val cloudFresh = cloudLink.value && boardOnlineCloud
        val next = when {
            wsOnline -> Conn.ONLINE
            cloudFresh -> Conn.CLOUD
            else -> Conn.OFFLINE
        }
        if (next != conn.value) {
            val wasLinked = conn.value == Conn.ONLINE || conn.value == Conn.CLOUD
            conn.value = next
            if (next == Conn.ONLINE || next == Conn.CLOUD) flushPendingConfig()
            if (next == Conn.CLOUD) {
                cloud.publish("cmd", """{"cmd":"hello"}""".toByteArray(), 0)
                cloud.publish("cmd", """{"cmd":"live"}""".toByteArray(), 0)
            }
            if (wasLinked && next == Conn.OFFLINE) syncSimFromBoard()
        }
    }

    private fun openWs(h: String, myGen: Int) {
        val req = Request.Builder().url("ws://$h/ws").build()
        ws = http.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (myGen == gen) { wsOnline = true; updateConn() }
            }
            override fun onMessage(webSocket: WebSocket, text: String) = handleText(text)
            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (conn.value == Conn.ONLINE) decodeFrame(bytes.toByteArray())?.let { frame.value = it }
            }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (ws === webSocket) { ws = null; wsOnline = false; updateConn() }
            }
            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (ws === webSocket) { ws = null; wsOnline = false; updateConn() }
            }
        })
    }

    private fun handleText(text: String) {
        try {
            val o = JSONObject(text)
            when (o.optString("type")) {
                "state" -> { val s = BoardState.parse(o); lastBoard = s; if (conn.value != Conn.OFFLINE || wsOnline) state.value = s }
                "alert" -> notify(o.optString("title"), o.optString("body"))
            }
        } catch (_: Exception) {}
    }

    private fun decodeFrame(b: ByteArray): IntArray? {
        if (b.size != 64 * 32 * 2) return null
        val out = IntArray(64 * 32)
        for (i in out.indices) {
            val v = (b[i * 2].toInt() and 0xFF) or ((b[i * 2 + 1].toInt() and 0xFF) shl 8)
            val r = ((v shr 11) and 31) * 255 / 31
            val g = ((v shr 5) and 63) * 255 / 63
            val bl = (v and 31) * 255 / 31
            out[i] = (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        }
        return out
    }

    // ------------------------------------------------------------ cloud
    private fun onCloudMessage(sub: String, payload: ByteArray) {
        when (sub) {
            "online" -> { boardOnlineCloud = String(payload) == "1"; viewModelScope.launch { updateConn() } }
            "state" -> { lastCloudState = System.currentTimeMillis(); boardOnlineCloud = true; if (!wsOnline) handleText(String(payload)) }
            "frame" -> if (conn.value == Conn.CLOUD) decodeFrame(payload)?.let { frame.value = it }
            "config" -> if (!wsOnline) try { setConfig(JSONObject(String(payload))) } catch (_: Exception) {}
            "alert" -> if (!wsOnline) handleText(String(payload))
        }
    }

    fun saveCloud(c: CloudCfg, sendToBoard: Boolean) {
        prefs.edit().putBoolean("cloudOn", c.on).putString("cloudHost", c.host.trim()).putInt("cloudPort", c.port)
            .putString("cloudUser", c.user.trim()).putString("cloudPass", c.pass).putString("cloudBase", c.base.trim()).apply()
        cloudCfg.value = c
        cloud.close()
        if (sendToBoard) {
            val p = JSONObject().put("mqttOn", c.on).put("mqttHost", c.host.trim()).put("mqttPort", c.port)
                .put("mqttUser", c.user.trim()).put("mqttBase", c.base.trim())
            if (c.pass.isNotBlank()) p.put("mqttPass", c.pass)
            saveConfig(p, S.cloudSaved.now())
        } else toast.value = S.cloudSavedApp.now()
    }

    fun cloudError() = cloud.lastError

    private fun loadCloudCfg(): CloudCfg {
        var base = prefs.getString("cloudBase", "") ?: ""
        if (base.isBlank()) {
            base = "leo01/" + java.util.UUID.randomUUID().toString().replace("-", "").take(10)
            prefs.edit().putString("cloudBase", base).apply()
        }
        return CloudCfg(
            prefs.getBoolean("cloudOn", false), prefs.getString("cloudHost", "") ?: "", prefs.getInt("cloudPort", 8883),
            prefs.getString("cloudUser", "") ?: "", prefs.getString("cloudPass", "") ?: "", base,
        )
    }

    // ------------------------------------------------------------ comandi
    fun cmd(name: String, vararg kv: Pair<String, Any?>) {
        val o = JSONObject().put("cmd", name)
        kv.forEach { (k, v) -> o.put(k, v) }
        send(o)
    }

    /** Vero solo con il display sulla rete di casa: la stessa condizione che abilita il caricamento del firmware. */
    private fun criticalAllowed(): Boolean {
        if (conn.value == Conn.ONLINE) return true
        toast.value = S.needsDisplay.now()
        return false
    }

    fun send(o: JSONObject) {
        // riavvio, setup Wi-Fi e reset: mai in coda e mai all'anteprima, da qualunque punto partano
        if (o.optString("cmd") in CRITICAL && !criticalAllowed()) return
        val s = o.toString()
        when (conn.value) {
            Conn.ONLINE -> {
                if (ws?.send(s) == true) return
                val h = host.value
                viewModelScope.launch(Dispatchers.IO) {
                    try { http.newCall(Request.Builder().url("http://$h/api/cmd").post(s.toRequestBody(JSON)).build()).execute().use { if (!it.isSuccessful) toast.value = S.errorCode.now().format(it.code) } }
                    catch (e: Exception) { toast.value = S.toastUnreachable.now() }
                }
            }
            Conn.CLOUD -> {
                // il laser trascinato manda un comando ogni 60 ms: QoS 0 per non intasare il broker
                val qos = if (o.optString("cmd") == "fxtap") 0 else 1
                if (!cloud.publish("cmd", s.toByteArray(), qos)) toast.value = S.toastUnreachable.now()
            }
            else -> {
                // anteprima: il display virtuale esegue il comando
                sim.handle(o)
                when (o.optString("cmd")) {
                    "loc" -> { simFetchAt = 0 }
                    "bri" -> state.value = state.value.copy(bri = o.optInt("v", state.value.bri))
                }
                publishSimState()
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
        when (conn.value) {
            Conn.ONLINE -> if (ws?.send(b.toByteString()) != true) toast.value = S.toastUnreachable.now()
            Conn.CLOUD -> cloud.publish("canvas", b, 0)
            else -> { sim.canvas(px); publishSimState() }
        }
    }

    fun loadConfig() {
        val h = host.value
        if (h.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                http.newCall(Request.Builder().url("http://$h/api/config").build()).execute().use {
                    if (it.isSuccessful) setConfig(JSONObject(it.body!!.string()))
                }
            } catch (_: Exception) {}
        }
    }

    private fun setConfig(o: JSONObject) {
        // le modifiche fatte offline restano visibili finché non arrivano al display
        pendingCfg.keys().forEach { o.put(it, pendingCfg.get(it)) }
        config.value = o
        prefs.edit().putString("cfgCache", o.toString()).apply()
        syncSimFromConfig()
    }

    private fun loadCachedConfig(): JSONObject = try { JSONObject(prefs.getString("cfgCache", "{}") ?: "{}") } catch (_: Exception) { JSONObject() }

    fun saveConfig(patch: JSONObject, msg: String? = null) {
        val merged = JSONObject(config.value.toString())
        patch.keys().forEach { merged.put(it, patch.get(it)) }
        config.value = merged
        prefs.edit().putString("cfgCache", merged.toString()).apply()
        syncSimFromConfig()
        when (conn.value) {
            Conn.ONLINE -> {
                val h = host.value
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        http.newCall(Request.Builder().url("http://$h/api/config").post(patch.toString().toRequestBody(JSON)).build())
                            .execute().use { if (!it.isSuccessful) toast.value = S.errorCode.now().format(it.code) else if (msg != null) toast.value = msg }
                    } catch (e: Exception) {
                        queuePending(patch)
                    }
                }
            }
            Conn.CLOUD -> {
                if (cloud.publish("cmd", JSONObject().put("cmd", "config").put("cfg", patch).toString().toByteArray())) { if (msg != null) toast.value = msg }
                else queuePending(patch)
            }
            else -> queuePending(patch)
        }
    }

    /** Ripristino delle impostazioni: parte solo col display collegato e, se non arriva, non resta in coda. */
    fun resetDefaults() {
        if (!criticalAllowed()) return
        val patch = Fw.settings()
        val h = host.value
        viewModelScope.launch {
            val code = withContext(Dispatchers.IO) {
                try { http.newCall(Request.Builder().url("http://$h/api/config").post(patch.toString().toRequestBody(JSON)).build()).execute().use { it.code } } catch (_: Exception) { -1 }
            }
            if (code !in 200..299) { toast.value = if (code < 0) S.toastUnreachable.now() else S.errorCode.now().format(code); return@launch }
            patch.keys().forEach { pendingCfg.remove(it) }   // vecchie modifiche in attesa: il reset le supera
            prefs.edit().putString("pendingCfg", pendingCfg.toString()).apply()
            val merged = JSONObject(config.value.toString())
            patch.keys().forEach { merged.put(it, patch.get(it)) }
            setConfig(merged)
            toast.value = S.resetDone.now()
        }
    }

    private fun queuePending(patch: JSONObject) {
        patch.keys().forEach { pendingCfg.put(it, patch.get(it)) }
        prefs.edit().putString("pendingCfg", pendingCfg.toString()).apply()
        toast.value = S.toastSavedLater.now()
    }

    private fun flushPendingConfig() {
        if (pendingCfg.length() == 0) return
        val p = pendingCfg
        pendingCfg = JSONObject()
        prefs.edit().putString("pendingCfg", "{}").apply()
        saveConfig(p, S.toastSynced.now())
    }

    fun cfgStr(k: String, d: String = "") = config.value.optString(k, d)
    fun cfgInt(k: String, d: Int = 0) = config.value.optInt(k, d)
    fun cfgBool(k: String, d: Boolean = false) = config.value.optBoolean(k, d)
    fun cfgArr(k: String): JSONArray = config.value.optJSONArray(k) ?: JSONArray()

    // ------------------------------------------------------- simulatore
    private var simFetchAt = 0L
    private var simFlights: List<Flight> = emptyList()

    private fun syncSimFromConfig() {
        val c = config.value
        sim.place = c.optString("place", Fw.PLACE)
        sim.radius = c.optInt("radiusKm", 25)
        sim.priority = c.optString("priority", "nearest")
        sim.countdowns = c.optJSONArray("countdowns") ?: JSONArray()
        if (c.has("lavaPal")) sim.lavaPal = c.optInt("lavaPal")
        sim.arcadeIdleSec = c.optInt("arcadeIdleTimeoutSec", 45)
    }

    private fun syncSimFromBoard() {
        val b = lastBoard
        if (b.fx.isNotBlank()) sim.fxName = b.fx
        sim.lavaPal = b.lavaPal
        if (b.shown.isNotBlank() && b.shown != "message") sim.view = b.shown
    }

    private fun startSim() {
        // sul thread principale: i comandi dell'app e il disegno non si accavallano
        viewModelScope.launch {
            var lastState = 0L
            while (isActive) {
                val c = conn.value
                if (c == Conn.OFFLINE || c == Conn.CONNECTING) {
                    val now = System.currentTimeMillis()
                    frame.value = sim.render(now)
                    if (now - lastState > 500) { lastState = now; publishSimState() }
                    if (now - simFetchAt > 30_000) { simFetchAt = now; fetchSimFlights() }
                    delay(40)
                } else delay(300)
            }
        }
    }

    private fun fetchSimFlights() {
        val c = config.value
        val lat = c.optDouble("lat", Fw.LAT)
        val lon = c.optDouble("lon", Fw.LON)
        val r = c.optInt("radiusKm", 25)
        viewModelScope.launch(Dispatchers.IO) {
            val f = SkyFetch.flights(lat, lon, r, c.optInt("altMin", 0), c.optInt("altMax", Fw.ALT_MAX)) ?: return@launch
            simFlights = f
            sim.flights = f
            sim.statCount = maxOf(sim.statCount, f.size)
        }
    }

    private fun publishSimState() {
        val now = System.currentTimeMillis()
        val b = lastBoard
        state.value = b.copy(
            view = sim.view, shown = sim.shown(now), label = "", fx = sim.fxName, lavaPal = sim.lavaPal,
            power = sim.power, off = !sim.power, auto = b.auto, pinned = true,
            place = config.value.optString("place", b.place), radius = config.value.optInt("radiusKm", b.radius),
            focus = sim.focusHex, flights = if (simFlights.isNotEmpty()) simFlights else b.flights,
            msgOn = sim.msgOn, msgLeft = sim.msgLeft(now), game = sim.game, score = sim.score, over = sim.over,
            timerOn = sim.timerOn, timerLabel = sim.timerLabel, timerLeft = sim.timerLeft(now), timerTotal = (sim.timerTotal / 1000).toInt(),
            statCount = maxOf(b.statCount, sim.statCount), net = true, err = "",
        )
    }

    /** Setup dal hotspot LEO-01-Setup: credenziali Wi-Fi + posizione. */
    suspend fun provision(ssid: String, pass: String, lat: Double?, lon: Double?): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("ssid", ssid).put("pass", pass)
        if (lat != null && lon != null) body.put("cfg", JSONObject().put("lat", lat).put("lon", lon))
        try {
            http.newCall(Request.Builder().url("http://192.168.4.1/api/wifi").post(body.toString().toRequestBody(JSON)).build())
                .execute().use { if (it.isSuccessful) "ok" else S.errorCode.now().format(it.code) }
        } catch (e: Exception) {
            S.provisionNotFound.now()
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
                if (it.isSuccessful) S.fwLoaded.now() else S.fwError.now() + " " + (it.body?.string() ?: "")
            }
        } catch (e: Exception) {
            S.fwUploadFailed.now() + " " + (e.message ?: "")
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
                            toast.value = S.displayFound.now().format(ip)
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
                stop()   // "display non trovato" lo dice la fascia fissa in basso
            }
        }
    }

    // ------------------------------------------------------ notifiche
    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getApplication<Application>().getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("alerts", S.notifChannel.now(), NotificationManager.IMPORTANCE_HIGH))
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
        cloud.close()
    }

    // in fondo alla classe: quando partono i coroutine (che girano subito sul main thread)
    // tutte le proprietà sopra sono già inizializzate
    init {
        createChannel()
        syncSimFromConfig()
        sim.fxName = Fw.fxName(config.value.optString("fx", Fw.FX))  // stessa scena di partenza del display
        start()
        startSim()
        if (host.value.isBlank()) discover()
    }

    companion object {
        val JSON = "application/json".toMediaType()
        private val CRITICAL = setOf("reboot", "restart", "setup", "wifi_setup", "factory_reset", "reset_defaults")
    }
}
