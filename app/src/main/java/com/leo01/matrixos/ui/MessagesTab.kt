package com.leo01.matrixos.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.leo01.matrixos.data.BoardVm
import com.leo01.matrixos.data.Conn
import com.leo01.matrixos.data.PixelImages
import com.leo01.matrixos.i18n.I18n
import com.leo01.matrixos.i18n.L
import com.leo01.matrixos.i18n.S
import kotlinx.coroutines.delay
import org.json.JSONArray
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private val LED_COLORS = listOf(0xFFFFAA00, 0xFF00C8FF, 0xFF28DC5A, 0xFFFF3C8C, 0xFFFFFFFF, 0xFFAA50FF, 0xFFFF2828).map { Color(it) }
private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)

private data class Preset(val text: L, val anim: String, val color: Color)
private val PRESETS = listOf(
    Preset(S.preOnMyWay, "plane", Color(0xFF00C8FF)),
    Preset(S.preLoveYou, "heart", Color(0xFFFF3C8C)),
    Preset(S.preTeaTime, "ticker", Color(0xFFFFAA00)),
    Preset(S.preCleared, "plane", Color(0xFF28DC5A)),
    Preset(S.preDinner, "ticker", Color(0xFFFFAA00)),
    Preset(S.preGoodNight, "heart", Color(0xFFAA50FF)),
)
@Composable
private fun animName(a: String) = when (a) { "plane" -> S.animPlane.t; "heart" -> S.animHeart.t; "ticker" -> S.animTicker.t; "static" -> S.animStatic.t; else -> S.animScroll.t }

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessagesTab(vm: BoardVm) {
    val st by vm.state.collectAsStateWithLifecycle()
    val conn by vm.conn.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    var text by remember { mutableStateOf("") }
    var anim by remember { mutableStateOf("scroll") }
    var color by remember { mutableStateOf(LED_COLORS[0]) }
    var dur by remember { mutableIntStateOf(20) }
    var at by remember { mutableStateOf<Long?>(null) }

    FeatureCard(
        S.composerTitle.t, "",
        onAir = st.msgOn, onProject = null,
    ) {
        SectionLabel(S.textCount.t.format(text.length))
        Field(text, { text = it.take(160) }, S.writeMessage.t, Modifier.fillMaxWidth(), singleLine = false, mono = true)
        SectionLabel(S.animation.t)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("scroll" to "↔ ", "static" to "▣ ", "plane" to "✈ ", "heart" to "♥ ", "ticker" to "📡 ")
                .forEach { (k, ic) -> Chip(ic + animName(k), anim == k, C.Pink) { anim = k } }
        }
        SectionLabel(S.ledColor.t)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LED_COLORS.forEach { c ->
                Box(
                    Modifier.size(30.dp).clip(CircleShape).background(c)
                        .border(if (c == color) 3.dp else 0.dp, Color.White, CircleShape).clickable { color = c },
                )
            }
        }
        SectionLabel(S.duration.t)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10 to "10s", 20 to "20s", 60 to "1m", 300 to "5m", 0 to "∞").forEach { (k, l) -> Chip(l, dur == k) { dur = k } }
        }
        SectionLabel(S.whenLabel.t)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Chip(S.now.t, at == null) { at = null }
            Spacer(Modifier.width(6.dp))
            Chip(at?.let { SimpleDateFormat("dd/MM HH:mm", I18n.locale).format(Date(it)) } ?: S.schedule.t, at != null) {
                val now = Calendar.getInstance()
                DatePickerDialog(ctx, { _, y, m, d ->
                    TimePickerDialog(ctx, { _, h, min ->
                        at = Calendar.getInstance().apply { set(y, m, d, h, min, 0) }.timeInMillis
                    }, now.get(Calendar.HOUR_OF_DAY), now.get(Calendar.MINUTE), true).show()
                }, now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)).show()
            }
        }
        Spacer(Modifier.height(12.dp))
        BigBtn(if (at == null) S.sendMessageNow.t.uppercase() else S.scheduleMessage.t.uppercase(), enabled = text.isNotBlank()) {
            val args = arrayOf<Pair<String, Any?>>("text" to text, "color" to hex(color), "anim" to anim, "dur" to dur)
            if (at != null) vm.cmd("msg", *args, "at" to at!! / 1000) else vm.cmd("msg", *args)
            if (conn == Conn.ONLINE || conn == Conn.CLOUD) vm.toast.value = if (at != null) S.messageScheduled.now() else S.sent.now()
            else vm.toast.value = S.toastUnreachable.now()
            at = null
        }
        if (st.msgsPending) Text(S.pendingMessages.t, color = C.Sub, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))

        SectionLabel(S.presets.t)
        PRESETS.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { p ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(C.Card2).border(1.dp, C.Border, RoundedCornerShape(12.dp))
                            .clickable { vm.cmd("msg", "text" to p.text.now(), "color" to hex(p.color), "anim" to p.anim, "dur" to 20) }
                            .padding(10.dp),
                    ) {
                        MonoText(p.text.t, p.color, 12, FontWeight.Bold, maxLines = 2)
                        MonoText(animName(p.anim).uppercase(), C.Sub, 10)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }

    PixelStudio(vm, st.shown == "pixel")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PixelStudio(vm: BoardVm, onAir: Boolean) {
    val ctx = LocalContext.current
    val px = remember { mutableStateListOf<Int>().apply { repeat(64 * 32) { add(0xFF000000.toInt()) } } }
    var brush by remember { mutableStateOf(LED_COLORS[1]) }
    var eraser by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(true) }
    var gallery by remember { mutableStateOf(PixelImages.list(ctx)) }
    val pending = remember { mutableListOf<Int>() }

    // invio a lotti dei pixel disegnati (~15 al secondo)
    LaunchedEffect(Unit) {
        while (true) {
            delay(66)
            if (pending.isNotEmpty()) {
                val arr = JSONArray()
                synchronized(pending) { pending.forEach { arr.put(it) }; pending.clear() }
                vm.send(org.json.JSONObject().put("cmd", "px").put("p", arr))
            }
        }
    }
    fun paint(x: Int, y: Int) {
        if (x !in 0..63 || y !in 0..31) return
        val c = if (eraser) 0xFF000000.toInt() else brush.toArgb()
        if (px[y * 64 + x] == c) return
        px[y * 64 + x] = c
        if (live) synchronized(pending) { pending.add(x); pending.add(y); pending.add(c and 0xFFFFFF) }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) PixelImages.fromUri(ctx, uri)?.let { a ->
            a.forEachIndexed { i, v -> px[i] = v }
            vm.sendCanvas(a)
        }
    }

    FeatureCard(
        S.pixelTitle.t, "",
        onAir = onAir, onProject = { vm.sendCanvas(px.toIntArray()) },
    ) {
        Spacer(Modifier.height(10.dp))
        Canvas(
            Modifier.fillMaxWidth().aspectRatio(2f).clip(RoundedCornerShape(8.dp)).background(Color(0xFF05070B))
                .pointerInput(eraser, brush, live) {
                    detectTapGestures { o -> paint((o.x / size.width * 64).toInt(), (o.y / size.height * 32).toInt()) }
                }
                .pointerInput(eraser, brush, live) {
                    detectDragGestures { ch, _ -> paint((ch.position.x / size.width * 64).toInt(), (ch.position.y / size.height * 32).toInt()) }
                },
        ) {
            val cell = size.width / 64f
            for (y in 0 until 32) for (x in 0 until 64) {
                val v = px[y * 64 + x]
                val col = if (v and 0xFFFFFF == 0) Color(0xFF161C27) else Color(v)
                drawRect(col, Offset(x * cell + 0.5f, y * cell + 0.5f), Size(cell - 1f, cell - 1f))
            }
        }
        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            LED_COLORS.forEach { c ->
                Box(
                    Modifier.size(28.dp).clip(CircleShape).background(c)
                        .border(if (c == brush && !eraser) 3.dp else 0.dp, Color.White, CircleShape)
                        .clickable { brush = c; eraser = false },
                )
            }
        }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("⌫ " + S.eraser.t, eraser, C.Red) { eraser = !eraser }
            Chip(if (live) "● LIVE" else "LIVE OFF", live, C.Green) { live = !live }
            Chip(S.clear.t, false) { for (i in px.indices) px[i] = 0xFF000000.toInt(); if (live) vm.cmd("pxclear") }
            Chip(S.fill.t, false) { val c = brush.toArgb(); for (i in px.indices) px[i] = c; if (live) vm.cmd("pxfill", "c" to (c and 0xFFFFFF)) }
            Chip("🖼 " + S.fromPhoto.t, false) { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            Chip("💾 " + S.save.t, false) { PixelImages.save(ctx, px.toIntArray()); gallery = PixelImages.list(ctx); vm.toast.value = S.savedGallery.now() }
        }
        if (gallery.isNotEmpty()) {
            SectionLabel(S.gallery.t)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                gallery.forEach { f -> GalleryThumb(f, onOpen = { a -> a.forEachIndexed { i, v -> px[i] = v }; vm.sendCanvas(a) }, onDelete = { f.delete(); gallery = PixelImages.list(ctx) }) }
            }
        }
    }
}

@Composable
private fun GalleryThumb(f: File, onOpen: (IntArray) -> Unit, onDelete: () -> Unit) {
    val arr = remember(f) { PixelImages.load(f) } ?: return
    val bmp = remember(arr) { Bitmap.createBitmap(arr, 64, 32, Bitmap.Config.ARGB_8888).asImageBitmap() }
    var confirm by remember { mutableStateOf(false) }
    Image(
        bmp, null, contentScale = ContentScale.FillBounds, filterQuality = FilterQuality.None,
        modifier = Modifier.width(96.dp).height(48.dp).clip(RoundedCornerShape(6.dp)).border(1.dp, C.Border, RoundedCornerShape(6.dp))
            .pointerInput(f) { detectTapGestures(onTap = { onOpen(arr) }, onLongPress = { confirm = true }) },
    )
    if (confirm) AlertDialog(
        onDismissRequest = { confirm = false },
        confirmButton = { TextButton({ confirm = false; onDelete() }) { Text(S.delete.t, color = C.Red) } },
        dismissButton = { TextButton({ confirm = false }) { Text(S.cancel.t) } },
        title = { Text(S.deleteDrawing.t) },
        containerColor = C.Card,
    )
}
