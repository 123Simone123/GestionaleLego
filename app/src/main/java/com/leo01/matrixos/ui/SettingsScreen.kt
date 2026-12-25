package com.leo01.matrixos.ui

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leo01.matrixos.BuildConfig
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.Conn
import com.leo01.matrixos.data.CloudCfg
import com.leo01.matrixos.data.FlightCodes
import com.leo01.matrixos.data.Fw
import com.leo01.matrixos.data.PhoneLocation
import com.leo01.matrixos.i18n.I18n
import com.leo01.matrixos.i18n.Lang
import com.leo01.matrixos.i18n.L
import com.leo01.matrixos.i18n.S
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.pow

val ALL_VIEWS = listOf("radar", "map", "watch", "fids", "metar", "clock", "sl", "spotify", "countdown", "ticker", "stats", "ambient", "pixel")

/** Sezione richiudibile: il titolo resta sempre visibile, il contenuto si apre con un tocco. */
@Composable
private fun Section(title: String, open: Boolean = false, badge: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    var shown by rememberSaveable { mutableStateOf(open) }
    Panel {
        Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).clickable { shown = !shown }, verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            badge?.invoke()
            Icon(if (shown) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = C.Sub)
        }
        if (shown) content()
    }
}

private fun seconds(s: Int) = if (s < 120) "$s s" else if (s % 60 == 0) "${s / 60} min" else "${s / 60} min ${s % 60} s"
/** Passi comodi da scegliere col dito: 1, 5, 10, 30, 60. */
private fun nice(v: Float): Int {
    val step = when { v < 20 -> 1; v < 120 -> 5; v < 300 -> 10; v < 1200 -> 30; else -> 60 }
    return Math.round(v / step) * step
}

/**
 * Cursore legato a una chiave intera del firmware: stesso intervallo, stessa unità, invio solo al rilascio.
 * `curve` > 1 dà più spazio ai valori piccoli.
 */
@Composable
private fun CfgSlider(
    vm: BoardVm, label: String, key: String, def: Int, min: Int, max: Int, color: Color = C.Cyan, curve: Double = 1.0,
    unit: (Int) -> String = ::seconds, snap: (Float) -> Int = ::nice,
) {
    val cfg by vm.config.collectAsStateWithLifecycle()
    val saved = cfg.optInt(key, def)
    fun toPos(v: Int) = ((v - min).toDouble() / (max - min)).coerceIn(0.0, 1.0).pow(1 / curve).toFloat()
    fun toVal(p: Float) = snap((min + (max - min) * p.toDouble().pow(curve)).toFloat()).coerceIn(min, max)
    var pos by remember(saved) { mutableFloatStateOf(toPos(saved)) }
    var moved by remember(saved) { mutableStateOf(false) }
    val v = if (moved) toVal(pos) else saved
    Row(Modifier.fillMaxWidth().padding(top = 8.dp)) {
        MonoText(label, C.Sub, 11, modifier = Modifier.weight(1f), maxLines = 2)
        MonoText(unit(v), C.Text, 11, FontWeight.Bold)
    }
    NeonSlider(pos, 0f..1f, onChange = { moved = true; pos = it }, onDone = { if (moved && toVal(pos) != saved) vm.saveConfig(JSONObject().put(key, toVal(pos))) }, color = color)
}

private fun pickTime(ctx: android.content.Context, cur: String, set: (String) -> Unit) {
    val h0 = cur.substringBefore(":").toIntOrNull() ?: 0
    val m0 = cur.substringAfter(":").toIntOrNull() ?: 0
    TimePickerDialog(ctx, { _, h, m -> set("%02d:%02d".format(Locale.US, h, m)) }, h0, m0, true).show()
}

