package com.leo01.matrixos.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leo01.matrixos.data.Airlines
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.Flight
import com.leo01.matrixos.data.FlightCodes
import com.leo01.matrixos.data.Fw
import com.leo01.matrixos.data.PhoneLocation
import com.leo01.matrixos.i18n.I18n
import com.leo01.matrixos.i18n.S
import kotlinx.coroutines.launch
import org.json.JSONObject
import kotlin.math.cos
import kotlin.math.sin

private fun altColor(f: Flight) = when {
    f.ground -> C.Sub
    f.alt < 5000 -> C.Green
    f.alt < 15000 -> C.Cyan
    else -> C.Amber
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RadarTab(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val cfg by vm.config.collectAsStateWithLifecycle()
    val shown = st.shown

    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Panel(Modifier.weight(1f), color = C.Card2) {
            MonoText("✈ " + S.skyToday.t.uppercase(), C.Amber, 11, FontWeight.Bold)
            MonoText(S.nFlights.t.format(I18n.num(st.statCount)), C.Text, 16, FontWeight.Bold)
            MonoText(if (st.statTop.isNotBlank()) "top ${Airlines.name(st.statTop)} ×${st.statTopN}" else S.waiting.t, C.Sub, 10)
        }
        Panel(Modifier.weight(1f), color = C.Card2) {
            MonoText("↓ " + S.lowest.t.uppercase(), C.Green, 11, FontWeight.Bold)
            MonoText(st.statLow.ifBlank { "—" }, C.Text, 16, FontWeight.Bold)
            MonoText(if (st.statLowAlt > 0) "${I18n.num(st.statLowAlt)} ft" else "", C.Sub, 10)
        }
    }

    FeatureCard(
        S.radarTitle.t,
        "${st.place.ifBlank { cfg.optString("place", Fw.PLACE) }} · " + S.kmRadius.t.format(st.radius),
        onAir = shown == "radar" && st.focus.isBlank(), live = true,
        onProject = { vm.cmd("restore"); vm.cmd("view", "v" to "radar") },
    ) {
        Row(Modifier.padding(top = 6.dp)) {
            Badge(S.nActive.t.format(st.flights.size).uppercase(), C.Green)
            Spacer(Modifier.width(6.dp))
            if (!st.net && st.err.isNotBlank()) Badge(st.err, C.Red)
        }
        Spacer(Modifier.height(8.dp))
        if (st.flights.isEmpty()) Text(S.noPlanes.t, color = C.Sub, fontSize = 12.sp)
        st.flights.take(15).forEach { f ->
            FlightRow(f, onAir = shown == "radar" && st.focus == f.hex) { vm.cmd("focus", "hex" to f.hex) }
        }
    }

    FeatureCard(
        S.mapTitle.t, "",
        onAir = shown == "map", onProject = { vm.cmd("view", "v" to "map") },
    ) {
        RadarScope(st.flights, st.radius, Modifier.padding(top = 10.dp).fillMaxWidth().height(170.dp))
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            MonoText("● <${I18n.num(5000)} ft", C.Green, 10); MonoText("● 5–${I18n.num(15000)}", C.Cyan, 10); MonoText("● >${I18n.num(15000)}", C.Amber, 10)
        }
    }

    WatchCard(vm)

    FeatureCard(
        S.fidsTitle.t.format(st.fidsAirport), "",
        onAir = shown == "fids", onProject = { vm.cmd("view", "v" to "fids") },
    ) {
        Spacer(Modifier.height(8.dp))
        if (st.fids.isEmpty()) Text(
            if (!hasSwedaviaKey(cfg)) S.fidsNeedKey.t
            // appena salvata la chiave il pannello può mandare ancora per qualche secondo il vecchio avviso
            else st.fidsErr.takeUnless { it.startsWith("SWEDAVIA KEY") }.orEmpty().ifBlank { S.noData.t },
            color = C.Sub, fontSize = 12.sp,
        )
        st.fids.take(6).forEach { r ->
            val sc = when {
                r.st.contains("DELAY") || r.st.contains("CANC") -> C.Red
                r.st.contains("BOARD") || r.st.contains("GATE") -> C.Amber
                else -> C.Green
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                MonoText(r.fl, C.Amber, 12, modifier = Modifier.width(72.dp))
                MonoText(r.dest, C.Text, 12, modifier = Modifier.weight(1f))
                MonoText(r.time, C.Cyan, 12, modifier = Modifier.width(48.dp))
                MonoText(r.st, sc, 11, modifier = Modifier.width(92.dp))
            }
        }
    }

    val m = st.metar.firstOrNull()
    FeatureCard(
        S.metarTitle.t, st.metar.joinToString(" · ") { it.id }.ifBlank { "ESSA · ESSB" },
        onAir = shown == "metar", onProject = { vm.cmd("view", "v" to "metar") },
    ) {
        st.metar.forEach { x ->
            val cc = when (x.cat) { "VFR" -> C.Green; "MVFR" -> Color(0xFF4F8BFF); "IFR" -> C.Red; "LIFR" -> Color(0xFFFF4FFF); else -> C.Sub }
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                MonoText(x.id, C.Text, 13, FontWeight.Bold)
                Spacer(Modifier.width(8.dp))
                Badge(x.cat.ifBlank { "?" }, cc)
                Spacer(Modifier.width(8.dp))
                val wind = if (x.wdir < 0) "VRB" else "%03d".format(x.wdir)
                MonoText("WIND $wind/${x.wspd}KT" + (if (x.wgst > 0) " G${x.wgst}" else "") + " · Q${x.qnh} · ${x.temp}°", C.Sub, 11)
            }
            MonoText(x.raw, C.Sub.copy(alpha = 0.7f), 10, maxLines = 3, modifier = Modifier.padding(top = 2.dp))
        }
        if (m == null) MonoText(S.metarWaiting.t, C.Sub, 12, modifier = Modifier.padding(top = 6.dp))
    }

    FeatureCard(
        S.statsTitle.t, "",
        onAir = shown == "stats", onProject = { vm.cmd("view", "v" to "stats") },
    ) {
        Spacer(Modifier.height(6.dp))
        StatLine(S.statPasses.t, I18n.num(st.statCount))
        StatLine(S.statTopAirline.t, if (st.statTop.isBlank()) "—" else "${Airlines.name(st.statTop)} (${st.statTopN})")
        StatLine(S.statLowest.t, if (st.statLow.isBlank()) "—" else "${st.statLow} · ${I18n.num(st.statLowAlt)} ft")
        StatLine(S.statClosest.t, if (st.statClose.isBlank()) "—" else "${st.statClose} · %.1f km".format(st.statCloseKm))
    }

}

