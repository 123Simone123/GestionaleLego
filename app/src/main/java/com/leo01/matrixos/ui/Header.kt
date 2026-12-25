package com.leo01.matrixos.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.Conn
import com.leo01.matrixos.i18n.S

/**
 * Barra superiore compatta: stato, anteprima LED (ridotta finché non la apri),
 * e — aperta — luminosità, Cockpit Night e messaggio rapido.
 */
@Composable
fun Header(vm: BoardVm, fullscreen: Boolean, onSetup: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val conn by vm.conn.collectAsStateWithLifecycle()
    val frame by vm.frame.collectAsStateWithLifecycle()
    val open by vm.headerOpen.collectAsStateWithLifecycle()
    val linked = conn == Conn.ONLINE || conn == Conn.CLOUD
    val expanded = open || fullscreen
    var bri by remember { mutableFloatStateOf(st.bri.toFloat()) }
    var dragging by remember { mutableStateOf(false) }
    var briSentAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(st.bri) { if (!dragging) bri = st.bri.toFloat() }
    var quick by remember { mutableStateOf("") }

    Column(
        Modifier
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(C.Panel)
            .border(1.dp, C.Border, RoundedCornerShape(20.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val dot = when (conn) { Conn.ONLINE -> C.Green; Conn.CLOUD -> C.Violet; else -> C.Amber }
            // il pallino dice già se è in onda (verde, viola dal cloud) o in anteprima (ambra): niente prefisso, così il nome entra intero
            val status = if (linked) S.onScreen.t else S.previewLabel.t
            Box(Modifier.size(7.dp).clip(CircleShape).background(dot).semantics { contentDescription = status })
            Spacer(Modifier.width(6.dp))
            MonoText(
                ((if (conn == Conn.CLOUD) "☁ " else "") + viewShort(st.shown, st.fx)).uppercase(),
                C.Text, 11, FontWeight.Bold, Modifier.weight(1f),
            )
            if (st.shown == "snake" || st.shown == "flappy") {
                IconButton(onClick = { vm.cmd("gameexit") }, Modifier.size(40.dp)) {
                    Icon(Icons.Default.Close, S.exitGame.t, tint = C.Red, modifier = Modifier.size(22.dp))
                }
            } else if (linked) {
                val autoOn = st.auto && !st.pinned
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(if (autoOn) C.Cyan.copy(alpha = 0.12f) else C.Amber.copy(alpha = 0.12f))
                        .border(1.dp, if (autoOn) C.Cyan else C.Amber, RoundedCornerShape(50))
                        .clickable { if (autoOn) vm.cmd("pin", "on" to true) else vm.cmd("auto", "on" to true) }
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) { MonoText(if (autoOn) "● AUTO" else if (st.pinned) "📌 PIN" else "AUTO OFF", if (autoOn) C.Cyan else C.Amber, 10, FontWeight.Bold) }
            } else {
                Box(
                    Modifier.clip(RoundedCornerShape(50)).background(C.Cyan.copy(alpha = 0.10f)).border(1.dp, C.Cyan, RoundedCornerShape(50))
                        .clickable(onClick = onSetup).padding(horizontal = 8.dp, vertical = 3.dp),
                ) { MonoText(S.connectShort.t.uppercase(), C.Cyan, 10, FontWeight.Bold) }
            }
            IconButton(onClick = { vm.cmd("power", "on" to !st.power) }, Modifier.size(40.dp)) {
                Icon(Icons.Default.PowerSettingsNew, null, tint = if (st.power) C.Green else C.Red, modifier = Modifier.size(18.dp))
            }
            if (!fullscreen) IconButton(onClick = { vm.setHeaderOpen(!open) }, Modifier.size(40.dp)) {
                Icon(if (open) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = C.Sub, modifier = Modifier.size(20.dp))
            }
        }

        if (st.msgOn) {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(C.Orange.copy(alpha = 0.12f))
                    .border(1.dp, C.Orange, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoText(S.msgOnAir.t.uppercase() + if (st.msgLeft >= 0) " (${st.msgLeft}s)" else "", C.Orange, 11, FontWeight.Bold, Modifier.weight(1f))
                SmallBtn(S.restore.t.uppercase(), C.Orange, filled = true) { vm.cmd("restore") }
            }
        }

        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
            val tappable = st.shown == "ambient"
            LedMatrix(
                frame, dimmed = st.off,
                modifier = if (expanded) Modifier.fillMaxWidth() else Modifier.fillMaxWidth(0.62f),
                onTap = if (tappable) { x, y -> vm.cmd("fxtap", "x" to x, "y" to y) } else null,
            )
        }

        if (expanded) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.WbSunny, null, tint = C.Amber, modifier = Modifier.size(14.dp))
                NeonSlider(
                    bri, 1f..100f,
                    onChange = {
                        dragging = true; bri = it
                        // mentre trascini al massimo 6 invii al secondo; il valore finale parte sempre al rilascio
                        val now = System.currentTimeMillis()
                        if (now - briSentAt >= 160) { briSentAt = now; vm.cmd("bri", "v" to it.toInt()) }
                    },
                    onDone = { dragging = false; vm.cmd("bri", "v" to bri.toInt()) },
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                MonoText("${bri.toInt()}%", C.Sub, 10, modifier = Modifier.width(32.dp))
                Chip(S.cockpitNight.t.uppercase(), st.night, C.Red) { vm.cmd("night", "on" to !st.nightForced) }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                Field(quick, { quick = it.take(160) }, S.quickPlaceholder.t, Modifier.weight(1f).heightIn(min = 48.dp))
                Spacer(Modifier.width(8.dp))
                SmallBtn(S.send.t.uppercase(), filled = true) {
                    if (quick.isNotBlank()) { vm.cmd("msg", "text" to quick, "color" to "#FFAA00", "anim" to "scroll", "dur" to 20); quick = ""; if (linked) vm.toast.value = S.sent.now() }
                }
            }
        }
    }
}
