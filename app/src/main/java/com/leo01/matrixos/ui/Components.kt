package com.leo01.matrixos.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import com.leo01.matrixos.i18n.S

object C {
    val Bg = Color(0xFF0B0F17)
    val Panel = Color(0xFF101623)
    val Card = Color(0xFF141B2A)
    val Card2 = Color(0xFF19212F)
    val Border = Color(0xFF243044)
    val Text = Color(0xFFE4EAF4)
    val Sub = Color(0xFF8592A8)
    val Cyan = Color(0xFF5AC8FA)
    val Green = Color(0xFF2FD07A)
    val Amber = Color(0xFFFFB000)
    val Orange = Color(0xFFFF9F1C)
    val Violet = Color(0xFFC08BFF)
    val Red = Color(0xFFFF5A5A)
    val Pink = Color(0xFFFF5C9A)
    val Preview = Color(0xFFB08D4C)
    val LedOff = Color(0xFF151B26)
}

val Mono = FontFamily.Monospace

private val Dark = darkColorScheme(
    primary = C.Cyan, onPrimary = Color(0xFF00121C), secondary = C.Green, background = C.Bg, surface = C.Panel,
    onSurface = C.Text, onBackground = C.Text, surfaceVariant = C.Card, onSurfaceVariant = C.Sub, outline = C.Border,
    error = C.Red,
)

@Composable
fun MatrixTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = Dark, content = content)

@Composable
fun MonoText(
    text: String, color: Color = C.Text, size: Int = 12, weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier, maxLines: Int = 1,
) = Text(
    text, color = color, fontFamily = Mono, fontSize = size.sp, fontWeight = weight, modifier = modifier,
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

@Composable
fun Panel(modifier: Modifier = Modifier, color: Color = C.Card, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(color)
            .border(1.dp, C.Border, RoundedCornerShape(18.dp))
            .padding(14.dp),
        content = content,
    )
}

/** Vero quando il display risponde (casa o cloud): senza, ciò che si vede è solo un'anteprima. */
val LocalLinked = compositionLocalOf { false }

/** Colore di ciò che è in onda: verde sul display vero, ambra spenta in anteprima. */
@Composable
fun airColor(): Color = if (LocalLinked.current) C.Green else C.Preview

@Composable
fun OnAirChip(modifier: Modifier = Modifier) {
    val color = airColor()
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.12f))
            .border(1.dp, color, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(5.dp))
        MonoText((if (LocalLinked.current) S.onAir else S.previewLabel).t.uppercase(), color, 10, FontWeight.Bold)
    }
}

@Composable
fun SmallBtn(text: String, color: Color = C.Cyan, filled: Boolean = false, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (!enabled) C.Card2 else if (filled) color else color.copy(alpha = 0.08f))
            .border(1.dp, if (enabled) color.copy(alpha = if (filled) 1f else 0.6f) else C.Card2, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 12.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (!enabled) C.Sub else if (filled) Color(0xFF07131C) else color, fontFamily = Mono, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, textAlign = TextAlign.Center, lineHeight = 13.sp,
        )
    }
}

@Composable
fun ProjectOrAir(onAir: Boolean, onProject: () -> Unit) {
    if (onAir) OnAirChip() else SmallBtn(S.project.t.uppercase(), onClick = onProject)
}

@Composable
fun BigBtn(text: String, color: Color = C.Cyan, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) color else C.Card2)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text, color = if (enabled) Color(0xFF07131C) else C.Sub, fontFamily = Mono, fontSize = 13.sp, fontWeight = FontWeight.Bold,
            maxLines = 2, textAlign = TextAlign.Center,
        )
    }
}

/** Scheda funzione stile mockup: titolo, sottotitolo, PROJECT / ON AIR a destra. */
@Composable
fun FeatureCard(
    title: String,
    subtitle: String,
    onAir: Boolean,
    onProject: (() -> Unit)?,
    titleColor: Color = C.Text,
    live: Boolean = false,
    content: @Composable ColumnScope.() -> Unit = {},
) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (live) { Box(Modifier.size(7.dp).clip(CircleShape).background(C.Green)); Spacer(Modifier.width(6.dp)) }
                    Text(title, color = titleColor, fontWeight = FontWeight.Bold, fontSize = 15.sp, fontFamily = if (titleColor == C.Text) null else Mono)
                }
                if (subtitle.isNotBlank()) Text(subtitle, color = C.Sub, fontSize = 12.sp, lineHeight = 15.sp, modifier = Modifier.padding(top = 2.dp))
            }
            if (onProject != null) { Spacer(Modifier.width(8.dp)); ProjectOrAir(onAir, onProject) }
        }
        content()
    }
}