@Composable
private fun StatLine(k: String, v: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(k, color = C.Sub, fontSize = 13.sp, modifier = Modifier.weight(1f))
        MonoText(v, C.Text, 13)
    }
}

@Composable
private fun FlightRow(f: Flight, onAir: Boolean, onProject: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp))
            .background(if (onAir) airColor().copy(alpha = 0.06f) else C.Card2).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)).background(Color(f.color)),
            contentAlignment = Alignment.Center,
        ) { MonoText(Airlines.name(f.op, "·").take(1), if (f.color == 0xFFFFFFFF.toInt()) Color(0xFF0B1560) else Color.White, 15, FontWeight.Bold) }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoText(f.fl.ifBlank { f.reg }, C.Text, 13, FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                MonoText(f.type, C.Amber, 11)
                if (f.sq == "7700" || f.sq == "7600" || f.sq == "7500") { Spacer(Modifier.width(6.dp)); Badge("SQ ${f.sq}", C.Red) }
            }
            val route = if (f.from.isNotBlank()) "${f.from} → ${f.to}" else f.reg
            MonoText("${Airlines.name(f.op, S.privateFlight.t)} · $route", C.Sub, 11)
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoText(if (f.ground) "GND" else "${I18n.num(f.alt)} ft", altColor(f), 11)
                if (f.vr > 300) Icon(Icons.Default.ArrowUpward, null, tint = C.Green, modifier = Modifier.size(12.dp))
                if (f.vr < -300) Icon(Icons.Default.ArrowDownward, null, tint = C.Red, modifier = Modifier.size(12.dp))
                MonoText(" · ${f.gs} kt · ${f.brg}", C.Sub, 11)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            MonoText("%.1f".format(f.dist), C.Cyan, 13, FontWeight.Bold)
            MonoText("km", C.Sub, 10)
            Spacer(Modifier.height(4.dp))
            ProjectOrAir(onAir, onProject)
        }
    }
}

