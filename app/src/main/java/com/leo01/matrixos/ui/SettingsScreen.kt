package com.leo01.matrixos.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.Conn
import com.leo01.matrixos.data.PhoneLocation
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

val ALL_VIEWS = listOf(
    "radar" to "Radar sopra la testa", "map" to "Mini-radar tattico", "watch" to "Flight Watch", "fids" to "Tabellone FIDS",
    "metar" to "METAR", "clock" to "Orologio & meteo", "sl" to "Trasporti SL", "spotify" to "Spotify",
    "countdown" to "Countdown", "ticker" to "Ticker EUR/SEK", "stats" to "Statistiche cielo", "ambient" to "Ambient",
    "pixel" to "Pixel art",
)
private val DAYS = listOf("L", "M", "M", "G", "V", "S", "D")

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Panel {
        Text(title, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(4.dp))
        content()
    }
}

@Composable
fun SettingsScreen(vm: BoardVm) {
    val cfg by vm.config.collectAsStateWithLifecycle()
    val st by vm.state.collectAsStateWithLifecycle()
    val conn by vm.conn.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    fun save(k: String, v: Any, msg: String? = null) = vm.saveConfig(JSONObject().put(k, v), msg)

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ------------------------------------------------ connessione
        Section("Connessione") {
            var host by remember { mutableStateOf(vm.host.value) }
            MonoText(
                when (conn) { Conn.ONLINE -> "● ONLINE · fw ${st.fw} · ${st.ip} · ${st.rssi} dBm"; Conn.CONNECTING -> "● CONNESSIONE…"; else -> "● OFFLINE" },
                if (conn == Conn.ONLINE) C.Green else C.Amber, 11,
            )
            if (st.lux >= 0) MonoText("Luce stanza: %.0f lux".format(st.lux), C.Sub, 11)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(host, { host = it }, "IP del display (es. 192.168.1.50)", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn("OK", filled = true) { vm.setHost(host) }
            }
            val disc by vm.discovering.collectAsStateWithLifecycle()
            TextButton({ vm.discover() }) { Text(if (disc) "Ricerca in corso…" else "Cerca il display nella rete", color = C.Cyan) }
        }

        // ------------------------------------------------- rotazione
        Section("Viste in rotazione automatica") {
            val views = cfg.optString("views").split(",").map { it.trim() }.filter { it.isNotBlank() }
            SwitchRow("Rotazione automatica", "Le viste si alternano da sole", cfg.optBoolean("autoCycle", true)) { vm.cmd("auto", "on" to it); save("autoCycle", it) }
            var dwell by remember(cfg) { mutableFloatStateOf(cfg.optInt("dwell", 12).toFloat()) }
            MonoText("Durata di ogni vista: ${dwell.toInt()} s", C.Sub, 11)
            Slider(dwell, { dwell = it }, valueRange = 4f..60f, onValueChangeFinished = { save("dwell", dwell.toInt()) },
                colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Cyan, inactiveTrackColor = C.Card2))
            ALL_VIEWS.forEach { (id, label) ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(id in views, { on ->
                        val n = if (on) views + id else views - id
                        // mantiene l'ordine della lista completa
                        val ordered = ALL_VIEWS.map { it.first }.filter { it in n }
                        save("views", ordered.joinToString(","))
                    }, colors = CheckboxDefaults.colors(checkedColor = C.Cyan))
                    Text(label, color = C.Text, fontSize = 14.sp)
                }
            }
        }

        ScheduleSection(vm)

        // ---------------------------------------------------- display
        Section("Display & sensori") {
            SwitchRow("Auto-dimming", "Luminosità in base al sensore VEML7700", cfg.optBoolean("autoDim", true)) { save("autoDim", it) }
            var lux by remember(cfg) { mutableFloatStateOf(cfg.optInt("nightLux", 3).toFloat()) }
            MonoText("Soglia Cockpit Notturno: ${lux.toInt()} lux", C.Sub, 11)
            Slider(lux, { lux = it }, valueRange = 0f..50f, onValueChangeFinished = { save("nightLux", lux.toInt()) },
                colors = SliderDefaults.colors(thumbColor = C.Red, activeTrackColor = C.Red, inactiveTrackColor = C.Card2))
            MonoText("Al buio il display…", C.Sub, 11)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val nm = cfg.optString("nightMode", "red")
                Chip("Rosso tenue", nm == "red", C.Red) { save("nightMode", "red") }
                Chip("Si spegne", nm == "off", C.Red) { save("nightMode", "off") }
                Chip("Normale", nm == "none") { save("nightMode", "none") }
            }
            Sep()
            SwitchRow("Auto-rotazione 180°", "Accelerometro LIS3DH: capovolgi il pannello", cfg.optBoolean("autoRotate", true)) { save("autoRotate", it) }
            SwitchRow("Ruota 180° ora", "", cfg.optBoolean("rotate180")) { save("rotate180", it) }
            SwitchRow("Tap sulla scocca", "Tocco = vista successiva, doppio tocco = risveglia", cfg.optBoolean("tap", true)) { save("tap", it) }
            MonoText("Tasti: UP/DOWN cambiano vista · UP lungo = blocca vista · DOWN lungo = spegni · entrambi = aggiorna (5 s = hotspot setup)", C.Sub, 10, maxLines = 4, modifier = Modifier.padding(top = 6.dp))
        }

        // ------------------------------------------------------ avvisi
        Section("Avvisi & preferiti") {
            Text(
                "Con l'app aperta ricevi le notifiche dal display. Per riceverle sempre (anche fuori casa) installa l'app gratuita ntfy e iscriviti allo stesso argomento.",
                color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp,
            )
            var topic by remember(cfg) { mutableStateOf(cfg.optString("ntfyTopic")) }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(topic, { topic = it.filter { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }, "argomento ntfy (es. leo01-tuonome)", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn("SALVA") { save("ntfyTopic", topic, "Salvato") }
            }
            SwitchRow("Squawk d'emergenza (7700/7600/7500)", checked = cfg.optBoolean("alertEmergency", true)) { save("alertEmergency", it) }
            SwitchRow("Widebody e aerei rari", checked = cfg.optBoolean("alertRare", true)) { save("alertRare", it) }
            SwitchRow("Voli preferiti", checked = cfg.optBoolean("alertFav", true)) { save("alertFav", it) }
            ListField("Voli preferiti (callsign)", "favFlights", cfg.optString("favFlights"), "SAS1420, NOZ4AL", vm)
            ListField("Compagnie preferite (ICAO)", "favAirlines", cfg.optString("favAirlines"), "SAS, NOZ, FIN", vm)
            ListField("Tipi rari", "rareTypes", cfg.optString("rareTypes"), "A359, B77W, A388", vm)
        }

        // ---------------------------------------------------- aeroporti
        Section("Aeroporti & dati") {
            ListField("METAR (codici ICAO)", "metarIds", cfg.optString("metarIds", "ESSA,ESSB"), "ESSA,ESSB", vm)
            MonoText("Tabellone FIDS", C.Sub, 11, modifier = Modifier.padding(top = 8.dp))
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ARN", "BMA", "GOT", "MMX").forEach { a -> Chip(a, cfg.optString("fidsAirport", "ARN") == a) { save("fidsAirport", a) } }
            }
            var key by remember { mutableStateOf("") }
            Text(
                "Il tabellone usa l'API FlightInfo di Swedavia: registrati gratis su apideveloper.swedavia.se, iscriviti al prodotto FlightInfo e incolla la chiave.",
                color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp),
            )
            TextButton({ uri.openUri("https://apideveloper.swedavia.se/") }) { Text("Apri il portale Swedavia", color = C.Cyan) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(key, { key = it.trim() }, if (cfg.optBoolean("hasSwedaviaKey")) "Chiave salvata ✓" else "Subscription key", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn("SALVA") { if (key.isNotBlank()) { vm.saveConfig(JSONObject().put("swedaviaKey", key).put("hasSwedaviaKey", true), "Chiave salvata"); key = "" } }
            }
        }

        // ---------------------------------------------------- firmware
        Section("Firmware (OTA)") {
            MonoText("Versione sul display: ${st.fw.ifBlank { "?" }}", C.Sub, 11)
            Text(
                "Scarica FlightBoard-N.bin dalla pagina Releases del repository, poi caricalo qui: il display si aggiorna via Wi-Fi senza aprire la scocca.",
                color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp),
            )
            TextButton({ uri.openUri("https://github.com/123Simone123/GestionaleLego/releases") }) { Text("Apri Releases su GitHub", color = C.Cyan) }
            var busy by remember { mutableStateOf(false) }
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
                if (u != null) {
                    busy = true
                    scope.launch {
                        val bytes = ctx.contentResolver.openInputStream(u)?.use { it.readBytes() }
                        vm.toast.value = if (bytes == null || bytes.size < 100_000) "File non valido" else vm.uploadFirmware(bytes)
                        busy = false
                    }
                }
            }
            BigBtn(if (busy) "CARICAMENTO…" else "CARICA FIRMWARE .BIN", enabled = !busy && conn == Conn.ONLINE) { pick.launch(arrayOf("*/*")) }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallBtn("RIAVVIA DISPLAY", C.Amber) { vm.cmd("reboot") }
                SmallBtn("MODALITÀ SETUP WI-FI", C.Red) { vm.cmd("setup") }
            }
        }
    }
}

