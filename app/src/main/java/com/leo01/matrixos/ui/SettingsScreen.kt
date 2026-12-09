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
import com.leo01.matrixos.data.CloudCfg
import com.leo01.matrixos.data.FlightCodes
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

val ALL_VIEWS = listOf("radar", "map", "watch", "fids", "metar", "clock", "sl", "spotify", "countdown", "ticker", "stats", "ambient", "pixel")
/** Viste di default del firmware, usate finché il display non ha mai mandato la sua configurazione. */
const val DEFAULT_VIEWS = "radar,map,metar,clock,sl,spotify"

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Panel {
        Text(title, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(4.dp))
        content()
    }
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
        // ---------------------------------------------------- lingua
        Section(S.language.t) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Lang.entries.forEach { l -> Chip(l.label, I18n.lang.value == l) { I18n.set(ctx, l) } }
            }
        }

        // ------------------------------------------------ connessione
        Section(S.connection.t) {
            var host by remember { mutableStateOf(vm.host.value) }
            MonoText(
                when (conn) {
                    Conn.ONLINE -> "● ONLINE · fw ${st.fw} · ${st.ip} · ${st.rssi} dBm"
                    Conn.CLOUD -> "● CLOUD · fw ${st.fw}"
                    else -> "● OFFLINE · " + S.previewLabel.t.uppercase()
                },
                if (conn == Conn.ONLINE || conn == Conn.CLOUD) C.Green else C.Amber, 11, maxLines = 2,
            )
            if (st.lux >= 0) MonoText(S.roomLight.t.format(st.lux), C.Sub, 11)
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(host, { host = it }, S.ipHint.t, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn("OK", filled = true) { vm.setHost(host) }
            }
            val disc by vm.discovering.collectAsStateWithLifecycle()
            TextButton({ vm.discover() }) { Text(if (disc) S.searching.t else S.searchNetwork.t, color = C.Cyan) }
        }

        CloudSection(vm)

        // ------------------------------------------------- rotazione
        Section(S.rotationTitle.t) {
            val views = cfg.optString("views", DEFAULT_VIEWS).ifBlank { DEFAULT_VIEWS }.split(",").map { it.trim() }.filter { it.isNotBlank() }
            SwitchRow(S.autoRotation.t, S.autoRotationSub.t, cfg.optBoolean("autoCycle", true)) { vm.cmd("auto", "on" to it); save("autoCycle", it) }
            var dwell by remember(cfg) { mutableFloatStateOf(cfg.optInt("dwell", 12).toFloat()) }
            MonoText(S.dwell.t.format(dwell.toInt()), C.Sub, 11)
            NeonSlider(dwell, 4f..60f, onChange = { dwell = it }, onDone = { save("dwell", dwell.toInt()) })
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

        // ---------------------------------------------------- display
        Section(S.displaySensors.t) {
            SwitchRow("Auto-dimming", S.autoDimSub.t, cfg.optBoolean("autoDim", true)) { save("autoDim", it) }
            var lux by remember(cfg) { mutableFloatStateOf(cfg.optInt("nightLux", 3).toFloat()) }
            MonoText(S.nightThreshold.t.format(lux.toInt()), C.Sub, 11)
            NeonSlider(lux, 0f..50f, onChange = { lux = it }, onDone = { save("nightLux", lux.toInt()) }, color = C.Red)
            MonoText(S.inTheDark.t, C.Sub, 11)
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val nm = cfg.optString("nightMode", "red")
                Chip(S.dimRed.t, nm == "red", C.Red) { save("nightMode", "red") }
                Chip(S.turnsOff.t, nm == "off", C.Red) { save("nightMode", "off") }
                Chip(S.normal.t, nm == "none") { save("nightMode", "none") }
            }
            Sep()
            SwitchRow(S.autoRotate.t, S.autoRotateSub.t, cfg.optBoolean("autoRotate", true)) { save("autoRotate", it) }
            SwitchRow(S.rotateNow.t, "", cfg.optBoolean("rotate180")) { save("rotate180", it) }
            SwitchRow(S.tapCase.t, S.tapCaseSub.t, cfg.optBoolean("tap", true)) { save("tap", it) }
            Text(S.buttonsHelp.t, color = C.Sub, fontSize = 11.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 6.dp))
        }

        // ------------------------------------------------------ avvisi
        Section(S.alertsTitle.t) {
            Text(S.alertsSub.t, color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp)
            var topic by remember(cfg) { mutableStateOf(cfg.optString("ntfyTopic")) }
            Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(topic, { topic = it.filter { c -> c.isLetterOrDigit() || c == '-' || c == '_' } }, S.ntfyHint.t, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn(S.save.t.uppercase()) { save("ntfyTopic", topic, S.saved.now()) }
            }
            SwitchRow(S.alertEmergency.t, checked = cfg.optBoolean("alertEmergency", true)) { save("alertEmergency", it) }
            SwitchRow(S.alertRare.t, checked = cfg.optBoolean("alertRare", true)) { save("alertRare", it) }
            SwitchRow(S.alertFav.t, checked = cfg.optBoolean("alertFav", true)) { save("alertFav", it) }
            ListField(S.favFlights.t, "favFlights", cfg.optString("favFlights"), "SK1420, SAS1420, DY4312", vm)
            ListField(S.favAirlines.t, "favAirlines", cfg.optString("favAirlines"), "SK, DY, AY / SAS, NOZ", vm)
            ListField(S.rareTypes.t, "rareTypes", cfg.optString("rareTypes"), "A359, B77W, A388", vm)
        }

        // ---------------------------------------------------- aeroporti
        Section(S.airportsTitle.t) {
            ListField(S.metarCodes.t, "metarIds", cfg.optString("metarIds", "ESSA,ESSB"), "ESSA,ESSB", vm)
            MonoText(S.fidsBoard.t, C.Sub, 11, modifier = Modifier.padding(top = 8.dp))
            FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("ARN", "BMA", "GOT", "MMX").forEach { a -> Chip(a, cfg.optString("fidsAirport", "ARN") == a) { save("fidsAirport", a) } }
            }
            var key by remember { mutableStateOf("") }
            Text(S.swedaviaHelp.t, color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 8.dp))
            TextButton({ uri.openUri("https://apideveloper.swedavia.se/") }) { Text(S.openSwedavia.t, color = C.Cyan) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(key, { key = it.trim() }, if (cfg.optBoolean("hasSwedaviaKey")) S.keySaved.t + " ✓" else "Subscription key", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn(S.save.t.uppercase()) { if (key.isNotBlank()) { vm.saveConfig(JSONObject().put("swedaviaKey", key).put("hasSwedaviaKey", true), S.keySaved.now()); key = "" } }
            }
        }

        // ---------------------------------------------------- firmware
        Section(S.firmwareTitle.t) {
            MonoText(S.fwVersion.t.format(st.fw.ifBlank { "?" }), C.Sub, 11)
            Text(S.fwHelp.t, color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
            TextButton({ uri.openUri("https://github.com/123Simone123/GestionaleLego/releases") }) { Text(S.openReleases.t, color = C.Cyan) }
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
            BigBtn(if (busy) S.uploading.t.uppercase() else S.uploadFw.t.uppercase(), enabled = !busy && conn == Conn.ONLINE) { pick.launch(arrayOf("*/*")) }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallBtn(S.reboot.t.uppercase(), C.Amber) { vm.cmd("reboot") }
                SmallBtn(S.wifiSetupMode.t.uppercase(), C.Red) { vm.cmd("setup") }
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
        SmallBtn(S.save.t.uppercase()) {
            // numeri volo commerciali e codici IATA vengono convertiti in ICAO (SK1420 -> SAS1420, SK -> SAS)
            val clean = when (key) {
                "favFlights" -> FlightCodes.flightList(v)
                "favAirlines" -> FlightCodes.airlineList(v)
                else -> v.replace(" ", "")
            }
            v = clean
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

    fun pickTime(cur: String, set: (String) -> Unit) {
        TimePickerDialog(ctx, { _, h, m -> set("%02d:%02d".format(h, m)) }, cur.take(2).toInt(), cur.takeLast(2).toInt(), true).show()
    }

    Section(S.scheduleTitle.t) {
        Text(S.scheduleSub.t, color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp)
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
            Chip(S.from.t + " $start", true) { pickTime(start) { start = it } }
            Chip(S.to.t + " $end", true) { pickTime(end) { end = it } }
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
        Section(S.alreadyOnWifi.t) {
            Text(S.alreadyOnWifiSub.t, color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp)
            Spacer(Modifier.height(8.dp))
            BigBtn(if (disc) S.searching.t.uppercase() else S.searchAuto.t.uppercase(), enabled = !disc) { vm.discover() }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Field(host, { host = it }, S.orIp.t, Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn(S.connectShort.t.uppercase(), filled = true) { vm.setHost(host) }
            }
            if (conn == Conn.ONLINE) MonoText("● " + S.connected.t, C.Green, 12, FontWeight.Bold, Modifier.padding(top = 6.dp))
        }

        Section(S.newDisplay.t) {
            Text(S.newDisplaySteps.t, color = C.Sub, fontSize = 13.sp, lineHeight = 19.sp)
            TextButton({ ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) }) { Text(S.openWifiSettings.t, color = C.Cyan) }
            Field(ssid, { ssid = it }, S.ssidHint.t, Modifier.fillMaxWidth(), mono = false)
            Spacer(Modifier.height(6.dp))
            Field(pass, { pass = it }, S.wifiPassword.t, Modifier.fillMaxWidth(), mono = false)
            SwitchRow(S.sendLocation.t, S.sendLocationSub.t, sendLoc) {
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

    Section(S.cloudTitle.t) {
        Text(S.cloudSub.t, color = C.Sub, fontSize = 12.sp, lineHeight = 16.sp)
        val status = when {
            conn == Conn.CLOUD -> "● " + S.cloudActive.t
            link -> "● " + S.cloudBrokerOnly.t
            cc.usable && vm.cloudError().isNotBlank() -> "● " + S.cloudError.t + ": " + vm.cloudError()
            else -> "● " + S.cloudOff.t
        }
        MonoText(status, if (conn == Conn.CLOUD) C.Green else if (link) C.Amber else C.Sub, 11, maxLines = 3, modifier = Modifier.padding(top = 6.dp))
        if (cfg.optBoolean("mqttConnected")) MonoText("● " + S.cloudBoardOk.t, C.Green, 11, maxLines = 2)
        TextButton({ uri.openUri("https://www.emqx.com/en/cloud/serverless-mqtt") }) { Text(S.openEmqx.t, color = C.Cyan) }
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
