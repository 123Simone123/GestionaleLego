package com.click.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.click.app.camera.FrameAnalyzer
import com.click.app.camera.FrameResult
import com.click.app.camera.MotionSensors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Tempo che l'inquadratura deve restare verde e ferma prima dello scatto automatico. */
private const val HOLD_MS = 900f
/** Pausa minima tra due scatti automatici. */
private const val COOLDOWN_MS = 2500L

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    fun hasCamera() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var granted by remember { mutableStateOf(hasCamera()) }
    var asked by remember { mutableStateOf(false) }
    val perms = buildList {
        add(Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }.toTypedArray()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = hasCamera()
        asked = true
    }
    LaunchedEffect(Unit) { if (!granted) launcher.launch(perms) }

    if (granted) {
        CameraContent()
    } else {
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                Text("Click ha bisogno della fotocamera.", color = Color.White)
                if (asked) {
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = { launcher.launch(perms) }) { Text("Consenti") }
                }
            }
        }
    }
}

@Composable
private fun CameraContent() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val main = remember { ContextCompat.getMainExecutor(context) }

    var auto by remember { mutableStateOf(prefs.autoShot) }
    var grid by remember { mutableStateOf(prefs.grid) }
    var result by remember { mutableStateOf<FrameResult?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var busy by remember { mutableStateOf(false) }
    var lastShot by remember { mutableLongStateOf(0L) }
    var thumb by remember { mutableStateOf<ImageBitmap?>(null) }
    var lastPhoto by remember { mutableStateOf<Uri?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val flash = remember { Animatable(0f) }

    val sensors = remember { MotionSensors(context) }
    DisposableEffect(Unit) {
        sensors.start()
        onDispose { sensors.stop() }
    }
    val motion by sensors.state.collectAsStateWithLifecycle()

    val ratio43 = remember {
        ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .build()
    }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(ratio43)
            .build()
    }
    LaunchedEffect(motion.surfaceRotation) { imageCapture.targetRotation = motion.surfaceRotation }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val analyzer = FrameAnalyzer { r -> main.execute { result = r } }
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().setResolutionSelector(ratio43).build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(
                                ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                            )
                            .build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor, analyzer)
                p.unbindAll()
                camera = p.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture, analysis)
                zoom = 1f
            } catch (e: Exception) {
                Toast.makeText(context, "Fotocamera non disponibile: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, main)
        onDispose {
            provider?.unbindAll()
            analyzer.close()
            analysisExecutor.shutdown()
        }
    }

    fun setZoom(z: Float) {
        val cam = camera ?: return
        val zs = cam.cameraInfo.zoomState.value
        val c = z.coerceIn(zs?.minZoomRatio ?: 1f, zs?.maxZoomRatio ?: 1f)
        cam.cameraControl.setZoomRatio(c)
        zoom = c
    }

    fun shoot() {
        if (busy) return
        busy = true
        lastShot = SystemClock.elapsedRealtime()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch { flash.snapTo(0.75f); flash.animateTo(0f, tween(260)) }
        savePhoto(context, imageCapture,
            onSaved = { uri ->
                busy = false
                lastPhoto = uri
                scope.launch { thumb = loadThumb(context, uri) }
            },
            onError = { msg ->
                busy = false
                Toast.makeText(context, "Foto non salvata: $msg", Toast.LENGTH_SHORT).show()
            })
    }

    // scatto automatico: inquadratura verde, telefono dritto e fermo per HOLD_MS
    val autoNow by rememberUpdatedState(auto)
    val resultNow by rememberUpdatedState(result)
    val motionNow by rememberUpdatedState(motion)
    LaunchedEffect(Unit) {
        var since = 0L
        while (true) {
            delay(50)
            val now = SystemClock.elapsedRealtime()
            val g = resultNow?.guidance
            val ready = autoNow && g != null && g.aligned && motionNow.levelOk && motionNow.stable &&
                !busy && now - lastShot > COOLDOWN_MS
            if (ready) {
                if (since == 0L) since = now
                progress = ((now - since) / HOLD_MS).coerceAtMost(1f)
                if (progress >= 1f) { shoot(); since = 0L; progress = 0f }
            } else {
                since = 0L
                progress = 0f
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // barra in alto: scatto automatico, griglia, voto
            Row(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Chip(if (auto) "AUTO" else "AUTO OFF", on = auto) {
                    auto = !auto
                    prefs.autoShot = auto
                    Toast.makeText(context, if (auto) "Scatto automatico attivo" else "Scatto automatico disattivato", Toast.LENGTH_SHORT).show()
                }
                GridChip(on = grid) { grid = !grid; prefs.grid = grid }
                Spacer(Modifier.weight(1f))
                ScoreBadge(result?.score)
            }

            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clipToBounds()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, _, z, _ -> if (z != 1f) setZoom(zoom * z) }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { setZoom(1f) },
                            onTap = { off ->
                                val g = result?.guidance
                                val inRect = g != null &&
                                    off.x / size.width in g.target.l..g.target.r &&
                                    off.y / size.height in g.target.t..g.target.b
                                if (g != null && g.wantsZoom && inRect) {
                                    setZoom(zoom / g.target.w)
                                } else {
                                    val pt = previewView.meteringPointFactory.createPoint(off.x, off.y)
                                    camera?.cameraControl?.startFocusAndMetering(
                                        FocusMeteringAction.Builder(pt).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                                    )
                                }
                            }
                        )
                    }
            ) {
                AndroidView({ previewView }, Modifier.fillMaxSize())
                GuideOverlay(result, motion, grid, Modifier.fillMaxSize())
                val r = result
                if (r != null && (r.tooDark || r.tooBright)) {
                    Text(
                        if (r.tooBright) "☀" else "◐",
                        color = Hint, fontSize = 22.sp,
                        modifier = Modifier.align(Alignment.TopStart).padding(12.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (flash.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flash.value)))
            }

            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // ultima foto
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .clickable(enabled = lastPhoto != null) { lastPhoto?.let { openPhoto(context, it) } }
                ) {
                    thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Shutter(progress = progress, auto = auto, onClick = { shoot() })
                Box(
                    Modifier.size(56.dp).clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.12f))
                        .clickable { setZoom(1f) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(String.format(Locale.US, "%.1f×", zoom), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.weight(1f))
        }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (on) Good else Color.White.copy(alpha = 0.15f))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    ) {
        Text(text, color = if (on) Color.Black else Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun GridChip(on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(RoundedCornerShape(50))
            .background(if (on) Color.White.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(16.dp)) {
            val c = if (on) Color.White else Color.White.copy(alpha = 0.6f)
            val s = 1.5.dp.toPx()
            drawRect(c, style = Stroke(s))
            for (i in 1..2) {
                drawLine(c, Offset(size.width * i / 3f, 0f), Offset(size.width * i / 3f, size.height), s)
                drawLine(c, Offset(0f, size.height * i / 3f), Offset(size.width, size.height * i / 3f), s)
            }
        }
    }
}

/** Voto 1–10 con una barretta colorata. */
@Composable
private fun ScoreBadge(score: Float?) {
    val shown by animateFloatAsState(score ?: 0f, tween(300), label = "score")
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val color = when {
            score == null -> Color.White.copy(alpha = 0.5f)
            shown >= 7.5f -> Good
            shown >= 5f -> Hint
            else -> Color(0xFFFF8A65)
        }
        Canvas(Modifier.width(54.dp).height(6.dp)) {
            drawLine(Color.White.copy(alpha = 0.2f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height, StrokeCap.Round)
            if (score != null) drawLine(color, Offset(0f, size.height / 2), Offset(size.width * shown / 10f, size.height / 2), size.height, StrokeCap.Round)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (score == null) "–" else String.format(Locale.US, "%.1f", shown),
            color = color, fontSize = 16.sp, fontWeight = FontWeight.Bold
        )
    }
}

/** Pulsante di scatto; l'anello si riempie durante il conto alla rovescia dello scatto automatico. */
@Composable
private fun Shutter(progress: Float, auto: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val sw = 5.dp.toPx()
            drawCircle(Color.White, size.minDimension / 2 - sw / 2, style = Stroke(sw))
            if (auto && progress > 0f) {
                drawArc(
                    Good, -90f, 360f * progress, false,
                    topLeft = Offset(sw / 2, sw / 2),
                    size = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw),
                    style = Stroke(sw, cap = StrokeCap.Round)
                )
            }
        }
        Box(Modifier.size(66.dp).clip(CircleShape).background(Color.White).clickable(onClick = onClick))
    }
}

private fun savePhoto(context: Context, capture: ImageCapture, onSaved: (Uri) -> Unit, onError: (String) -> Unit) {
    val name = "Click_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, name)
        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Click")
    }
    val opts = ImageCapture.OutputFileOptions.Builder(
        context.contentResolver, MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values
    ).build()
    capture.takePicture(opts, ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
        override fun onImageSaved(output: ImageCapture.OutputFileResults) {
            val uri = output.savedUri
            if (uri != null) onSaved(uri) else onError("percorso sconosciuto")
        }

        override fun onError(exception: ImageCaptureException) = onError(exception.message ?: "errore")
    })
}

private suspend fun loadThumb(context: Context, uri: Uri): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.contentResolver.loadThumbnail(uri, Size(240, 240), null).asImageBitmap()
        } else {
            context.contentResolver.openInputStream(uri)?.use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 16 })
            }?.asImageBitmap()
        }
    }.getOrNull()
}

private fun openPhoto(context: Context, uri: Uri) {
    try {
        context.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "image/jpeg").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        )
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "Nessuna app per aprire la foto", Toast.LENGTH_SHORT).show()
    }
}