@OptIn(ExperimentalLayoutApi::class)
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
        Section(S.language.t, open = true) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Lang.entries.forEach { l -> Chip(l.label, I18n.lang.value == l) { I18n.set(ctx, l) } }
            }
        }

        Section(S.connection.t, open = true) {
            var host by remember { mutableStateOf(vm.host.value) }
            MonoText(
                when (conn) {
                    Conn.ONLINE -> "● ONLINE · fw ${st.fw} · ${st.ip} · ${st.rssi} dBm"
                    Conn.CLOUD -> "● CLOUD · fw ${st.fw}"
                    else -> "● OFFLINE · " + S.previewLabel.t.uppercase()
                },
                if (conn == Conn.ONLINE || conn == Conn.CLOUD) C.Green else C.Amber, 11, maxLines = 2,
            )
            if (st.lux >= 0) MonoText(S.roomLight.t.format(I18n.num(Math.round(st.lux).toInt())), C.Sub, 11)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(host, { host = it }, S.ipHint.t, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn("OK", filled = true) { vm.setHost(host) }
            }
            val disc by vm.discovering.collectAsStateWithLifecycle()
            TextButton({ vm.discover() }) { Text(if (disc) S.searching.t else S.searchNetwork.t, color = C.Cyan) }
        }

        // ---------------------------------------------------- Spotify
        Section("Spotify", badge = { SpotifyPill(st.spState) }) {
            var setup by rememberSaveable { mutableStateOf(false) }
            val linked = st.spState != "unconfigured" || cfg.optBoolean("spotifyLinked")
            LinkPill(if (linked) S.spotifyRelink.t else S.spotifyLink.t, C.Green) { setup = !setup }
            if (setup) SpotifySetup(vm)
            SectionLabel(S.spWhenPlaying.t)
            val alt = cfg.optString("spotifyPriorityMode", "sticky") == "alternate"
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Chip(S.spSticky.t, !alt) { save("spotifyPriorityMode", "sticky") }
                Chip(S.spAlternate.t, alt) { save("spotifyPriorityMode", "alternate") }
            }
            if (alt) {
                CfgSlider(vm, "Spotify", "spotifyAltTrackSec", 60, 10, 600, curve = 2.0)
                CfgSlider(vm, S.spOthers.t, "spotifyAltAmbientSec", 30, 10, 600, curve = 2.0)
            }
            // 0 = esce subito, altrimenti 30..300 come nel firmware
            CfgSlider(vm, S.spPause.t, "spotifyPauseGraceSec", 120, 0, 300, snap = { if (it < 15) 0 else maxOf(30, nice(it)) })
        }

        // ------------------------------------------------------ radar
        Section(S.tabRadar.t) {
            RadarSettings(vm)
            Sep()
            CfgSlider(vm, S.cardTime.t, "flightCardSec", 90, 15, 300)
            CfgSlider(vm, S.cardPause.t, "flightCooldownSec", 240, 0, 900)
            CfgSlider(vm, S.cardRepeat.t, "flightDedupeSec", 1200, 60, 7200, curve = 2.0)
        }

        Section(S.alertsTitle.t) {
            SwitchRow(S.alertEmergency.t, checked = cfg.optBoolean("alertEmergency", true)) { save("alertEmergency", it) }
            SwitchRow(S.alertRare.t, checked = cfg.optBoolean("alertRare", true)) { save("alertRare", it) }
            SwitchRow(S.alertFav.t, checked = cfg.optBoolean("alertFav", true)) { save("alertFav", it) }
            ListField(S.favFlights.t, "favFlights", cfg.optString("favFlights"), "SK1420, SAS1420, DY4312", vm)
            ListField(S.favAirlines.t, "favAirlines", cfg.optString("favAirlines", Fw.AIRLINES), "SK, DY, AY", vm)
            ListField(S.rareTypes.t, "rareTypes", cfg.optString("rareTypes", Fw.RARE), "A359, B77W, A388", vm, lines = 2)
            var topic by remember(cfg) { mutableStateOf(cfg.optString("ntfyTopic")) }
            SectionLabel("ntfy")
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(topic, { topic = it.filter { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }, S.ntfyHint.t, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn(S.save.t.uppercase()) { save("ntfyTopic", topic, S.saved.now()) }
            }
        }

        // ------------------------------------------- notte e orologio
        Section(S.nightClock.t) {
            val on = cfg.optBoolean("nightEnabled", true)
            SwitchRow(S.nightByTime.t, checked = on) { save("nightEnabled", it) }
            if (on) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val a = cfg.optString("nightStart", "23:30"); val b = cfg.optString("nightEnd", "07:30")
                Chip(S.from.t + " " + a, true, C.Red) { pickTime(ctx, a) { save("nightStart", it) } }
                Chip(S.to.t + " " + b, true, C.Red) { pickTime(ctx, b) { save("nightEnd", it) } }
            }
            CfgSlider(vm, S.nightLight.t, "nightBrightness", 15, 10, 40, C.Red, unit = { "$it%" }, snap = { Math.round(it) })
            SectionLabel(S.inTheDark.t)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val nm = cfg.optString("nightMode", "red")
                Chip(S.cockpitNight.t, nm == "red", C.Red) { save("nightMode", "red") }
                Chip(S.turnsOff.t, nm == "off", C.Red) { save("nightMode", "off") }
                Chip(S.normal.t, nm == "none") { save("nightMode", "none") }
            }
            SwitchRow(S.nightNoFlights.t, checked = cfg.optBoolean("nightSuppressFlights", true)) { save("nightSuppressFlights", it) }
            Sep()
            SwitchRow(S.autoDim.t, checked = cfg.optBoolean("autoDim", true)) { save("autoDim", it) }
            CfgSlider(vm, S.nightThreshold.t, "nightLux", 3, 0, 1000, C.Red, curve = 3.0, unit = { "${I18n.num(it)} lux" })
            Sep()
            SectionLabel(S.timeZone.t)
            val tz = cfg.optString("tz", Fw.TZ)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Fw.ZONES.forEach { (n, z) -> Chip(n, tz == z) { save("tz", z) } }
                if (Fw.ZONES.none { it.second == tz }) Chip(tz, true) {}
            }
            SectionLabel(S.displayName.t)
            var name by remember(cfg) { mutableStateOf(cfg.optString("name", "LEO-01")) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(name, { name = it.take(24) }, "LEO-01", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn(S.save.t.uppercase()) { if (name.isNotBlank()) save("name", name.trim(), S.saved.now()) }
            }
        }

        // ------------------------------------------------- rotazione
        Section(S.rotationTitle.t) {
            val views = cfg.optString("views", Fw.VIEWS).ifBlank { Fw.VIEWS }.split(",").map { it.trim() }.filter { it.isNotBlank() }
            SwitchRow(S.autoRotation.t, checked = cfg.optBoolean("autoCycle", true)) { vm.cmd("auto", "on" to it); save("autoCycle", it) }
            CfgSlider(vm, S.dwell.t, "dwell", 12, 4, 600, curve = 2.5)
            ALL_VIEWS.forEach { id ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(id in views, { on ->
                        val n = if (on) views + id else views - id
                        // mantiene l'ordine della lista completa
                        val ordered = ALL_VIEWS.filter { it in n }
                        save("views", ordered.joinToString(","))
                    }, colors = CheckboxDefaults.colors(checkedColor = C.Cyan))
                    Text(viewName(id), color = C.Text, fontSize = 14.sp)
                }
            }
        }

        ScheduleSection(vm)

        Section(S.arcadeTitle.t) {
            CfgSlider(vm, S.arcadeIdle.t, "arcadeIdleTimeoutSec", 45, 15, 180)
        }

        Section(S.displaySensors.t) {
            SwitchRow(S.autoRotate.t, checked = cfg.optBoolean("autoRotate", true)) { save("autoRotate", it) }
            SwitchRow(S.rotateNow.t, checked = cfg.optBoolean("rotate180")) { save("rotate180", it) }
            SwitchRow(S.tapCase.t, checked = cfg.optBoolean("tap", true)) { save("tap", it) }
            Text(S.buttonsHelp.t, color = C.Sub, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
        }

        Section(S.airportsTitle.t) {
            ListField(S.metarCodes.t, "metarIds", cfg.optString("metarIds", "ESSA,ESSB"), "ESSA, ESSB", vm)
            MonoText(S.fidsBoard.t, C.Sub, 11, modifier = Modifier.padding(top = 8.dp))
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ARN", "BMA", "GOT", "MMX").forEach { a -> Chip(a, cfg.optString("fidsAirport", "ARN") == a) { save("fidsAirport", a) } }
            }
            var key by remember { mutableStateOf("") }
            LinkPill(S.openSwedavia.t) { uri.openUri("https://apideveloper.swedavia.se/") }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(key, { key = it.trim() }, if (hasSwedaviaKey(cfg)) S.keySaved.t + " ✓" else "Subscription key", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn(S.save.t.uppercase()) { if (key.isNotBlank()) { vm.saveConfig(JSONObject().put("swedaviaKey", key).put("hasSwedaviaKey", true), S.keySaved.now()); key = "" } }
            }
        }

        CloudSection(vm)

        // ---------------------------------------------------- sistema
        Section(S.system.t) {
            val linked = conn == Conn.ONLINE || conn == Conn.CLOUD
            MonoText(S.fwVersion.t.format(if (linked) st.fw.ifBlank { "…" } else S.offline.t), C.Sub, 11)
            MonoText(S.appVersion.t.format("${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"), C.Sub, 11)
            if (st.freeHeap > 0) MonoText(S.freeMemory.t.format(I18n.num(st.freeHeap / 1024), I18n.num(st.minFreeHeap / 1024)), C.Sub, 11)
            if (st.resetReason.isNotBlank()) MonoText(S.lastRestart.t.format(resetName(st.resetReason)), C.Sub, 11)
            if (conn == Conn.ONLINE && st.rssi != 0) MonoText("Wi-Fi: ${st.rssi} dBm", C.Sub, 11)
            LinkPill(S.openReleases.t) { uri.openUri("https://github.com/123Simone123/GestionaleLego/releases") }
            var busy by remember { mutableStateOf(false) }
            val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { u ->
                if (u != null) {
                    busy = true
                    scope.launch {
                        val bytes = ctx.contentResolver.openInputStream(u)?.use { it.readBytes() }
                        vm.toast.value = if (bytes == null || bytes.size < 100_000) S.invalidFile.now() else vm.uploadFirmware(bytes)
                        busy = false
                    }
                }
            }
            val online = conn == Conn.ONLINE
            BigBtn(if (busy) S.uploading.t.uppercase() else S.uploadFw.t.uppercase(), enabled = !busy && online) { pick.launch(arrayOf("*/*")) }
            Spacer(Modifier.height(8.dp))
            var ask by remember { mutableStateOf(false) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallBtn(S.reboot.t.uppercase(), C.Amber, enabled = online) { vm.cmd("reboot") }
                SmallBtn(S.wifiSetupMode.t.uppercase(), C.Red, enabled = online) { vm.cmd("setup") }
                SmallBtn(S.resetDefaults.t.uppercase(), C.Red, enabled = online) { ask = true }
            }
            if (ask) AlertDialog(
                onDismissRequest = { ask = false },
                confirmButton = { TextButton({ ask = false; vm.resetDefaults() }) { Text(S.resetDefaults.t, color = C.Red) } },
                dismissButton = { TextButton({ ask = false }) { Text(S.cancel.t) } },
                title = { Text(S.resetAsk.t, fontSize = 16.sp) },
                containerColor = C.Card,
            )
        }
    }
}

