package com.leo01.matrixos.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leo01.matrixos.Tab
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.Conn

@Composable
fun Header(vm: BoardVm, tab: Tab, onSettings: () -> Unit, onSetup: () -> Unit) {
    val st by vm.state.collectAsStateWithLifecycle()
    val conn by vm.conn.collectAsStateWithLifecycle()
    val frame by vm.frame.collectAsStateWithLifecycle()
    val online = conn == Conn.ONLINE
    var bri by remember { mutableFloatStateOf(85f) }
    var dragging by remember { mutableStateOf(false) }
    LaunchedEffect(st.bri) { if (!dragging) bri = st.bri.toFloat() }
    var quick by remember { mutableStateOf("") }

    Column(
        Modifier
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(C.Panel)
            .border(1.dp, C.Border, RoundedCornerShape(20.dp))
            .padding(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(if (online) C.Green else if (conn == Conn.CONNECTING) C.Amber else C.Red))
            Spacer(Modifier.width(6.dp))
            MonoText(
                if (online) "ON SCREEN: ${st.label}" else if (conn == Conn.CONNECTING) "CONNESSIONE…" else "DISPLAY OFFLINE",
                C.Text, 11, FontWeight.Bold, Modifier.weight(1f),
            )
            val autoOn = st.auto && !st.pinned
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(if (autoOn) C.Cyan.copy(alpha = 0.12f) else C.Amber.copy(alpha = 0.12f))
                    .border(1.dp, if (autoOn) C.Cyan else C.Amber, RoundedCornerShape(50))
                    .clickable { if (autoOn) vm.cmd("pin", "on" to true) else vm.cmd("auto", "on" to true) }
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) { MonoText(if (autoOn) "● AUTO ON" else if (st.pinned) "📌 PINNED" else "AUTO OFF", if (autoOn) C.Cyan else C.Amber, 10, FontWeight.Bold) }
            IconButton(onClick = onSettings, Modifier.size(34.dp)) { Icon(Icons.Default.Settings, null, tint = C.Sub, modifier = Modifier.size(18.dp)) }
            IconButton(onClick = { vm.cmd("power", "on" to !st.power) }, Modifier.size(34.dp)) {
                Icon(Icons.Default.PowerSettingsNew, null, tint = if (st.power) C.Green else C.Red, modifier = Modifier.size(18.dp))
            }
        }

        if (st.msgOn && online) {
            Row(
                Modifier.fillMaxWidth().padding(top = 6.dp).clip(RoundedCornerShape(10.dp)).background(C.Orange.copy(alpha = 0.12f))
                    .border(1.dp, C.Orange, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoText("MESSAGGIO IN ONDA" + if (st.msgLeft >= 0) " (${st.msgLeft}s)" else "", C.Orange, 11, FontWeight.Bold, Modifier.weight(1f))
                SmallBtn("RESTORE", C.Orange, filled = true) { vm.cmd("restore") }
            }
        }

        Box(Modifier.padding(vertical = 8.dp)) {
            val tappable = online && st.shown == "ambient"
            LedMatrix(
                if (online) frame else null, dimmed = st.off,
                onTap = if (tappable) { x, y -> vm.cmd("fxtap", "x" to x, "y" to y) } else null,
            )
            if (!online) {
                Column(Modifier.matchParentSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    MonoText(if (vm.host.value.isBlank()) "NESSUN DISPLAY" else "IN ATTESA DI ${vm.host.value}", C.Sub, 11)
                    Spacer(Modifier.height(8.dp))
                    SmallBtn("COLLEGA DISPLAY", onClick = onSetup)
                }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.WbSunny, null, tint = C.Amber, modifier = Modifier.size(14.dp))
            Slider(
                value = bri, valueRange = 5f..85f,
                onValueChange = { dragging = true; bri = it; vm.cmd("bri", "v" to it.toInt()) },
                onValueChangeFinished = { dragging = false },
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp).height(28.dp),
                colors = SliderDefaults.colors(thumbColor = C.Cyan, activeTrackColor = C.Cyan, inactiveTrackColor = C.Card2),
            )
            MonoText("${bri.toInt()}%", C.Sub, 10, modifier = Modifier.width(30.dp))
            Chip("COCKPIT NIGHT", st.night, C.Red) { vm.cmd("night", "on" to !st.nightForced) }
        }

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
            Field(quick, { quick = it.take(160) }, "Quick LED message…", Modifier.weight(1f).heightIn(min = 48.dp))
            Spacer(Modifier.width(8.dp))
            SmallBtn("SEND", filled = true) {
                if (quick.isNotBlank()) { vm.cmd("msg", "text" to quick, "color" to "#FFAA00", "anim" to "scroll", "dur" to 20); quick = "" }
            }
        }
    }
}