@Composable
fun Chip(text: String, selected: Boolean, color: Color = C.Cyan, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) color.copy(alpha = 0.18f) else C.Card2)
            .border(1.dp, if (selected) color else C.Border, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) { MonoText(text, if (selected) color else C.Sub, 11, if (selected) FontWeight.Bold else FontWeight.Normal) }
}

@Composable
fun SectionLabel(text: String) = MonoText(text.uppercase(), C.Sub, 10, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
    singleLine: Boolean = true, mono: Boolean = true, maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, singleLine = singleLine, maxLines = maxLines, modifier = modifier,
        placeholder = { Text(placeholder, color = C.Sub, fontFamily = Mono, fontSize = 13.sp) },
        textStyle = TextStyle(color = C.Text, fontFamily = if (mono) Mono else null, fontSize = 14.sp),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = C.Cyan, unfocusedBorderColor = C.Border, focusedContainerColor = C.Bg,
            unfocusedContainerColor = C.Bg, cursorColor = C.Cyan,
        ),
    )
}

/** Slider disegnato a mano: pallino sempre centrato sulla barra (niente "stacco" del Material 3). */
@Composable
fun NeonSlider(
    value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit, onDone: () -> Unit = {},
    modifier: Modifier = Modifier, color: Color = C.Cyan,
) {
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    fun toVal(x: Float, w: Float, pad: Float) = (range.start + ((x - pad) / (w - 2 * pad)).coerceIn(0f, 1f) * (range.endInclusive - range.start))
    Canvas(
        modifier.fillMaxWidth().height(40.dp)
            .pointerInput(range) { detectTapGestures { o -> change(toVal(o.x, size.width.toFloat(), 8.dp.toPx())); done() } }
            .pointerInput(range) {
                detectDragGestures(onDragEnd = { done() }, onDragCancel = { done() }) { ch, _ -> change(toVal(ch.position.x, size.width.toFloat(), 8.dp.toPx())) }
            },
    ) {
        val r = 8.dp.toPx()
        val y = size.height / 2
        val x0 = r
        val x1 = size.width - r
        val k = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val tx = x0 + (x1 - x0) * k
        val th = 4.dp.toPx()
        drawLine(C.Card2, Offset(x0, y), Offset(x1, y), strokeWidth = th, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(color, Offset(x0, y), Offset(tx, y), strokeWidth = th, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawCircle(color.copy(alpha = 0.25f), r * 1.35f, Offset(tx, y))
        drawCircle(color, r, Offset(tx, y))
    }
}

/** Slider a due cursori (min/max) con lo stesso stile. */
@Composable
fun NeonRangeSlider(
    value: ClosedFloatingPointRange<Float>, range: ClosedFloatingPointRange<Float>, step: Float,
    onChange: (ClosedFloatingPointRange<Float>) -> Unit, onDone: () -> Unit, color: Color = C.Cyan,
) {
    var dragLow by remember { mutableFloatStateOf(-1f) }
    val cur by rememberUpdatedState(value)
    val change by rememberUpdatedState(onChange)
    val done by rememberUpdatedState(onDone)
    fun toVal(x: Float, w: Float, r: Float): Float {
        val v = range.start + ((x - r) / (w - 2 * r)).coerceIn(0f, 1f) * (range.endInclusive - range.start)
        return (Math.round(v / step) * step).coerceIn(range.start, range.endInclusive)
    }
    Canvas(
        Modifier.fillMaxWidth().height(40.dp)
            .pointerInput(range) {
                detectDragGestures(
                    onDragStart = { o ->
                        val v = toVal(o.x, size.width.toFloat(), 8.dp.toPx())
                        dragLow = if (Math.abs(v - cur.start) <= Math.abs(v - cur.endInclusive)) 1f else 0f
                    },
                    onDragEnd = { dragLow = -1f; done() }, onDragCancel = { dragLow = -1f; done() },
                ) { ch, _ ->
                    val v = toVal(ch.position.x, size.width.toFloat(), 8.dp.toPx())
                    if (dragLow == 1f) change(minOf(v, cur.endInclusive)..cur.endInclusive)
                    else change(cur.start..maxOf(v, cur.start))
                }
            },
    ) {
        val r = 8.dp.toPx()
        val y = size.height / 2
        val x0 = r
        val x1 = size.width - r
        fun px(v: Float) = x0 + (x1 - x0) * ((v - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
        val th = 4.dp.toPx()
        drawLine(C.Card2, Offset(x0, y), Offset(x1, y), strokeWidth = th, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        drawLine(color, Offset(px(value.start), y), Offset(px(value.endInclusive), y), strokeWidth = th)
        listOf(value.start, value.endInclusive).forEach {
            drawCircle(color.copy(alpha = 0.25f), r * 1.35f, Offset(px(it), y))
            drawCircle(color, r, Offset(px(it), y))
        }
    }
}

/** Nome leggibile della vista mostrata, nella lingua scelta. */
@Composable
fun viewName(shown: String, fx: String = ""): String = when (shown) {
    "radar" -> S.vRadar.t
    "map" -> S.vMap.t
    "watch" -> S.vWatch.t
    "fids" -> S.vFids.t
    "metar" -> "METAR"
    "clock" -> S.vClock.t
    "sl" -> S.vSl.t
    "spotify" -> "Spotify"
    "countdown" -> "Countdown"
    "ticker" -> S.vTicker.t
    "stats" -> S.vStats.t
    "ambient" -> FX_LIST.firstOrNull { it.id == fx }?.name?.t ?: S.vAmbient.t
    "pixel" -> S.vPixel.t
    "message" -> S.vMessage.t
    "timer" -> S.vTimer.t
    "snake" -> "Snake"
    "flappy" -> "Flappy Plane"
    "" -> "—"
    else -> shown
}

/** Nome breve per la sola barra in alto: le schede tengono quello completo. */
@Composable
fun viewShort(shown: String, fx: String = ""): String = when (if (shown == "ambient") fx else shown) {
    "radar" -> S.shortRadar.t
    "map" -> S.shortMap.t
    "cats" -> S.shortCats.t
    "escalator" -> S.shortEscalator.t
    "jelly" -> S.shortJelly.t
    "fire" -> S.shortFire.t
    "lava" -> S.shortLava.t
    "aurora" -> S.shortAurora.t
    "snow" -> S.shortSnow.t
    "clouds" -> S.shortClouds.t
    else -> viewName(shown, fx)
}

/** Pulsante-link: stesso aspetto ovunque, con l'icona che dice "si apre altrove". */
@Composable
fun LinkPill(text: String, color: Color = C.Cyan, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.padding(vertical = 6.dp).clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.08f))
            .border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(50)).clickable(onClick = onClick)
            .heightIn(min = 40.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(8.dp))
        Icon(Icons.AutoMirrored.Filled.OpenInNew, null, tint = color, modifier = Modifier.size(15.dp))
    }
}

@Composable
fun SwitchRow(title: String, sub: String = "", checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Text, fontSize = 14.sp)
            if (sub.isNotBlank()) Text(sub, color = C.Sub, fontSize = 12.sp)
        }
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = C.Cyan, uncheckedTrackColor = C.Card2),
        )
    }
}

