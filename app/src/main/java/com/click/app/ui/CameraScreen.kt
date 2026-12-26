package com.click.app.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Size
import android.view.View
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.click.app.camera.FrameAnalyzer
import com.click.app.camera.FrameResult
import com.click.app.camera.LiveExposure
import com.click.app.camera.MotionSensors
import com.click.app.camera.ProControl
import com.click.app.camera.ProSettings
import com.click.app.camera.WhiteBalance
import com.click.app.camera.shutterLabel
import com.click.app.camera.tanHalfFov
import com.click.app.camera.withExposureReadout
import com.click.app.data.PhotoStore
import com.click.app.data.ShotOptions
import com.click.app.engine.Box
import com.click.app.film.EditSpec
import com.click.app.film.Films
import com.click.app.poses.Poses
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.hypot

/** Tempo che l'inquadratura deve restare verde e ferma prima dello scatto automatico. */
private const val HOLD_MS = 800f
/** Se non tocchi il riquadro proposto, si blocca da solo dopo questo tempo. */
private const val AUTO_LOCK_MS = 2500L

enum class Format(val label: String, val region: Box) {
    R34("3:4", Box.FULL),
    R11("1:1", Box(0f, 0.125f, 1f, 0.875f)),
    R916("9:16", Box(0.125f, 0f, 0.875f, 1f));

    fun next() = entries[(ordinal + 1) % entries.size]
}

private enum class Panel { NONE, PRO, LOOK }
private enum class Drag { NONE, RESIZE, MOVE, POSE }

private fun Box.shift(dx: Float, dy: Float) = Box(l + dx, t + dy, r + dx, b + dy)
private fun Box.scaleAround(k: Float) = Box(0.5f + (l - 0.5f) * k, 0.5f + (t - 0.5f) * k, 0.5f + (r - 0.5f) * k, 0.5f + (b - 0.5f) * k)

