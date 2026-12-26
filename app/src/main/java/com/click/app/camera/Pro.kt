package com.click.app.camera

import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraMetadata
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.TotalCaptureResult
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2Interop
import androidx.camera.core.Preview
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera

/** Bilanciamento del bianco. */
enum class WhiteBalance(val label: String, val mode: Int) {
    AUTO("Auto", CameraMetadata.CONTROL_AWB_MODE_AUTO),
    SUN("Sole", CameraMetadata.CONTROL_AWB_MODE_DAYLIGHT),
    CLOUD("Nuvoloso", CameraMetadata.CONTROL_AWB_MODE_CLOUDY_DAYLIGHT),
    SHADE("Ombra", CameraMetadata.CONTROL_AWB_MODE_SHADE),
    BULB("Lampadina", CameraMetadata.CONTROL_AWB_MODE_INCANDESCENT),
    NEON("Neon", CameraMetadata.CONTROL_AWB_MODE_FLUORESCENT),
}

/** Impostazioni manuali. iso/shutter null = automatico. */
data class ProSettings(
    val ev: Int = 0,
    val iso: Int? = null,
    val shutterNs: Long? = null,
    val wb: WhiteBalance = WhiteBalance.AUTO,
) {
    val manualExposure get() = iso != null || shutterNs != null
}

/** Valori letti dall'ultimo fotogramma: servono per mostrarli e per partire da lì in manuale. */
object LiveExposure {
    @Volatile var iso: Int = 0
    @Volatile var shutterNs: Long = 0

    val callback = object : CameraCaptureSession.CaptureCallback() {
        override fun onCaptureCompleted(session: CameraCaptureSession, request: CaptureRequest, result: TotalCaptureResult) {
            result.get(CaptureResult.SENSOR_SENSITIVITY)?.let { iso = it }
            result.get(CaptureResult.SENSOR_EXPOSURE_TIME)?.let { shutterNs = it }
        }
    }
}

val ISO_STOPS = listOf(25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 12800)

/** Tempi in secondi, scritti come denominatore (8000 = 1/8000) o negativo per secondi interi (-2 = 2"). */
val SHUTTER_STOPS = listOf(8000, 4000, 2000, 1000, 500, 250, 125, 60, 30, 15, 8, 4, 2, -1, -2, -4)

fun shutterNs(stop: Int): Long = if (stop > 0) 1_000_000_000L / stop else -stop * 1_000_000_000L

fun shutterLabel(ns: Long): String =
    if (ns >= 1_000_000_000L) "${ns / 1_000_000_000L}\"" else "1/${(1_000_000_000L / ns.coerceAtLeast(1)).coerceAtLeast(1)}"

@OptIn(ExperimentalCamera2Interop::class)
class ProControl(private val camera: Camera) {
    private val c2 = Camera2CameraControl.from(camera.cameraControl)
    private val info = Camera2CameraInfo.from(camera.cameraInfo)

    val isoRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
    val shutterRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)

    /** Il telefono permette ISO e tempo manuali su questa fotocamera? */
    val manualSupported: Boolean = run {
        val caps = info.getCameraCharacteristic(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0)
        caps.contains(CameraMetadata.REQUEST_AVAILABLE_CAPABILITIES_MANUAL_SENSOR) && isoRange != null && shutterRange != null
    }

    val isoValues: List<Int> = isoRange?.let { r -> ISO_STOPS.filter { it in r.lower..r.upper } } ?: emptyList()
    val shutterValues: List<Long> = shutterRange?.let { r ->
        SHUTTER_STOPS.map { shutterNs(it) }.filter { it in r.lower..r.upper }
    } ?: emptyList()

    val evRange: IntRange = camera.cameraInfo.exposureState.exposureCompensationRange.let { it.lower..it.upper }
    /** Quanti EV vale un passo di compensazione. */
    val evStep: Float = camera.cameraInfo.exposureState.exposureCompensationStep.toFloat()

    fun apply(s: ProSettings) {
        val b = CaptureRequestOptions.Builder()
        if (s.manualExposure && manualSupported) {
            val iso = s.iso ?: LiveExposure.iso.takeIf { it > 0 } ?: isoValues.getOrElse(isoValues.size / 3) { 200 }
            val sh = s.shutterNs ?: LiveExposure.shutterNs.takeIf { it > 0 } ?: 16_666_666L
            b.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CameraMetadata.CONTROL_AE_MODE_OFF)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, iso)
            b.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, sh)
        }
        if (s.wb != WhiteBalance.AUTO) b.setCaptureRequestOption(CaptureRequest.CONTROL_AWB_MODE, s.wb.mode)
        c2.setCaptureRequestOptions(b.build())
        if (!s.manualExposure && !evRange.isEmpty()) {
            camera.cameraControl.setExposureCompensationIndex(s.ev.coerceIn(evRange))
        }
    }
}

/** Fa leggere all'anteprima ISO e tempo reali di ogni fotogramma. */
@OptIn(ExperimentalCamera2Interop::class)
fun Preview.Builder.withExposureReadout(): Preview.Builder {
    Camera2Interop.Extender(this).setSessionCaptureCallback(LiveExposure.callback)
    return this
}

/**
 * Tangente di metà angolo di campo, in orizzontale e verticale dello schermo (telefono in verticale),
 * a zoom 1×. Serve per tenere il riquadro ✦ agganciato alla scena quando si muove il telefono.
 */
@OptIn(ExperimentalCamera2Interop::class)
fun tanHalfFov(camera: Camera): Pair<Float, Float> {
    return runCatching {
        val info = Camera2CameraInfo.from(camera.cameraInfo)
        val size = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)!!
        val f = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)!!.first()
        val orient = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        // anteprima 4:3: si usa la parte 4:3 del sensore
        val long = maxOf(size.width, size.height)
        val short = minOf(long * 0.75f, minOf(size.width, size.height))
        val (dispX, dispY) = if (orient % 180 != 0) short to long else long to short
        (dispX / 2f / f) to (dispY / 2f / f)
    }.getOrDefault(0.48f to 0.65f)
}