@Composable
private fun resetName(r: String) = when (r) {
    "power_on" -> S.rstPower.t
    "software" -> S.rstSoftware.t
    "watchdog" -> S.rstWatchdog.t
    "panic" -> S.rstPanic.t
    "brownout" -> S.rstBrownout.t
    else -> S.rstOther.t
}

@Composable
private fun ListField(label: String, key: String, value: String, ph: String, vm: BoardVm, lines: Int = 1) {
    // a schermo sempre "AAA, BBB"; al display si manda compatto e il firmware accetta entrambe le forme
    fun tokens(s: String) = s.split(",", "\n").map { it.trim() }.filter { it.isNotBlank() }
    fun pretty(s: String) = tokens(s).joinToString(", ")
    var v by remember(value) { mutableStateOf(pretty(value)) }
    MonoText(label, C.Sub, 11, modifier = Modifier.padding(top = 8.dp))
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Field(v, { v = it.uppercase().replace("\n", "") }, ph, Modifier.weight(1f), singleLine = lines == 1, maxLines = lines)
        Spacer(Modifier.width(8.dp))
        SmallBtn(S.save.t.uppercase()) {
            // numeri volo commerciali e codici IATA vengono convertiti in ICAO (SK1420 -> SAS1420, SK -> SAS)
            val clean = when (key) {
                "favFlights" -> FlightCodes.flightList(v)
                "favAirlines" -> FlightCodes.airlineList(v)
                else -> tokens(v).joinToString(",") { it.replace(" ", "") }
            }
            v = pretty(clean)
            vm.saveConfig(JSONObject().put(key, clean), S.saved.now())
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleSection(vm: BoardVm) {
    val DAYS = S.daysLetters.t.split(",")
    val cfg by vm.config.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val arr = cfg.optJSONArray("schedule") ?: JSONArray()
    var days by remember { mutableStateOf(setOf(1, 2, 3, 4, 5)) }
    var start by remember { mutableStateOf("07:00") }
    var end by remember { mutableStateOf("08:30") }
    var mode by remember { mutableStateOf("views") }
    var views by remember { mutableStateOf(setOf("sl", "clock")) }

    Section(S.scheduleTitle.t) {
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val d = o.optString("d").map { c -> DAYS.getOrNull(c.digitToInt() - 1) ?: "?" }.joinToString("")
            val v = o.optString("v").let { if (it == "night") S.cockpitNight.t else if (it == "off") S.off.t else it }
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
        MonoText(S.newSlot.t.uppercase(), C.Sub, 10)
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DAYS.forEachIndexed { i, l -> Chip(l, (i + 1) in days) { days = if ((i + 1) in days) days - (i + 1) else days + (i + 1) } }
        }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(S.from.t + " $start", true) { pickTime(ctx, start) { start = it } }
            Chip(S.to.t + " $end", true) { pickTime(ctx, end) { end = it } }
        }
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip(S.views.t, mode == "views") { mode = "views" }
            Chip(S.cockpitNight.t, mode == "night", C.Red) { mode = "night" }
            Chip(S.off.t, mode == "off", C.Red) { mode = "off" }
        }
        if (mode == "views") Column(Modifier.padding(top = 4.dp)) {
            ALL_VIEWS.chunked(2).forEach { row ->
                Row {
                    row.forEach { id ->
                        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(id in views, { views = if (it) views + id else views - id }, colors = CheckboxDefaults.colors(checkedColor = C.Cyan))
                            Text(viewName(id), color = C.Text, fontSize = 12.sp, maxLines = 2, lineHeight = 14.sp)
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        BigBtn(S.addSlot.t.uppercase(), enabled = days.isNotEmpty() && (mode != "views" || views.isNotEmpty())) {
            val v = if (mode == "views") ALL_VIEWS.filter { it in views }.joinToString(",") else mode
            val slot = JSONObject().put("d", days.sorted().joinToString("")).put("s", start).put("e", end).put("v", v)
            vm.saveConfig(JSONObject().put("schedule", JSONArray(arr.toString()).put(slot)), S.slotAdded.now())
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
        Section(S.alreadyOnWifi.t, open = true) {
            Spacer(Modifier.height(8.dp))
            BigBtn(if (disc) S.searching.t.uppercase() else S.searchAuto.t.uppercase(), enabled = !disc) { vm.discover() }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(host, { host = it }, S.orIp.t, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn(S.connectShort.t.uppercase(), filled = true) { vm.setHost(host) }
            }
            if (conn == Conn.ONLINE) MonoText("● " + S.connected.t, C.Green, 12, FontWeight.Bold, Modifier.padding(top = 6.dp))
        }

        Section(S.newDisplay.t, open = true) {
            Text(S.newDisplaySteps.t, color = C.Sub, fontSize = 13.sp, lineHeight = 19.sp)
            TextButton({ ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }) { Text(S.openWifiSettings.t, color = C.Cyan) }
            Field(ssid, { ssid = it }, S.ssidHint.t, Modifier.fillMaxWidth(), mono = false)
            Spacer(Modifier.height(6.dp))
            Field(pass, { pass = it }, S.wifiPassword.t, Modifier.fillMaxWidth(), mono = false)
            SwitchRow(S.sendLocation.t, "", sendLoc) {
                sendLoc = it
                if (it && ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED)
                    perm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            }
            Spacer(Modifier.height(6.dp))
            BigBtn(if (busy) S.sending.t.uppercase() else S.sendToDisplay.t.uppercase(), enabled = ssid.isNotBlank() && !busy) {
                busy = true
                scope.launch {
                    val loc = if (sendLoc) PhoneLocation.get(ctx) else null
                    result = vm.provision(ssid, pass, loc?.latitude, loc?.longitude)
                    busy = false
                    vm.toast.value = if (result == "ok") S.provisionDone.now() else result
                }
            }
            if (result == "ok") Text("✓ " + S.credsSent.t, color = C.Green, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/** Cloud MQTT (EMQX): comandi al display anche fuori casa. */
@Composable
private fun CloudSection(vm: BoardVm) {
    val cc by vm.cloudCfg.collectAsStateWithLifecycle()
    val conn by vm.conn.collectAsStateWithLifecycle()
    val link by vm.cloudLink.collectAsStateWithLifecycle()
    val cfg by vm.config.collectAsStateWithLifecycle()
    val uri = LocalUriHandler.current
    var on by remember(cc) { mutableStateOf(cc.on) }
    var host by remember(cc) { mutableStateOf(cc.host) }
    var port by remember(cc) { mutableStateOf(cc.port.toString()) }
    var user by remember(cc) { mutableStateOf(cc.user) }
    var pass by remember(cc) { mutableStateOf(cc.pass) }
    var base by remember(cc) { mutableStateOf(cc.base) }

    Section(S.cloudTitle.t, badge = { if (conn == Conn.CLOUD) Badge("CLOUD", C.Violet) }) {
        val status = when {
            conn == Conn.CLOUD -> "● " + S.cloudActive.t
            link -> "● " + S.cloudBrokerOnly.t
            cc.usable && vm.cloudError().isNotBlank() -> "● " + S.cloudError.t + ": " + vm.cloudError()
            else -> "● " + S.cloudOff.t
        }
        MonoText(status, if (conn == Conn.CLOUD) C.Green else if (link) C.Amber else C.Sub, 11, maxLines = 3, modifier = Modifier.padding(top = 6.dp))
        if (cfg.optBoolean("mqttConnected")) MonoText("● " + S.cloudBoardOk.t, C.Green, 11, maxLines = 2)
        LinkPill(S.openEmqx.t) { uri.openUri("https://www.emqx.com/en/cloud/serverless-mqtt") }
        SwitchRow(S.cloudEnable.t, "", on) { on = it }
        Field(host, { host = it.trim() }, "xxxxxx.ala.eu-central-1.emqxsl.com", Modifier.fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(port, { port = it.filter { c -> c.isDigit() }.take(5) }, "8883", Modifier.width(100.dp))
            Spacer(Modifier.width(8.dp))
            Field(user, { user = it.trim() }, S.cloudUser.t, Modifier.weight(1f))
        }
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            pass, { pass = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(S.cloudPass.t, color = C.Sub, fontSize = 13.sp) },
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = C.Cyan, unfocusedBorderColor = C.Border, focusedContainerColor = C.Bg, unfocusedContainerColor = C.Bg),
        )
        Spacer(Modifier.height(6.dp))
        MonoText(S.cloudTopic.t, C.Sub, 10)
        Field(base, { base = it.trim() }, "leo01/…", Modifier.fillMaxWidth())
        Spacer(Modifier.height(10.dp))
        val c = CloudCfg(on, host, port.toIntOrNull() ?: 8883, user, pass, base)
        BigBtn(S.cloudSave.t.uppercase(), enabled = !on || (host.isNotBlank() && base.isNotBlank())) {
            vm.saveCloud(c, sendToBoard = conn == Conn.ONLINE || conn == Conn.CLOUD)
        }
        if (conn != Conn.ONLINE) Text(S.cloudNeedHome.t, color = C.Sub, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
    }
}
