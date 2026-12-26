package com.click.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.click.app.data.PhotoStore
import com.click.app.film.EditSpec
import com.click.app.film.Films
import com.click.app.film.FrameStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Ultimo scatto tenuto in memoria senza pellicola, per poterlo rifare con un altro look senza perdere qualità. */
object LastShot {
    var uri: Uri? = null
    var negative: Bitmap? = null
    var spec: EditSpec = EditSpec()

    fun set(uri: Uri, negative: Bitmap, spec: EditSpec) {
        this.negative?.takeIf { it !== negative }?.recycle()
        this.uri = uri; this.negative = negative; this.spec = spec
    }
}

private enum class Tab(val label: String) { LOOKS("Look"), ADJUST("Regola"), EFFECTS("Effetti"), FRAMES("Cornici") }

private val Orange = Color(0xFFE08A3C)
private val Yellow = Color(0xFFF2C94C)

/**
 * Editor stile Framed. Se la foto è l'ultimo scatto, "Salva" la riscrive con le modifiche;
 * per le foto del rullino salva una copia.
 */
@Composable
fun EditorScreen(uri: Uri, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fresh = LastShot.uri == uri && LastShot.negative != null
    val preview by produceState<Bitmap?>(null, uri) {
        value = withContext(Dispatchers.Default) {
            if (fresh) LastShot.negative?.let { PhotoStore.thumbnail(it, 1600) }
            else runCatching { PhotoStore.load(context, uri, 1600) }.getOrNull()
        }
    }
    val small by produceState<Bitmap?>(null, preview) { value = preview?.let { withContext(Dispatchers.Default) { PhotoStore.thumbnail(it, 220) } } }
    var spec by remember { mutableStateOf(if (fresh) LastShot.spec else EditSpec()) }
    val original = remember { spec }
    var tab by remember { mutableStateOf(Tab.LOOKS) }
    var saving by remember { mutableStateOf(false) }
    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == Activity.RESULT_OK) onBack()
    }
    BackHandler(onBack = onBack)

    fun save() {
        if (saving) return
        if (fresh && spec == original) { onBack(); return }
        saving = true
        scope.launch {
            val ok = withContext(Dispatchers.Default) {
                runCatching {
                    if (fresh) {
                        val out = Films.render(LastShot.negative!!, spec)
                        context.contentResolver.openOutputStream(uri, "wt")?.use { out.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                            ?: error("file non scrivibile")
                        LastShot.spec = spec
                        out.recycle()
                    } else {
                        val full = PhotoStore.load(context, uri, 4096) ?: error("foto illeggibile")
                        val out = Films.render(full, spec)
                        PhotoStore.save(context, out, "Click_edit")
                        out.recycle()
                    }
                }.isSuccess
            }
            saving = false
            if (ok) {
                Toast.makeText(context, if (fresh) "Salvata" else "Copia salvata nel rullino", Toast.LENGTH_SHORT).show()
                onBack()
            } else Toast.makeText(context, "Non sono riuscito a salvare", Toast.LENGTH_SHORT).show()
        }
    }

    Column(Modifier.fillMaxSize().background(Color(0xFF0E0D0C)).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("✕", color = Color.White, fontSize = 22.sp, modifier = Modifier.clickable(onClick = onBack).padding(12.dp))
            Spacer(Modifier.weight(1f))
            Text("Condividi", color = Color.White, fontSize = 14.sp, modifier = Modifier.clickable { share(context, uri) }.padding(10.dp))
            Text("Elimina", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp, modifier = Modifier.clickable {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val pi = MediaStore.createDeleteRequest(context.contentResolver, listOf(uri))
                    deleter.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                } else {
                    runCatching { context.contentResolver.delete(uri, null, null) }
                    onBack()
                }
            }.padding(10.dp))
        }

        // anteprima con cornice, vignettatura e data
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), contentAlignment = Alignment.Center) {
            preview?.let { bmp ->
                val ratio = bmp.width.toFloat() / bmp.height
                val frameColor = if (spec.frame == FrameStyle.FILM) Color(0xFF100E0C) else Color(0xFFFAF8F3)
                val pad = when (spec.frame) {
                    FrameStyle.NONE -> Pad(0f, 0f, 0f, 0f)
                    FrameStyle.POLAROID -> Pad(0.06f, 0.06f, 0.06f, 0.22f)
                    FrameStyle.WHITE -> Pad(0.035f, 0.035f, 0.035f, 0.035f)
                    FrameStyle.FILM -> Pad(0.05f, 0.09f, 0.05f, 0.09f)
                }
                val u = if (ratio < 1f) 1f else 1f / ratio // lato corto in unità di larghezza della foto
                val outerRatio = (1f + (pad.l + pad.r) * u) / (1f / ratio + (pad.t + pad.b) * u)
                Box(Modifier.aspectRatio(outerRatio).background(frameColor)) {
                    Column(Modifier.fillMaxSize()) {
                        Spacer(Modifier.weight(pad.t * u * ratio + 0.0001f))
                        Row(Modifier.weight(1f)) {
                            Spacer(Modifier.weight(pad.l * u + 0.0001f))
                            Box(Modifier.weight(1f).fillMaxSize()) {
                                Image(
                                    bmp.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds,
                                    colorFilter = ColorFilter.colorMatrix(ColorMatrix(Films.matrixFor(spec)))
                                )
                                if (spec.vignetteValue > 0f) Canvas(Modifier.fillMaxSize()) {
                                    drawRect(Brush.radialGradient(
                                        0f to Color.Transparent, 0.55f to Color.Transparent,
                                        1f to Color.Black.copy(alpha = spec.vignetteValue),
                                        center = center, radius = size.maxDimension * 0.71f
                                    ))
                                }
                                if (spec.date) Text(
                                    SimpleDateFormat("dd MM ''yy", Locale.US).format(Date()),
                                    color = Color(0xFFFF963C), fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(10.dp)
                                )
                            }
                            Spacer(Modifier.weight(pad.r * u + 0.0001f))
                        }
                        Spacer(Modifier.weight(pad.b * u * ratio + 0.0001f))
                    }
                }
            }
        }

        // schede
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 6.dp).clip(RoundedCornerShape(50))
                .background(Color.White.copy(alpha = 0.08f)).padding(3.dp)
        ) {
            Tab.entries.forEach { t ->
                Box(
                    Modifier.weight(1f).clip(RoundedCornerShape(50))
                        .background(if (t == tab) Color.White.copy(alpha = 0.18f) else Color.Transparent)
                        .clickable { tab = t }.padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) { Text(t.label, color = Color.White, fontSize = 12.sp, fontWeight = if (t == tab) FontWeight.Bold else FontWeight.Normal) }
            }
        }

        Box(Modifier.fillMaxWidth().height(150.dp)) {
            when (tab) {
                Tab.LOOKS -> Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Films.all.forEach { p ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable {
                            spec = spec.copy(preset = p, grain = null, vignette = null)
                        }) {
                            Box(
                                Modifier.size(72.dp, 92.dp).clip(RoundedCornerShape(8.dp))
                                    .border(if (p.id == spec.preset.id) 2.dp else 0.dp, if (p.id == spec.preset.id) Yellow else Color.Transparent, RoundedCornerShape(8.dp))
                            ) {
                                small?.let {
                                    Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
                                        colorFilter = if (p.isNone) null else ColorFilter.colorMatrix(ColorMatrix(p.matrix)))
                                }
                            }
                            Text(p.name, color = if (p.id == spec.preset.id) Yellow else Color.White, fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
                        }
                    }
                }
                Tab.ADJUST -> Column(Modifier.padding(horizontal = 20.dp)) {
                    Adjust("Luminosità", spec.brightness) { spec = spec.copy(brightness = it) }
                    Adjust("Contrasto", spec.contrast) { spec = spec.copy(contrast = it) }
                    Adjust("Saturazione", spec.saturation) { spec = spec.copy(saturation = it) }
                    Adjust("Calore", spec.warmth) { spec = spec.copy(warmth = it) }
                }
                Tab.EFFECTS -> Column(Modifier.padding(horizontal = 20.dp)) {
                    Adjust("Grana", spec.grainValue, 0f..1f) { spec = spec.copy(grain = it) }
                    Adjust("Vignettatura", spec.vignetteValue, 0f..0.8f) { spec = spec.copy(vignette = it) }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        Pill("Data arancione", strong = spec.date, accent = Orange) { spec = spec.copy(date = !spec.date) }
                    }
                }
                Tab.FRAMES -> Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FrameStyle.entries.forEach { f -> Pill(f.label, strong = f == spec.frame) { spec = spec.copy(frame = f) } }
                }
            }
        }

        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Ripristina", color = Color.White.copy(alpha = 0.7f), fontSize = 14.sp,
                modifier = Modifier.clickable { spec = EditSpec() }.padding(8.dp))
            Spacer(Modifier.weight(1f))
            Box(
                Modifier.clip(RoundedCornerShape(50)).background(Yellow).clickable { save() }.padding(horizontal = 28.dp, vertical = 12.dp)
            ) { Text(if (saving) "Salvo…" else "Salva", color = Color.Black, fontWeight = FontWeight.Bold, fontSize = 15.sp) }
        }
    }
}

private data class Pad(val l: Float, val t: Float, val r: Float, val b: Float)

@Composable
private fun Adjust(label: String, value: Float, range: ClosedFloatingPointRange<Float> = -1f..1f, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = Color.White, fontSize = 12.sp, modifier = Modifier.width(90.dp))
        Slider(
            value = value, onValueChange = onChange, valueRange = range,
            modifier = Modifier.weight(1f).height(30.dp),
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Yellow, inactiveTrackColor = Color.White.copy(alpha = 0.2f))
        )
    }
}

fun share(context: Context, uri: Uri) {
    val i = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(i, "Condividi foto"))
}
