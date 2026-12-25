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
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.SlSites
import com.leo01.matrixos.data.SpotifyAuth
import com.leo01.matrixos.i18n.I18n
import com.leo01.matrixos.i18n.S
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
private fun wxText(code: Int) = when {
    code == 0 -> S.wxClear.t
    code <= 2 -> S.wxPartly.t
    code == 3 -> S.wxOvercast.t
    code == 45 || code == 48 -> S.wxFog.t
    code <= 57 -> S.wxDrizzle.t
    code <= 67 -> S.wxRain.t
    code <= 77 -> S.wxSnow.t
    code <= 82 -> S.wxShowers.t
    code <= 86 -> S.wxSnowShowers.t
    else -> S.wxThunder.t
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TimeTab(vm: BoardVm, onSettings: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val shown = st.shown

    SlCard(vm)
    SpotifyCard(vm, onSettings)

    FeatureCard(
        S.clockTitle.t, if (st.wxOk) S.clockWx.t.format(st.wxT, st.wxF, wxText(st.wxCode), st.sunrise, st.sunset) else "",
        onAir = shown == "clock", onProject = { vm.cmd("view", "v" to "clock") },
    )

    CountdownCard(vm)

    FeatureCard(
        S.timerTitle.t, if (st.timerOn) S.timerLeft.t.format(st.timerLabel, st.timerLeft / 60, st.timerLeft % 60) else "",
        onAir = shown == "timer", onProject = null,
    ) {
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("🍅 25 min", false, C.Red) { vm.cmd("timer", "sec" to 1500, "label" to "POMODORO") }
            Chip("☕ 5 min", false, C.Green) { vm.cmd("timer", "sec" to 300, "label" to S.tBreak.now().uppercase()) }
            Chip("🥚 10 min", false, C.Amber) { vm.cmd("timer", "sec" to 600, "label" to S.tKitchen.now().uppercase()) }
        }
        var mins by remember { mutableStateOf("") }
        Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Field(mins, { mins = it.filter { c -> c.isDigit() }.take(3) }, S.minutes.t, Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            SmallBtn(S.start.t.uppercase(), filled = true) { mins.toIntOrNull()?.let { vm.cmd("timer", "sec" to it * 60, "label" to "TIMER") } }
            if (st.timerOn) { Spacer(Modifier.width(6.dp)); SmallBtn("STOP", C.Red) { vm.cmd("timerstop") } }
        }
    }

    FeatureCard(
        S.tickerTitle.t, if (st.eurSek > 0) S.tickerRate.t.format(st.eurSek) else "",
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
        S.slTitle.t + if (st.slSite.isNotBlank()) " — ${st.slSite}" else "", "",
        onAir = st.shown == "sl", onProject = { vm.cmd("view", "v" to "sl") },
    ) {
        Spacer(Modifier.height(8.dp))
        if (st.sl.isEmpty()) MonoText(st.slErr.ifBlank { S.noDepartures.t }, C.Sub, 12)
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
        SectionLabel(S.changeStop.t)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(q, { q = it }, S.searchStation.t, Modifier.weight(1f), mono = false)
            Spacer(Modifier.width(8.dp))
            SmallBtn(if (searching) "…" else S.search.t.uppercase()) {
                searching = true
                scope.launch {
                    results = try { SlSites.search(q) } catch (e: Exception) { vm.toast.value = S.slSearchFailed.now(); emptyList() }
                    searching = false
                }
            }
        }
        results.forEach { s ->
            Text(
                s.name, color = C.Cyan, fontSize = 14.sp,
                modifier = Modifier.fillMaxWidth().clickable {
                    vm.saveConfig(JSONObject().put("slSiteId", s.id).put("slSiteName", s.name), S.stopSet.now().format(s.name))
                    results = emptyList(); q = ""
                }.padding(vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SpotifyCard(vm: BoardVm, onSettings: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    FeatureCard(
        "Spotify", "",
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
        }
        if (st.spState != "connected") Box(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onSettings).padding(vertical = 8.dp)) { SpotifyPill(st.spState) }
    }
}

/** Stato sintetico del collegamento Spotify (campo spState del display). */
@Composable
internal fun SpotifyPill(state: String) = when (state) {
    "connected" -> Badge(S.connected.t, C.Green)
    "reconnecting" -> Badge(S.spReconnecting.t, C.Amber)
    "auth_required" -> Badge(S.spAuth.t, C.Red)
    else -> Badge(S.spUnlinked.t, C.Sub)
}

private const val SPOTIFY_DASHBOARD = "https://developer.spotify.com/dashboard"

/** Collegamento dell'account (OAuth PKCE nel browser): vive nelle Impostazioni. */
@Composable
internal fun SpotifySetup(vm: BoardVm) {
    val cfg by vm.config.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    var clientId by remember(cfg) { mutableStateOf(cfg.optString("spClientId")) }
    // nelle istruzioni l'indirizzo è un vero link; il Redirect URI resta testo, perché va copiato e non aperto
    val steps = S.spotifySteps.t.format(SpotifyAuth.REDIRECT)
    val site = "developer.spotify.com"
    val at = steps.indexOf(site)
    Text(
        buildAnnotatedString {
            if (at < 0) append(steps) else {
                append(steps.substring(0, at))
                withLink(LinkAnnotation.Url(SPOTIFY_DASHBOARD, TextLinkStyles(SpanStyle(color = C.Cyan, textDecoration = TextDecoration.Underline)))) { append(site) }
                append(steps.substring(at + site.length))
            }
        },
        color = C.Sub, fontSize = 12.sp, lineHeight = 17.sp,
    )
    LinkPill(S.openSpotifyDash.t) { uri.openUri(SPOTIFY_DASHBOARD) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Field(clientId, { clientId = it.trim() }, "Client ID", Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        // il ritorno dal browser è gestito in MainActivity
        SmallBtn(S.connectShort.t.uppercase(), C.Green, filled = true) { if (clientId.isNotBlank()) SpotifyAuth.start(ctx, clientId) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CountdownCard(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val cfg by vm.config.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val arr = cfg.optJSONArray("countdowns") ?: JSONArray()
    var name by remember { mutableStateOf("") }
    var icon by remember { mutableStateOf("plane") }
    val fmt = SimpleDateFormat("EEE dd MMM yyyy · HH:mm", I18n.locale)
    val now = System.currentTimeMillis() / 1000

    FeatureCard(
        "Countdown", "",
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
                MonoText(if (t < now) S.past.t.uppercase() else S.daysShort.t.format(days), if (t < now) C.Sub else C.Amber, 13, FontWeight.Bold)
                IconButton({
                    val n = JSONArray()
                    for (k in 0 until arr.length()) if (k != i) n.put(arr.get(k))
                    vm.saveConfig(JSONObject().put("countdowns", n))
                }) { Icon(Icons.Default.Close, null, tint = C.Sub) }
            }
        }
        SectionLabel(S.newEvent.t)
        Field(name, { name = it.take(20) }, S.eventName.t, Modifier.fillMaxWidth())
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("✈ " + S.icFlight.t, icon == "plane") { icon = "plane" }
            Chip("♥ " + S.icHeart.t, icon == "heart") { icon = "heart" }
            Chip("★ " + S.icEvent.t, icon == "star") { icon = "star" }
        }
        Spacer(Modifier.height(8.dp))
        run {
            BigBtn(S.pickDateTime.t.uppercase()) {
                if (name.isBlank()) { vm.toast.value = S.nameFirst.now(); return@BigBtn }
                val c = Calendar.getInstance()
                DatePickerDialog(ctx, { _, y, m, d ->
                    TimePickerDialog(ctx, { _, h, min ->
                        val t = Calendar.getInstance().apply { set(y, m, d, h, min, 0) }.timeInMillis / 1000
                        val n = JSONArray(arr.toString()).put(JSONObject().put("n", name.uppercase()).put("t", t).put("i", icon))
                        vm.saveConfig(JSONObject().put("countdowns", n), S.countdownAdded.now())
                        name = ""
                    }, 12, 0, true).show()
                }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
            }
        }
    }
}
