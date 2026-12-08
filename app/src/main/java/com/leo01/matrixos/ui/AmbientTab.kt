package com.leo01.matrixos.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leo01.matrixos.data.BoardVm

private data class Fx(val id: String, val name: String, val desc: String, val interactive: Boolean = false)
private val FX = listOf(
    Fx("fire", "Realistic Fireplace", "Fuoco a automa cellulare stile DOOM: braci e scintille"),
    Fx("lava", "Thermal Lava Lamp", "Metaball 2D con galleggiamento e calore che pulsa", true),
    Fx("aurora", "Aurora Borealis", "Tende smeraldo e viola sopra i pini innevati"),
    Fx("ripples", "Water Ripples (Interactive)", "Equazione d'onda 2D: tocca lo schermo LED per le gocce", true),
    Fx("nebula", "Cosmic Nebula (Interactive)", "Gas magenta e ciano, stelle cadenti: tocca per una supernova", true),
    Fx("matrix", "Matrix Rain", "Glifi digitali verdi a cascata"),
    Fx("plasma", "Plasma Wave", "Onde di colore ipnotiche a basso consumo"),
    Fx("starfield", "Warp Starfield", "Volo a curvatura tra le stelle"),
)
private val LAVA = listOf("Amber", "Cyan", "Violet", "Acid")

@Composable
fun AmbientTab(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val ambientOn = st.shown == "ambient"

    Panel {
        Text("Ambient Screensavers (${FX.size} modalità)", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text("Luce d'atmosfera serale. Gli effetti interattivi reagiscono al tocco sull'anteprima LED in alto.", color = C.Sub, fontSize = 12.sp)
        Spacer(Modifier.height(6.dp))
        FX.forEach { fx ->
            val onAir = ambientOn && st.fx == fx.id
            Column(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (onAir) C.Green.copy(alpha = 0.06f) else C.Card2)
                    .border(1.dp, if (onAir) C.Green.copy(alpha = 0.5f) else C.Border, RoundedCornerShape(12.dp)).padding(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        MonoText(fx.name, C.Violet, 13, FontWeight.Bold)
                        Text(fx.desc, color = C.Sub, fontSize = 12.sp, lineHeight = 15.sp)
                    }
                    Spacer(Modifier.width(8.dp))
                    ProjectOrAir(onAir) { vm.cmd("fx", "name" to fx.id) }
                }
                if (fx.id == "lava") Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    LAVA.forEachIndexed { i, n -> Chip(n, st.lavaPal == i, C.Amber) { vm.cmd("fx", "name" to "lava", "pal" to i) } }
                }
            }
        }
    }

    Arcade(vm)
}

@Composable
private fun Arcade(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val playing = st.shown == "snake" || st.shown == "flappy"
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Retro Arcade (64×32)", color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                Text("Gioca dal vivo sulla matrice LED qui sopra", color = C.Sub, fontSize = 12.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                MonoText("SCORE", C.Sub, 10)
                MonoText("${if (playing) st.score else 0} PTS", C.Amber, 14, FontWeight.Bold)
            }
        }
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("flappy" to "✈ Flappy Plane", "snake" to "🐍 Snake").forEach { (id, n) ->
                Row(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(C.Card2).border(1.dp, C.Border, RoundedCornerShape(12.dp)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    MonoText(n, C.Text, 12, FontWeight.Bold, Modifier.weight(1f), maxLines = 2)
                    ProjectOrAir(st.shown == id) { vm.cmd("game", "name" to id) }
                }
            }
        }
        if (st.over && playing) MonoText("GAME OVER — premi FLAP / RESTART", C.Red, 12, FontWeight.Bold, Modifier.padding(top = 8.dp))
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PadKey(Icons.Default.KeyboardArrowUp) { vm.cmd("key", "k" to "up") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PadKey(Icons.Default.KeyboardArrowLeft) { vm.cmd("key", "k" to "left") }
                    MonoText("D-PAD", C.Sub, 8, modifier = Modifier.width(44.dp).padding(horizontal = 2.dp))
                    PadKey(Icons.Default.KeyboardArrowRight) { vm.cmd("key", "k" to "right") }
                }
                PadKey(Icons.Default.KeyboardArrowDown) { vm.cmd("key", "k" to "down") }
            }
            Box(
                Modifier.size(120.dp).clip(CircleShape).background(C.Orange).clickable {
                    if (!playing) vm.cmd("game", "name" to "flappy") else vm.cmd("key", "k" to "a")
                },
                contentAlignment = Alignment.Center,
            ) { Text("▲\nFLAP /\nRESTART", color = Color(0xFF2A1600), fontWeight = FontWeight.Bold, fontFamily = Mono, textAlign = TextAlign.Center, fontSize = 13.sp) }
        }
    }
}

@Composable
private fun PadKey(icon: ImageVector, onClick: () -> Unit) {
    Box(
        Modifier.padding(3.dp).size(46.dp).clip(RoundedCornerShape(10.dp)).background(C.Card2).border(1.dp, C.Border, RoundedCornerShape(10.dp)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, tint = C.Text) }
}
