package com.click.app.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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
import androidx.core.content.ContextCompat
import com.click.app.data.PhotoStore
import com.click.app.film.FilmPreset
import com.click.app.film.Films
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Sheet = Color(0xFF141210)
private val Edge = Color(0xFFE08A3C)

private fun readPermission() =
    if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE

/** Rullino: tutte le foto di Click come un provino di negativi. */
@Composable
fun GalleryScreen(onBack: () -> Unit, onOpen: (Uri) -> Unit) {
    val context = LocalContext.current
    var photos by remember { mutableStateOf<List<Uri>?>(null) }
    var reload by remember { mutableStateOf(0) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { reload++ }
    LaunchedEffect(Unit) {
        if (ContextCompat.checkSelfPermission(context, readPermission()) != PackageManager.PERMISSION_GRANTED) perm.launch(readPermission())
    }
    LaunchedEffect(reload) { photos = PhotoStore.list(context) }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().background(Sheet).safeDrawingPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("‹", color = Color.White, fontSize = 32.sp, modifier = Modifier.clickable(onClick = onBack).padding(horizontal = 12.dp))
            Text("Rullino", color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            photos?.let { Text("${it.size} pose", color = Edge, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(end = 12.dp)) }
        }
        val list = photos
        when {
            list == null -> {}
            list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Ancora nessuna foto.", color = Color.White.copy(alpha = 0.6f))
            }
            else -> LazyVerticalGrid(
                GridCells.Fixed(3),
                Modifier.fillMaxSize().padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(list, key = { _, u -> u.toString() }) { i, uri ->
                    Column {
                        Text(
                            "CLICK 400  ▸ ${list.size - i}",
                            color = Edge, fontFamily = FontFamily.Monospace, fontSize = 8.sp,
                            modifier = Modifier.padding(start = 2.dp, bottom = 2.dp)
                        )
                        val thumb by produceState<Bitmap?>(null, uri) { value = PhotoStore.loadThumb(context, uri) }
                        Box(
                            Modifier.fillMaxWidth().aspectRatio(0.8f).background(Color.Black)
                                .border(1.dp, Color.Black).clickable { onOpen(uri) }
                        ) {
                            thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PresetRow(preset: FilmPreset, stamp: Boolean, onPreset: (FilmPreset) -> Unit, onStamp: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Films.all.forEach { p -> Pill(p.name, strong = p.id == preset.id) { onPreset(p) } }
        Box(Modifier.size(1.dp, 22.dp).background(Color.White.copy(alpha = 0.3f)))
        Pill("Data", strong = stamp, accent = Edge) { onStamp() }
    }
}

@Composable
fun Pill(text: String, strong: Boolean = false, accent: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (strong) accent else Color.White.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(text, color = if (strong) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}