@Composable
fun CameraScreen(onGallery: () -> Unit, onEdit: (Uri) -> Unit) {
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
        CameraContent(onGallery, onEdit)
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
private fun CameraContent(onGallery: () -> Unit, onEdit: (Uri) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { Prefs(context) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val main = remember { ContextCompat.getMainExecutor(context) }

    // impostazioni ricordate
    var auto by remember { mutableStateOf(prefs.autoShot) }
    var grid by remember { mutableStateOf(prefs.grid) }
    var format by remember { mutableStateOf(Format.entries.firstOrNull { it.label == prefs.format } ?: Format.R34) }
    var preset by remember { mutableStateOf(Films.byId(prefs.preset)) }
    var dateStamp by remember { mutableStateOf(prefs.dateStamp) }
    // letti con 'by' così i cicli e i gesti vedono sempre il valore attuale
    val region by rememberUpdatedState(format.region)

    // fotocamera
    var front by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var analyzer by remember { mutableStateOf<FrameAnalyzer?>(null) }
    var result by remember { mutableStateOf<FrameResult?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }

    // guida ✦
    var coach by remember { mutableStateOf(Coach.IDLE) }
    var frame by remember { mutableStateOf<Box?>(null) }
    var proposedAt by remember { mutableLongStateOf(0L) }
    var touching by remember { mutableStateOf(false) }
    var aligned by remember { mutableStateOf(false) }
    var zooming by remember { mutableStateOf(false) }
    var nothing by remember { mutableStateOf(false) }
    var polaroid by remember { mutableStateOf<ImageBitmap?>(null) }

    // scatto
    var busy by remember { mutableStateOf(false) }
    var lastShot by remember { mutableLongStateOf(0L) }
    var thumb by remember { mutableStateOf<Bitmap?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    val flash = remember { Animatable(0f) }

    // pannelli, pose, controlli manuali
    var panel by remember { mutableStateOf(Panel.NONE) }
    var showPoses by remember { mutableStateOf(false) }
    var poseId by remember { mutableStateOf<String?>(null) }
    var poseMirror by remember { mutableStateOf(false) }
    var poseScale by remember { mutableFloatStateOf(0.8f) }
    var poseOffset by remember { mutableStateOf(Offset.Zero) }
    var proSettings by remember { mutableStateOf(ProSettings()) }

    val sensors = remember { MotionSensors(context) }
    DisposableEffect(Unit) {
        sensors.start()
        onDispose { sensors.stop() }
    }
    val motion by sensors.state.collectAsStateWithLifecycle()

    val ratio43 = remember {
        ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY).build()
    }
    val imageCaptureFor = remember(front) {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setResolutionSelector(ratio43)
            .build()
    }
    val imageCapture by rememberUpdatedState(imageCaptureFor)
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    DisposableEffect(lifecycleOwner, front) {
        val analysisExecutor = Executors.newSingleThreadExecutor()
        val an = FrameAnalyzer { r -> main.execute { result = r } }
        an.region = region
        an.mirror = front
        analyzer = an
        val future = ProcessCameraProvider.getInstance(context)
        var provider: ProcessCameraProvider? = null
        future.addListener({
            try {
                val p = future.get()
                provider = p
                val preview = Preview.Builder().setResolutionSelector(ratio43).withExposureReadout().build()
                preview.setSurfaceProvider(previewView.surfaceProvider)
                val analysis = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                            .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                            .build()
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(analysisExecutor, an)
                p.unbindAll()
                val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                camera = p.bindToLifecycle(lifecycleOwner, selector, preview, imageCaptureFor, analysis)
                zoom = 1f
            } catch (e: Exception) {
                Toast.makeText(context, "Fotocamera non disponibile: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }, main)
        onDispose {
            provider?.unbindAll()
            an.close()
            analysisExecutor.shutdown()
        }
    }
    LaunchedEffect(format, analyzer) { analyzer?.region = region }

    val pro = remember(camera) { camera?.let { runCatching { ProControl(it) }.getOrNull() } }
    LaunchedEffect(pro, proSettings) { runCatching { pro?.apply(proSettings) } }
    val fov by rememberUpdatedState(remember(camera) { camera?.let { tanHalfFov(it) } ?: (0.48f to 0.65f) })

    // anteprima con i colori del look scelto
    LaunchedEffect(preset) {
        if (preset.isNone) previewView.setLayerType(View.LAYER_TYPE_NONE, null)
        else previewView.setLayerType(View.LAYER_TYPE_HARDWARE, Paint().apply { colorFilter = ColorMatrixColorFilter(preset.matrix) })
    }

    // miniatura dell'ultima foto del rullino
    LaunchedEffect(Unit) {
        PhotoStore.list(context).firstOrNull()?.let { thumb = PhotoStore.loadThumb(context, it, 200) }
    }

    fun maxZoom() = camera?.cameraInfo?.zoomState?.value?.maxZoomRatio ?: 1f
    fun minZoom() = camera?.cameraInfo?.zoomState?.value?.minZoomRatio ?: 1f

    fun setZoom(z: Float) {
        val cam = camera ?: return
        val old = zoom
        val c = z.coerceIn(minZoom(), maxZoom())
        cam.cameraControl.setZoomRatio(c)
        zoom = c
        // il riquadro resta sulla stessa porzione di scena
        frame = frame?.scaleAround(c / old)
    }

    fun resetCoach() {
        coach = Coach.IDLE
        frame = null
        aligned = false
        zooming = false
        polaroid = null
    }

    fun scan() {
        nothing = false
        if (coach != Coach.IDLE) {
            resetCoach()
            setZoom(1f)
        }
        coach = Coach.SCANNING
        // un attimo perché lo zoom torni a 1× prima di analizzare
        scope.launch { delay(250); analyzer?.requestScan() }
    }

    fun shoot() {
        if (busy) return
        busy = true
        lastShot = SystemClock.elapsedRealtime()
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch { flash.snapTo(0.75f); flash.animateTo(0f, tween(260)) }
        val usedFrame = frame?.takeIf { coach == Coach.LOCKED || coach == Coach.PROPOSED }
        val spec = EditSpec(preset = preset, date = dateStamp)
        val opts = ShotOptions(region, usedFrame, if (front) -motion.quarter else motion.quarter, spec)
        scope.launch {
            try {
                val saved = PhotoStore.shoot(context, imageCapture, opts)
                thumb = saved.thumb
                LastShot.set(saved.uri, saved.negative, spec)
                if (usedFrame != null) {
                    // come Framed: dopo la foto guidata si apre l'editor
                    resetCoach()
                    setZoom(1f)
                    onEdit(saved.uri)
                }
            } catch (e: Throwable) {
                Toast.makeText(context, "Foto non salvata: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                busy = false
            }
        }
    }

    // risposta alla ricerca ✦
    LaunchedEffect(result) {
        val r = result ?: return@LaunchedEffect
        if (r.scanDone && coach == Coach.SCANNING) {
            val s = r.scan
            if (s != null) {
                frame = s
                coach = Coach.PROPOSED
                proposedAt = SystemClock.elapsedRealtime()
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } else {
                coach = Coach.IDLE
                nothing = true
            }
        }
    }

    // ciclo a ogni fotogramma: aggancio del riquadro alla scena, zoom automatico, scatto automatico
    LaunchedEffect(Unit) {
        var centeredSince = 0L
        var zoomTarget = 0f
        var readySince = 0L
        while (true) {
            withFrameNanos { }
            val now = SystemClock.elapsedRealtime()
            val rot = sensors.consumeRotation()
            var f = frame

            if (coach == Coach.PROPOSED && !touching && now - proposedAt > AUTO_LOCK_MS) coach = Coach.LOCKED

            if (coach == Coach.LOCKED && f != null) {
                // il telefono gira → la scena scorre nell'anteprima → il riquadro la segue
                val sign = if (front) -1f else 1f
                val dx = sign * rot[1] * zoom / (2f * fov.first) / region.w
                val dy = sign * rot[0] * zoom / (2f * fov.second) / region.h
                f = f.shift(dx, dy)
                frame = f
                if (f.cx !in -0.4f..1.4f || f.cy !in -0.4f..1.4f) {
                    resetCoach()
                    continue
                }
                val d = hypot(f.cx - 0.5f, f.cy - 0.5f)
                val atMax = zoom >= maxZoom() * 0.98f
                if (zoomTarget > 0f) {
                    // zoom graduale verso il riquadro
                    if (zoom < zoomTarget * 0.99f && !atMax && d < 0.12f) {
                        setZoom(minOf(zoomTarget, zoom * 1.035f))
                    } else {
                        zoomTarget = 0f
                        zooming = false
                    }
                } else if (d < 0.045f && f.w < 0.85f && !atMax) {
                    if (centeredSince == 0L) centeredSince = now
                    if (now - centeredSince > 350) {
                        zoomTarget = minOf(maxZoom(), zoom * 0.92f / f.w)
                        zooming = true
                        centeredSince = 0L
                    }
                } else centeredSince = 0L
                aligned = d < 0.06f && (f.w >= 0.84f || atMax) && !zooming
            } else {
                aligned = false
                centeredSince = 0L
                zoomTarget = 0f
            }

            // scatto automatico
            val ready = auto && coach == Coach.LOCKED && aligned && motion.levelOk && motion.stable && !busy && now - lastShot > 2000
            if (ready) {
                if (readySince == 0L) readySince = now
                progress = ((now - readySince) / HOLD_MS).coerceAtMost(1f)
                if (progress >= 1f) { shoot(); readySince = 0L; progress = 0f }
            } else {
                readySince = 0L
                progress = 0f
            }
        }
    }

    // polaroid "cosa vede Click": il contenuto del riquadro
    LaunchedEffect(coach) {
        if (coach == Coach.PROPOSED || coach == Coach.LOCKED) {
            while (true) {
                val f = frame
                val b = previewView.bitmap
                if (f != null && b != null) {
                    val r = f.toPx(region, b.width.toFloat(), b.height.toFloat())
                    val x = r.left.toInt().coerceIn(0, b.width - 2)
                    val y = r.top.toInt().coerceIn(0, b.height - 2)
                    val w = r.width.toInt().coerceIn(1, b.width - x)
                    val h = r.height.toInt().coerceIn(1, b.height - y)
                    polaroid = Bitmap.createBitmap(b, x, y, w, h).asImageBitmap()
                }
                delay(450)
            }
        } else polaroid = null
    }

    val pose = Poses.byId(poseId)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // barra in alto
            Row(
                Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SmallChip(format.label + " ▾", on = false) {
                    format = format.next(); prefs.format = format.label
                    resetCoach()
                }
                SmallChip(if (auto) "AUTO" else "AUTO off", on = auto, onColor = Good) {
                    auto = !auto; prefs.autoShot = auto
                    Toast.makeText(context, if (auto) "Scatto automatico attivo" else "Scatto automatico disattivato", Toast.LENGTH_SHORT).show()
                }
                GridChip(on = grid) { grid = !grid; prefs.grid = grid }
                Spacer(Modifier.weight(1f))
                ScoreBadge(result?.score)
            }

            // anteprima
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clipToBounds()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val w = size.width.toFloat()
                            val h = size.height.toFloat()
                            val f = frame
                            val fr = f?.toPx(region, w, h)
                            val handleR = 36.dp.toPx()
                            var mode = when {
                                coach == Coach.PROPOSED && fr != null && (down.position - fr.bottomRight).getDistance() < handleR -> Drag.RESIZE
                                coach == Coach.PROPOSED && fr != null && fr.contains(down.position) -> Drag.MOVE
                                poseId != null -> Drag.POSE
                                else -> Drag.NONE
                            }
                            if (mode == Drag.RESIZE || mode == Drag.MOVE) touching = true
                            var moved = 0f
                            var multi = false
                            while (true) {
                                val ev = awaitPointerEvent()
                                val pressed = ev.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    multi = true
                                    val z = ev.calculateZoom()
                                    if (z != 1f) setZoom(zoom * z)
                                    ev.changes.forEach { it.consume() }
                                    continue
                                }
                                val c = pressed.first()
                                val d = c.positionChange()
                                moved += abs(d.x) + abs(d.y)
                                val cur = frame
                                when (mode) {
                                    Drag.RESIZE -> if (cur != null) {
                                        val px = (c.position.x / w - region.l) / region.w
                                        val py = (c.position.y / h - region.t) / region.h
                                        val s = maxOf(px - cur.l, py - cur.t).coerceIn(0.12f, minOf(1f - cur.l, 1f - cur.t))
                                        frame = Box(cur.l, cur.t, cur.l + s, cur.t + s)
                                    }
                                    Drag.MOVE -> if (cur != null) {
                                        val dx = d.x / w / region.w
                                        val dy = d.y / h / region.h
                                        val nx = dx.coerceIn(-cur.l, 1f - cur.r)
                                        val ny = dy.coerceIn(-cur.t, 1f - cur.b)
                                        frame = cur.shift(nx, ny)
                                    }
                                    Drag.POSE -> poseOffset += Offset(d.x / (w * region.w), d.y / (h * region.h))
                                    Drag.NONE -> {}
                                }
                                c.consume()
                            }
                            if (mode == Drag.RESIZE || mode == Drag.MOVE) {
                                // "si blocca quando lasci"
                                touching = false
                                coach = Coach.LOCKED
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            } else if (!multi && moved < 12f) {
                                // tocco semplice: messa a fuoco
                                val pt = previewView.meteringPointFactory.createPoint(down.position.x, down.position.y)
                                camera?.cameraControl?.startFocusAndMetering(
                                    FocusMeteringAction.Builder(pt).setAutoCancelDuration(3, TimeUnit.SECONDS).build()
                                )
                            }
                            mode = Drag.NONE
                        }
                    }
            ) {
                AndroidView({ previewView }, Modifier.fillMaxSize())

                // sagoma della posa
                if (pose != null) {
                    Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = 0.55f }) {
                        val rr = regionRect(region)
                        val hPerson = minOf(rr.height * poseScale / poseHeight(pose), rr.width * 0.95f * poseScale / 0.8f / poseWidth(pose))
                        drawPose(
                            pose,
                            cx = rr.center.x + poseOffset.x * rr.width,
                            bottom = rr.bottom - rr.height * 0.03f + poseOffset.y * rr.height,
                            height = hPerson,
                            mirror = poseMirror,
                        )
                    }
                }

                GuideOverlay(motion, grid, region, coach, frame, aligned, Modifier.fillMaxSize())

                // comandi della posa
                if (pose != null) {
                    Row(
                        Modifier.align(Alignment.TopCenter).padding(8.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        RoundBtn("⇋") { poseMirror = !poseMirror }
                        RoundBtn("−") { poseScale = (poseScale - 0.1f).coerceAtLeast(0.3f) }
                        RoundBtn("+") { poseScale = (poseScale + 0.1f).coerceAtMost(1.2f) }
                        RoundBtn("✕") { poseId = null; poseOffset = Offset.Zero }
                    }
                }

                val r = result
                if (r != null && (r.tooDark || r.tooBright) && pose == null) {
                    Text(
                        if (r.tooBright) "☀" else "◐", color = Hint, fontSize = 20.sp,
                        modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
                            .background(Color.Black.copy(alpha = 0.45f), CircleShape).padding(horizontal = 9.dp, vertical = 3.dp)
                    )
                }

                // polaroid: cosa vede Click
                polaroid?.let { img ->
                    Column(
                        Modifier.align(Alignment.TopEnd).padding(10.dp).rotate(5f)
                            .background(Color(0xFFFAF8F3)).padding(start = 5.dp, end = 5.dp, top = 5.dp, bottom = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Image(
                            img, null, Modifier.size(78.dp), contentScale = ContentScale.Crop,
                            colorFilter = if (preset.isNone) null else ColorFilter.colorMatrix(ColorMatrix(preset.matrix))
                        )
                        Text("Cosa vede Click", color = Color(0xFF2A241E), fontSize = 8.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 3.dp))
                    }
                }

                // pannelli sopra la barra dello zoom
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    when (panel) {
                        Panel.PRO -> pro?.let { ProPanel(it, proSettings) { s -> proSettings = s } }
                        Panel.LOOK -> Column(Modifier.background(Color.Black.copy(alpha = 0.55f))) {
                            PresetRow(preset, dateStamp,
                                onPreset = { preset = it; prefs.preset = it.id },
                                onStamp = { dateStamp = !dateStamp; prefs.dateStamp = dateStamp })
                        }
                        Panel.NONE -> {}
                    }
                    ZoomChips(zoom, minZoom(), maxZoom()) { setZoom(it) }
                }

                if (flash.value > 0f) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = flash.value)))
            }

            // suggerimento
            Text(
                hintFor(coach, frame, aligned, zooming, motion, nothing),
                color = if (aligned) Good else Hint, fontSize = 13.sp,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )

            // strumenti
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Pill(if (pose != null) "Posa: ${pose.name}" else "Pose", strong = pose != null) { showPoses = true }
                Pill(if (proSettings.manualExposure) "Pro ●" else "Pro", strong = panel == Panel.PRO) {
                    panel = if (panel == Panel.PRO) Panel.NONE else Panel.PRO
                }
                Pill("Look: ${preset.name}", strong = panel == Panel.LOOK) {
                    panel = if (panel == Panel.LOOK) Panel.NONE else Panel.LOOK
                }
                Pill("⟲ ${if (front) "Davanti" else "Dietro"}") {
                    front = !front
                    resetCoach()
                    proSettings = ProSettings()
                }
            }

            Spacer(Modifier.weight(1f))
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 28.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // rullino
                Box(
                    Modifier.size(54.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color.White.copy(alpha = 0.12f))
                        .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .clickable(onClick = onGallery)
                ) {
                    thumb?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                Shutter(progress = progress, auto = auto, onClick = { shoot() })
                // ✦
                val active = coach != Coach.IDLE
                Box(
                    Modifier.size(54.dp).clip(CircleShape)
                        .background(if (active) Hint else Hint.copy(alpha = 0.22f))
                        .clickable { scan() },
                    contentAlignment = Alignment.Center
                ) { Text("✦", color = if (active) Color.Black else Hint, fontSize = 24.sp) }
            }
            Spacer(Modifier.weight(1f))
        }
    }

    if (showPoses) {
        PosePicker(poseId, onPick = { p ->
            poseId = p?.id
            poseOffset = Offset.Zero
            showPoses = false
        }, onDismiss = { showPoses = false })
    }
}