@Composable
private fun RadarScope(flights: List<Flight>, radius: Int, modifier: Modifier) {
    Canvas(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF05070B))) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = size.height / 2 - 8
        listOf(1f, 0.66f, 0.33f).forEach { drawCircle(C.Green.copy(alpha = 0.25f), r * it, c, style = Stroke(1.5f)) }
        drawLine(C.Green.copy(alpha = 0.15f), Offset(c.x - r, c.y), Offset(c.x + r, c.y))
        drawLine(C.Green.copy(alpha = 0.15f), Offset(c.x, c.y - r), Offset(c.x, c.y + r))
        drawCircle(C.Red, 4f, Offset(c.x, c.y - r))
        drawCircle(Color.White, 4f, c)
        flights.forEach { f ->
            val br = Math.toRadians(brgDeg(f.brg).toDouble())
            val d = (f.dist / radius).coerceAtMost(1.0) * r
            val p = Offset((c.x + d * sin(br)).toFloat(), (c.y - d * cos(br)).toFloat())
            val tr = Math.toRadians(f.trk.toDouble())
            val col = altColor(f)
            drawLine(col.copy(alpha = 0.6f), p, Offset((p.x + 16 * sin(tr)).toFloat(), (p.y - 16 * cos(tr)).toFloat()), strokeWidth = 2f)
            drawCircle(col, 5f, p)
        }
    }
}

// la mappa usa la direzione cardinale (precisione 45°) restituita dal display
private fun brgDeg(c: String) = when (c) { "N" -> 0; "NE" -> 45; "E" -> 90; "SE" -> 135; "S" -> 180; "SW" -> 225; "W" -> 270; "NW" -> 315; else -> 0 }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WatchCard(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val cfg by vm.config.collectAsStateWithLifecycle()
    var cs by remember { mutableStateOf("") }
    val w = st.watch
    FeatureCard(
        S.watchTitle.t, "",
        onAir = st.shown == "watch", onProject = if (w?.on == true) ({ vm.cmd("view", "v" to "watch") }) else null,
    ) {
        Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(cs, { cs = it.uppercase().take(9) }, S.callsignHint.t, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SmallBtn("PIN", C.Amber, filled = true) {
                if (cs.isNotBlank()) {
                    val icao = FlightCodes.flight(cs)
                    vm.cmd("watch", "cs" to icao)
                    if (icao != cs.trim().uppercase()) vm.toast.value = FlightCodes.label(cs)
                    cs = ""
                }
            }
        }
        val favs = cfg.optString("favFlights").split(",").map { it.trim() }.filter { it.isNotBlank() }
        if (favs.isNotEmpty()) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            favs.take(4).forEach { f -> Chip(f, w?.cs == FlightCodes.flight(f), C.Amber) { vm.cmd("watch", "cs" to FlightCodes.flight(f)) } }
        }
        if (w?.on == true) {
            Column(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Card2).padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoText(w.fl.ifBlank { w.cs }, C.Text, 14, FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    MonoText("${w.from} → ${w.to}", C.Cyan, 12, modifier = Modifier.weight(1f))
                    SmallBtn("UNPIN", C.Red) { vm.cmd("unwatch") }
                }
                LinearProgressIndicator(
                    progress = { (w.pct.coerceAtLeast(0)) / 100f },
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp).height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = C.Cyan, trackColor = C.Bg,
                )
                MonoText(
                    listOfNotNull(
                        w.status,
                        if (w.pct >= 0) "${w.pct}%" else null,
                        if (w.found) "${I18n.num(w.alt)} ft · ${w.gs} kt" else null,
                        if (w.rem >= 0) "${I18n.num(w.rem)} km" else null,
                        if (w.eta.isNotBlank()) "ETA ${w.eta}" else null,
                    ).joinToString(" · "),
                    C.Green, 11, maxLines = 2,
                )
            }
        }
    }
}