@Composable
private fun ListField(label: String, key: String, value: String, ph: String, vm: BoardVm) {
    var v by remember(value) { mutableStateOf(value) }
    MonoText(label, C.Sub, 11, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(v, { v = it.uppercase() }, ph, Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        SmallBtn("SALVA") { vm.saveConfig(JSONObject().put(key, v.replace(" ", "")), "Salvato") }
    }
}

@Composable
private fun ScheduleSection(vm: BoardVm) {
    val cfg by vm.config.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val arr = cfg.optJSONArray("schedule") ?: JSONArray()
    var days by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
    var start by remember { mutableStateOf("07:00") }
    var end by remember { mutableStateOf("08:30") }
    var mode by remember { mutableStateOf("views") }
    var views by remember { mutableStateOf(setOf("sl", "clock")) }

    fun pickTime(cur: String, set: (String) -> Unit) {
        TimePickerDialog(ctx, { _, h, m -> set("%02d:%02d".format(h, m)) }, cur.take(2).toInt(), cur.takeLast(2).toInt(), true).show()
    }

    Section("Programmazione oraria") {
        Text("Cambia modalità in base all'ora e al giorno. Vince la prima fascia che corrisponde.", color = C.Sub, fontSize = 12.sp)
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val d = o.optString("d").map { c -> DAYS.getOrNull(c.digitToInt() - 1) ?: "?" }.joinToString("")
            val v = o.optString("v").let { if (it == "night") "Cockpit notturno" else if (it == "off") "Spento" else it }
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoText("${o.optString("s")}–${o.optString("e")}  $d", C.Text, 12, FontWeight.Bold)
                    MonoText(v, C.Cyan, 11)
                }
                IconButton({
                    val n = JSONArray()
                    for (k in 0 until arr.length()) if (k != i) n.put(arr.get(k))
                    vm.saveConfig(JSONObject().put("schedule", n))
                }) { Icon(Icons.Default.Close, null, tint = C.Sub) }
            }
        }
        Sep()
        MonoText("NUOVA FASCIA", C.Sub, 10)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DAYS.forEachIndexed { i, l -> Chip(l, (i + 1) in days) { days = if ((i + 1) in days) days - (i + 1) else days + (i + 1) } }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("Da $start", true) { pickTime(start) { start = it } }
            Chip("A $end", true) { pickTime(end) { end = it } }
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("Viste", mode == "views") { mode = "views" }
            Chip("Cockpit notturno", mode == "night", C.Red) { mode = "night" }
            Chip("Spento", mode == "off", C.Red) { mode = "off" }
        }
        if (mode == "views") Column(Modifier.padding(top = 4.dp)) {
            ALL_VIEWS.chunked(2).forEach { row ->
                Row {
                    row.forEach { (id, label) ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(id in views, { views = if (it) views + id else views - id }, colors = CheckboxDefaults.colors(checkedColor = C.Cyan))
                            Text(label, color = C.Text, fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        BigBtn("AGGIUNGI FASCIA", enabled = days.isNotEmpty() && (mode != "views" || views.isNotEmpty())) {
            val v = if (mode == "views") ALL_VIEWS.map { it.first }.filter { it in views }.joinToString(",") else mode
            val slot = JSONObject().put("d", days.sorted().joinToString("")).put("s", start).put("e", end).put("v", v)
            vm.saveConfig(JSONObject().put("schedule", JSONArray(arr.toString()).put(slot)), "Fascia aggiunta")
        }
    }
}

@Composable
fun SetupScreen(vm: BoardVm, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val conn by vm.conn.collectAsStateWithLifecycle()
    val disc by vm.discovering.collectAsStateWithLifecycle()
    var ssid by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var sendLoc by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(vm.host.value) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    LaunchedEffect(conn) { if (conn == Conn.ONLINE && result == "ok") onDone() }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Section("Display già sul Wi-Fi di casa") {
            Text("Il display mostra il suo indirizzo IP all'accensione. L'app può anche trovarlo da sola.", color = C.Sub, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
            BigBtn(if (disc) "RICERCA IN CORSO…" else "CERCA AUTOMATICAMENTE", enabled = !disc) { vm.discover() }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(host, { host = it }, "oppure IP: 192.168.1.50", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn("COLLEGA", filled = true) { vm.setHost(host) }
            }
            if (conn == Conn.ONLINE) MonoText("● Collegato", C.Green, 12, FontWeight.Bold, Modifier.padding(top = 6.dp))
        }

        Section("Nuovo display (primo avvio)") {
            Text(
                "1. Accendi il display: senza rete crea l'hotspot LEO-01-Setup (testo sul pannello).\n" +
                    "2. Collega il telefono alla rete Wi-Fi LEO-01-Setup.\n" +
                    "3. Inserisci qui il Wi-Fi di casa (2.4 GHz) e premi INVIA.\n" +
                    "4. Torna sul Wi-Fi di casa e premi CERCA AUTOMATICAMENTE.",
                color = C.Sub, fontSize = 13.sp, lineHeight = 19.sp,
            )
            TextButton({ ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }) { Text("Apri impostazioni Wi-Fi", color = C.Cyan) }
            Field(ssid, { ssid = it }, "Nome rete di casa (SSID)", Modifier.fillMaxWidth(), mono = false)
            Spacer(Modifier.height(6.dp))
            Field(pass, { pass = it }, "Password Wi-Fi", Modifier.fillMaxWidth(), mono = false)
            SwitchRow("Invia anche la mia posizione", "Centra il radar su dove ti trovi ora", sendLoc) {
                sendLoc = it
                if (it && ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                    perm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            Spacer(Modifier.height(6.dp))
            BigBtn(if (busy) "INVIO…" else "INVIA AL DISPLAY", enabled = ssid.isNotBlank() && !busy) {
                busy = true
                scope.launch {
                    val loc = if (sendLoc) PhoneLocation.get(ctx) else null
                    result = vm.provision(ssid, pass, loc?.latitude, loc?.longitude)
                    busy = false
                    vm.toast.value = if (result == "ok") "Fatto! Il display si riavvia sul Wi-Fi di casa" else result
                }
            }
            if (result == "ok") MonoText("✓ Credenziali inviate. Ora ricollega il telefono al Wi-Fi di casa.", C.Green, 12, maxLines = 3, modifier = Modifier.padding(top = 8.dp))
        }
    }
}
