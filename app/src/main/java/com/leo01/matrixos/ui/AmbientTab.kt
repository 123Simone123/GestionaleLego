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
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.leo01.matrixos.i18n.L
import com.leo01.matrixos.i18n.S

data class Fx(val id: String, val name: L, val color: Color, val touch: Boolean = false)

/** Screensaver disponibili sul display (stessi id del firmware). */
val FX_LIST = listOf(
    Fx("cats", S.fxCats, C.Amber, touch = true),
    Fx("escalator", S.fxEscalator, C.Pink),
    Fx("koi", S.fxKoi, C.Green, touch = true),
    Fx("jelly", S.fxJelly, C.Cyan, touch = true),
    Fx("fire", S.fxFire, C.Orange),
    Fx("lava", S.fxLava, C.Red, touch = true),
    Fx("aurora", S.fxAurora, C.Green),
    Fx("ripples", S.fxRipples, C.Cyan, touch = true),
    Fx("snow", S.fxSnow, C.Amber, touch = true),
    Fx("fireflies", S.fxFireflies, C.Green, touch = true),
    Fx("clouds", S.fxClouds, C.Orange, touch = true),
    Fx("plasma", S.fxPlasma, C.Violet),
)
private val LAVA = listOf(S.lavaAmber, S.lavaCyan, S.lavaViolet, S.lavaAcid)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AmbientTab(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val ambientOn = st.shown == "ambient"

    Panel {
        Text(S.ambientTitle.t, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        FX_LIST.forEach { fx ->
            val onAir = ambientOn && st.fx == fx.id
            Column(
                Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (onAir) airColor().copy(alpha = 0.06f) else C.Card2)
                    .border(1.dp, if (onAir) airColor().copy(alpha = 0.5f) else C.Border, RoundedCornerShape(12.dp)).padding(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    MonoText(fx.name.t, fx.color, 13, FontWeight.Bold, Modifier.weight(1f).padding(end = 8.dp), maxLines = 2)
                    if (fx.touch) Icon(Icons.Default.TouchApp, null, tint = C.Sub, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    ProjectOrAir(onAir) { vm.cmd("fx", "name" to fx.id) }
                }
                if (fx.id == "lava") FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LAVA.forEachIndexed { i, n -> Chip(n.t, st.lavaPal == i, C.Amber) { vm.cmd("fx", "name" to "lava", "pal" to i) } }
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
    // gioco a cui si riferisce il tasto: quello a schermo, altrimenti l'ultimo aperto
    var last by rememberSaveable { mutableStateOf("flappy") }
    LaunchedEffect(st.shown) { if (playing) last = st.shown }
    val activeGame = if (playing) st.shown else last
    val isGameOver = playing && st.over
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(S.arcadeTitle.t, color = C.Text, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Column(horizontalAlignment = Alignment.End) {
                MonoText(S.score.t.uppercase(), C.Sub, 10)
                MonoText("${if (playing) st.score else 0} PTS", C.Amber, 14, FontWeight.Bold)
            }
        }
        // un gioco per riga: niente nomi tagliati
        listOf("flappy" to "✈ Flappy Plane", "snake" to "🐍 Snake").forEach { (id, n) ->
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.Card2)
                    .border(1.dp, C.Border, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoText(n, C.Text, 13, FontWeight.Bold, Modifier.weight(1f))
                ProjectOrAir(st.shown == id) { vm.cmd("game", "name" to id) }
            }
        }
        if (st.over && playing) MonoText("GAME OVER", C.Red, 12, FontWeight.Bold, Modifier.padding(top = 8.dp), maxLines = 2)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceEvenly) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PadKey(Icons.Default.KeyboardArrowUp) { vm.cmd("key", "k" to "up") }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PadKey(Icons.Default.KeyboardArrowLeft) { vm.cmd("key", "k" to "left") }
                    Spacer(Modifier.width(46.dp))
                    PadKey(Icons.Default.KeyboardArrowRight) { vm.cmd("key", "k" to "right") }
                }
                PadKey(Icons.Default.KeyboardArrowDown) { vm.cmd("key", "k" to "down") }
            }
            Box(
                Modifier.size(108.dp).clip(CircleShape).background(C.Orange).clickable {
                    if (!playing) vm.cmd("game", "name" to activeGame)
                    else vm.cmd("key", "k" to if (activeGame == "snake" && !isGameOver) "restart" else "a")
                },
                contentAlignment = Alignment.Center,
            ) { Text("▲\n" + (if (activeGame == "snake" || isGameOver) S.restart.t else S.flap.t), color = Color(0xFF2A1600), fontWeight = FontWeight.Bold, fontFamily = Mono, textAlign = TextAlign.Center, fontSize = 12.sp, lineHeight = 15.sp) }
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
