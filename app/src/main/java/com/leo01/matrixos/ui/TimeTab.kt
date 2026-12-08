package com.leo01.matrixos.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.SlSites
import com.leo01.matrixos.data.SpotifyAuth
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun wxText(code: Int) = when {
    code == 0 -> "Sereno"
    code <= 2 -> "Poco nuvoloso"
    code == 3 -> "Coperto"
    code == 45 || code == 48 -> "Nebbia"
    code <= 57 -> "Pioviggine"
    code <= 67 -> "Pioggia"
    code <= 77 -> "Neve"
    code <= 82 -> "Rovesci"
    code <= 86 -> "Rovesci di neve"
    else -> "Temporale"
}

@Composable
fun TimeTab(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val shown = st.shown

    SlCard(vm)
    SpotifyCard(vm)

    FeatureCard(
        "Orologio & Meteo", if (st.wxOk) "%.0f°C (percepiti %.0f°) · %s · alba %s / tramonto %s".format(st.wxT, st.wxF, wxText(st.wxCode), st.sunrise, st.sunset) else "Ora NTP, data e icone meteo animate",
        onAir = shown == "clock", onProject = { vm.cmd("view", "v" to "clock") },
    )

    CountdownCard(vm)

    FeatureCard(
        "Pomodoro & Timer cucina", if (st.timerOn) "${st.timerLabel}: ${st.timerLeft / 60}:%02d rimasti".format(st.timerLeft % 60) else "Barra grafica e lampeggio morbido al termine",
        onAir = shown == "timer", onProject = null,
    ) {
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("🍅 25 min", false, C.Red) { vm.cmd("timer", "sec" to 1500, "label" to "POMODORO") }
            Chip("☕ 5 min", false, C.Green) { vm.cmd("timer", "sec" to 300, "label" to "PAUSA") }
            Chip("🥚 10 min", false, C.Amber) { vm.cmd("timer", "sec" to 600, "label" to "CUCINA") }
        }
        var mins by remember { mutableStateOf("") }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(mins, { mins = it.filter { c -> c.isDigit() }.take(3) }, "Minuti", Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SmallBtn("AVVIA", filled = true) { mins.toIntOrNull()?.let { vm.cmd("timer", "sec" to it * 60, "label" to "TIMER") } }
            if (st.timerOn) { Spacer(Modifier.width(6.dp)); SmallBtn("STOP", C.Red) { vm.cmd("timerstop") } }
        }
    }

    FeatureCard(
        "Ticker EUR/SEK", if (st.eurSek > 0) "1 EUR = %.3f SEK · con le statistiche del cielo".format(st.eurSek) else "Cambio in tempo reale (Frankfurter)",
        onAir = shown == "ticker", onProject = { vm.cmd("view", "v" to "ticker") },
    )
}