/** Chiave Swedavia presente: lo dice il display (hasSwedaviaKey) oppure la copia locale appena salvata. */
internal fun hasSwedaviaKey(cfg: org.json.JSONObject) = cfg.optBoolean("hasSwedaviaKey") || cfg.optString("swedaviaKey").isNotBlank()

/** Zona, quota, scelta dell'aereo e posizione: vive nelle Impostazioni. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun RadarSettings(vm: BoardVm) {
    val cfg by vm.config.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var radius by remember(cfg) { mutableFloatStateOf(cfg.optInt("radiusKm", 25).toFloat()) }
    var alt by remember(cfg) { mutableStateOf(cfg.optInt("altMin", 0).toFloat()..cfg.optInt("altMax", Fw.ALT_MAX).toFloat()) }
    var place by remember(cfg) { mutableStateOf(cfg.optString("place", Fw.PLACE)) }
    val prio = cfg.optString("priority", "nearest")

    suspend fun useLocation() {
        val l = PhoneLocation.get(ctx)
        if (l == null) { vm.toast.value = S.noLocation.now(); return }
        vm.cmd("loc", "lat" to l.latitude, "lon" to l.longitude)
        vm.saveConfig(JSONObject().put("lat", l.latitude).put("lon", l.longitude), S.locationSent.now())
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) scope.launch { useLocation() }
    }

    Column {
        SectionLabel(S.radiusKm.t.format(radius.toInt()))
        NeonSlider(radius, 1f..50f, onChange = { radius = it }, onDone = { vm.saveConfig(JSONObject().put("radiusKm", radius.toInt())) })
        SectionLabel(S.altitudeRange.t.format(I18n.num(alt.start.toInt()), I18n.num(alt.endInclusive.toInt())))
        NeonRangeSlider(
            alt, 0f..Fw.ALT_LIMIT.toFloat(), 500f, onChange = { alt = it },
            onDone = { vm.saveConfig(JSONObject().put("altMin", alt.start.toInt()).put("altMax", alt.endInclusive.toInt())) },
        )
        SectionLabel(S.whichPlane.t)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("nearest" to S.prioNearest, "lowest" to S.prioLowest, "cycle" to S.prioCycle, "favorites" to S.prioFavorites).forEach { (k, l) ->
                Chip(l.t, prio == k) { vm.saveConfig(JSONObject().put("priority", k)) }
            }
        }
        SectionLabel(S.homePosition.t)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(place, { place = it.uppercase().take(16) }, S.placeName.t, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SmallBtn(S.save.t.uppercase()) { vm.saveConfig(JSONObject().put("place", place), S.saved.now()) }
        }
        MonoText("%.4f, %.4f".format(cfg.optDouble("lat", Fw.LAT), cfg.optDouble("lon", Fw.LON)), C.Sub, 11, modifier = Modifier.padding(top = 6.dp))
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = {
                val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                    ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
                if (granted) scope.launch { useLocation() }
                else perm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Default.MyLocation, null, tint = C.Cyan, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text(S.useMyLocation.t, color = C.Cyan)
        }
    }
}