/** Anteprima della matrice LED: ogni pixel è un led tondo con alone. */
@Composable
fun LedMatrix(
    frame: IntArray?, modifier: Modifier = Modifier, dimmed: Boolean = false, onTap: ((Int, Int) -> Unit)? = null,
) {
    // tocco e trascinamento: coordinate 0..63 / 0..31 inviate subito e poi ogni 60 ms mentre il dito si muove;
    // il gesto viene consumato, così la pagina non scorre mentre muovi il laser
    val tap by rememberUpdatedState(onTap)
    val tapMod = if (onTap != null) Modifier.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            down.consume()
            fun send(p: Offset) = tap?.invoke((p.x / size.width * 64).toInt().coerceIn(0, 63), (p.y / size.height * 32).toInt().coerceIn(0, 31))
            send(down.position)
            var last = System.currentTimeMillis()
            var pending: Offset? = null
            while (true) {
                val ev = awaitPointerEvent()
                val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                if (!ch.pressed) break
                ch.consume()
                pending = ch.position
                val now = System.currentTimeMillis()
                if (now - last >= 60) { send(ch.position); last = now; pending = null }
            }
            pending?.let { send(it) }
        }
    } else Modifier
    Canvas(
        modifier
            .fillMaxWidth()
            .aspectRatio(2f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF05070B))
            .then(tapMod),
    ) {
        val cell = size.width / 64f
        val r = cell * 0.40f
        // nessun fotogramma: LED spenti
        for (y in 0 until 32) for (x in 0 until 64) {
            val c = Offset(x * cell + cell / 2, y * cell + cell / 2)
            val v = frame?.get(y * 64 + x) ?: 0
            if (v and 0xFFFFFF == 0) {
                drawCircle(C.LedOff, r * 0.8f, c)
            } else {
                val col = Color(v).let { if (dimmed) it.copy(alpha = 0.5f) else it }
                drawCircle(col.copy(alpha = 0.22f), r * 1.35f, c)
                drawCircle(col, r, c)
            }
        }
    }
}

@Composable
fun Sep() = HorizontalDivider(color = C.Border, thickness = 1.dp, modifier = Modifier.padding(vertical = 8.dp))

@Composable
fun Badge(text: String, color: Color) {
    Box(
        Modifier.clip(RoundedCornerShape(6.dp)).background(color.copy(alpha = 0.15f)).border(BorderStroke(1.dp, color.copy(alpha = 0.6f)), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) { MonoText(text, color, 10, FontWeight.Bold) }
}