@Composable
private fun SlCard(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SlSites.Site>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    FeatureCard(
        "SL Public Transit — ${st.slSite}", "Pendeltåg, tunnelbana, tvärbana e bus in tempo reale",
        onAir = st.shown == "sl", onProject = { vm.cmd("view", "v" to "sl") },
    ) {
        Spacer(Modifier.height(8.dp))
        if (st.sl.isEmpty()) MonoText(st.slErr.ifBlank { "Nessuna partenza" }, C.Sub, 12)
        st.sl.take(6).forEach { r ->
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(38.dp).clip(RoundedCornerShape(4.dp)).background(Color(r.color)).padding(vertical = 2.dp), contentAlignment = Alignment.Center) {
                    MonoText(r.line, Color.White, 11, FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                Text(r.dest, color = C.Text, fontSize = 13.sp, modifier = Modifier.weight(1f), maxLines = 1)
                MonoText(r.disp, C.Amber, 12, FontWeight.Bold)
            }
        }
        SectionLabel("Cambia fermata")
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(q, { q = it }, "Cerca stazione (es. Sundbyberg)", Modifier.weight(1f), mono = false)
            Spacer(Modifier.width(8.dp))
            SmallBtn(if (searching) "…" else "CERCA") {
                searching = true
                scope.launch {
                    results = try { SlSites.search(q) } catch (e: Exception) { vm.toast.value = "Ricerca SL non riuscita"; emptyList() }
                    searching = false
                }
            }
        }
        results.forEach { s ->
            Text(
                s.name, color = C.Cyan, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().clickable {
                    vm.saveConfig(JSONObject().put("slSiteId", s.id).put("slSiteName", s.name), "Fermata: ${s.name}")
                    results = emptyList(); q = ""
                }.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SpotifyCard(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val cfg by vm.config.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var clientId by remember(cfg) { mutableStateOf(cfg.optString("spClientId")) }
    var showSetup by remember { mutableStateOf(false) }
    val linked = cfg.optBoolean("spotifyLinked") || st.spCfg

    FeatureCard(
        "Spotify Now Playing", "Copertina in pixel-art 32×32, titolo scorrevole, equalizzatore e avanzamento",
        onAir = st.shown == "spotify", onProject = { vm.cmd("view", "v" to "spotify") }, live = st.spPlay,
    ) {
        if (st.spOn) {
            Row(Modifier.padding(top = 10.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Card2).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(st.spImg, null, Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(st.spTitle, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                    Text(st.spArtist, color = C.Pink, fontSize = 12.sp, maxLines = 1)
                    if (st.spDur > 0) LinearProgressIndicator(
                        progress = { (st.spProg.toFloat() / st.spDur).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp).height(3.dp), color = C.Green, trackColor = C.Bg,
                    )
                }
            }
            Row(Modifier.padding(top = 8.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                IconButton({ vm.cmd("sp", "a" to "prev") }) { Icon(Icons.Default.SkipPrevious, null, tint = C.Text) }
                FilledIconButton(
                    { vm.cmd("sp", "a" to if (st.spPlay) "pause" else "play") },
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = C.Green),
                ) { Icon(if (st.spPlay) Icons.Default.Pause else Icons.Default.PlayArrow, null, tint = Color.Black) }
                IconButton({ vm.cmd("sp", "a" to "next") }) { Icon(Icons.Default.SkipNext, null, tint = C.Text) }
            }
        } else if (linked) {
            MonoText("Collegato · niente in riproduzione", C.Sub, 12, modifier = Modifier.padding(top = 8.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (linked) "Ricollega account Spotify" else "Collega Spotify",
            color = C.Green, fontSize = 13.sp, modifier = Modifier.clickable { showSetup = !showSetup }.padding(vertical = 6.dp),
        )
        if (showSetup || (!linked && clientId.isBlank())) {
            Text(
                "1) Crea un'app gratuita su developer.spotify.com (Web API).\n" +
                    "2) Come Redirect URI aggiungi esattamente: ${SpotifyAuth.REDIRECT}\n" +
                    "3) Incolla qui il Client ID e premi COLLEGA.",
                color = C.Sub, fontSize = 12.sp, lineHeight = 17.sp,
            )
            TextButton({ uri.openUri("https://developer.spotify.com/dashboard") }) { Text("Apri Spotify Developer Dashboard", color = C.Cyan) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Field(clientId, { clientId = it.trim() }, "Client ID", Modifier.weight(1f))
                Spacer(Modifier.width(8.dp))
                SmallBtn("COLLEGA", C.Green, filled = true) {
                    if (clientId.isBlank()) return@SmallBtn
                    scope.launch {
                        try {
                            val rt = SpotifyAuth.login(ctx, clientId)
                            vm.saveConfig(JSONObject().put("spClientId", clientId).put("spRefresh", rt).put("spotifyLinked", true), "Spotify collegato ✓")
                            showSetup = false
                        } catch (e: Exception) {
                            vm.toast.value = "Spotify: ${e.message}"
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownCard(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val cfg by vm.config.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val arr = cfg.optJSONArray("countdowns") ?: JSONArray()
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("plane") }
    val fmt = SimpleDateFormat("EEE dd MMM yyyy · HH:mm", Locale.ITALY)
    val now = System.currentTimeMillis() / 1000

    FeatureCard(
        "Event Countdowns", "Conto alla rovescia verso il prossimo volo o una data speciale",
        onAir = st.shown == "countdown", onProject = { vm.cmd("view", "v" to "countdown") },
    ) {
        Spacer(Modifier.height(6.dp))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val t = o.optLong("t")
            val days = (t - now) / 86400
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    MonoText(o.optString("n"), C.Text, 13, FontWeight.Bold)
                    MonoText(fmt.format(Date(t * 1000)), C.Sub, 10)
                }
                MonoText(if (t < now) "PASSATO" else "$days GG", if (t < now) C.Sub else C.Amber, 13, FontWeight.Bold)
                IconButton({
                    val n = JSONArray()
                    for (k in 0 until arr.length()) if (k != i) n.put(arr.get(k))
                    vm.saveConfig(JSONObject().put("countdowns", n))
                }) { Icon(Icons.Default.Close, null, tint = C.Sub) }
            }
        }
        SectionLabel("Nuovo evento")
        Field(name, { name = it.take(20) }, "Nome (es. LEFT SEAT)", Modifier.fillMaxWidth())
        Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("✈ Volo", icon == "plane") { icon = "plane" }
            Chip("♥ Cuore", icon == "heart") { icon = "heart" }
            Chip("★ Evento", icon == "star") { icon = "star" }
            Spacer(Modifier.weight(1f))
            SmallBtn("DATA E ORA", filled = true) {
                if (name.isBlank()) { vm.toast.value = "Scrivi prima il nome"; return@SmallBtn }
                val c = Calendar.getInstance()
                DatePickerDialog(ctx, { _, y, m, d ->
                    TimePickerDialog(ctx, { _, h, min ->
                        val t = Calendar.getInstance().apply { set(y, m, d, h, min, 0) }.timeInMillis / 1000
                        val n = JSONArray(arr.toString()).put(JSONObject().put("n", name.uppercase()).put("t", t).put("i", icon))
                        vm.saveConfig(JSONObject().put("countdowns", n), "Countdown aggiunto")
                        name = ""
                    }, 12, 0, true).show()
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
            }
        }
    }
}