/** Pulsanti .5× 1× 2× 4× 8× come in Framed (solo quelli che il telefono permette). */
@Composable
private fun ZoomChips(zoom: Float, min: Float, max: Float, onZoom: (Float) -> Unit) {
    val stops = listOf(0.5f, 1f, 2f, 4f, 8f).filter { it >= min - 0.01f && it <= max + 0.01f }
    val nearest = stops.minByOrNull { abs(it - zoom) }
    Row(
        Modifier.fillMaxWidth().padding(bottom = 10.dp, top = 6.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = 0.45f)).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            stops.forEach { s ->
                val sel = s == nearest
                val label = if (sel && abs(zoom - s) > 0.05f) String.format(Locale.US, "%.1f×", zoom)
                else if (s < 1f) ".5×" else "${s.toInt()}×"
                Box(
                    Modifier.size(if (sel) 38.dp else 32.dp).clip(CircleShape)
                        .background(if (sel) Color.Black.copy(alpha = 0.6f) else Color.Transparent)
                        .clickable { onZoom(s) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = if (sel) Hint else Color.White, fontSize = if (sel) 11.sp else 10.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

/** Controlli manuali: compensazione, ISO, tempo, bilanciamento del bianco. */
@Composable
private fun ProPanel(pro: ProControl, s: ProSettings, onChange: (ProSettings) -> Unit) {
    var tab by remember { mutableStateOf(0) }
    var live by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            val iso = LiveExposure.iso
            val sh = LiveExposure.shutterNs
            live = if (iso > 0 && sh > 0) "${shutterLabel(sh)}   ISO $iso" else ""
            delay(300)
        }
    }
    val tabs = buildList {
        add("EV")
        if (pro.manualSupported) { add("ISO"); add("Tempo") }
        add("Bianco")
    }
    Column(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.6f)).padding(horizontal = 14.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (s.manualExposure) "MANUALE" else "AUTO", color = if (s.manualExposure) Hint else Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(10.dp))
            Text(live, color = Color.White.copy(alpha = 0.8f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.weight(1f))
            tabs.forEachIndexed { i, t ->
                Text(
                    t, color = if (i == tab) Hint else Color.White.copy(alpha = 0.7f), fontSize = 12.sp,
                    fontWeight = if (i == tab) FontWeight.Bold else FontWeight.Normal,
                    modifier = Modifier.clickable { tab = i }.padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
            Text("A", color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 4.dp).clip(CircleShape).background(Color.White).clickable { onChange(ProSettings()) }
                    .padding(horizontal = 7.dp, vertical = 2.dp))
        }
        val sliderColors = SliderDefaults.colors(thumbColor = Hint, activeTrackColor = Hint, inactiveTrackColor = Color.White.copy(alpha = 0.25f))
        when (tabs.getOrNull(tab)) {
            "EV" -> {
                val range = pro.evRange
                if (range.first == range.last) Text("Compensazione non disponibile", color = Color.White, fontSize = 12.sp)
                else Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = s.ev.toFloat(), onValueChange = { onChange(ProSettings(ev = it.toInt(), wb = s.wb)) },
                        valueRange = range.first.toFloat()..range.last.toFloat(), steps = (range.last - range.first - 1).coerceAtLeast(0),
                        modifier = Modifier.weight(1f), colors = sliderColors
                    )
                    Text(String.format(Locale.US, "%+.1f", s.ev * pro.evStep), color = Color.White, fontSize = 12.sp, modifier = Modifier.width(44.dp))
                }
            }
            "ISO" -> if (pro.isoValues.isEmpty()) Text("ISO manuale non disponibile", color = Color.White, fontSize = 12.sp) else {
                val values = pro.isoValues
                val cur = s.iso ?: values.minByOrNull { abs(it - LiveExposure.iso) } ?: values.first()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = values.indexOf(cur).coerceAtLeast(0).toFloat(),
                        onValueChange = { onChange(s.copy(iso = values[it.toInt().coerceIn(0, values.size - 1)])) },
                        valueRange = 0f..(values.size - 1).toFloat(), steps = (values.size - 2).coerceAtLeast(0),
                        modifier = Modifier.weight(1f), colors = sliderColors
                    )
                    Text("ISO $cur", color = Color.White, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                }
            }
            "Tempo" -> if (pro.shutterValues.isEmpty()) Text("Tempo manuale non disponibile", color = Color.White, fontSize = 12.sp) else {
                val values = pro.shutterValues
                val cur = s.shutterNs ?: values.minByOrNull { abs(it - LiveExposure.shutterNs) } ?: values.first()
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Slider(
                        value = values.indexOf(cur).coerceAtLeast(0).toFloat(),
                        onValueChange = { onChange(s.copy(shutterNs = values[it.toInt().coerceIn(0, values.size - 1)])) },
                        valueRange = 0f..(values.size - 1).toFloat(), steps = (values.size - 2).coerceAtLeast(0),
                        modifier = Modifier.weight(1f), colors = sliderColors
                    )
                    Text(shutterLabel(cur), color = Color.White, fontSize = 12.sp, modifier = Modifier.width(64.dp))
                }
            }
            else -> Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                WhiteBalance.entries.forEach { wb -> Pill(wb.label, strong = wb == s.wb, accent = Hint) { onChange(s.copy(wb = wb)) } }
            }
        }
    }
}

@Composable
private fun SmallChip(text: String, on: Boolean, onColor: Color = Color.White, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(50))
            .background(if (on) onColor else Color.White.copy(alpha = 0.15f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(text, color = if (on) Color.Black else Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun RoundBtn(text: String, onClick: () -> Unit) {
    Box(
        Modifier.size(34.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(text, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold) }
}

@Composable
private fun GridChip(on: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(32.dp).clip(RoundedCornerShape(50))
            .background(if (on) Color.White.copy(alpha = 0.3f) else Color.White.copy(alpha = 0.1f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(Modifier.size(15.dp)) {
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
        Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val color = when {
            score == null -> Color.White.copy(alpha = 0.5f)
            shown >= 7.5f -> Good
            shown >= 5f -> Hint
            else -> Color(0xFFFF8A65)
        }
        Canvas(Modifier.width(46.dp).height(5.dp)) {
            drawLine(Color.White.copy(alpha = 0.2f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height, StrokeCap.Round)
            if (score != null) drawLine(color, Offset(0f, size.height / 2), Offset(size.width * shown / 10f, size.height / 2), size.height, StrokeCap.Round)
        }
        Spacer(Modifier.width(6.dp))
        Text(if (score == null) "–" else String.format(Locale.US, "%.1f", shown), color = color, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

/** Pulsante di scatto; l'anello si riempie durante il conto alla rovescia dello scatto automatico. */
@Composable
private fun Shutter(progress: Float, auto: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(82.dp), contentAlignment = Alignment.Center) {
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
        Box(Modifier.size(64.dp).clip(CircleShape).background(Color.White).clickable(onClick = onClick))
    }
}
