package com.click.app.camera

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class Motion(
    /** Inclinazione rispetto alla posizione dritta più vicina (verticale o orizzontale), in gradi. */
    val levelError: Float = 0f,
    /** Rotazione del telefono in gradi (0 = verticale dritto, 90 = girato in senso orario). */
    val roll: Float = 0f,
    /** Telefono quasi piatto (puntato in basso o in alto): la livella non ha senso. */
    val flat: Boolean = false,
    val stable: Boolean = false,
    /** Orientamento da dare alla foto salvata (Surface.ROTATION_*). */
    val surfaceRotation: Int = Surface.ROTATION_0,
    /** Quarti di giro del telefono (1 = girato in senso orario): serve a raddrizzare la foto. */
    val quarter: Int = 0,
) {
    val levelOk get() = flat || abs(levelError) < 1.5f
}

class MotionSensors(context: Context) : SensorEventListener {
    private val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val gravitySensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val gyro = sm.getDefaultSensor(Sensor.TYPE_GYROSCOPE)

    private val _state = MutableStateFlow(Motion())
    val state: StateFlow<Motion> = _state

    private var gx = 0f; private var gy = 9.8f; private var gz = 0f
    private var spin = 1f
    private var lastAccel = FloatArray(3)
    private var lastGyroTs = 0L
    private var rotX = 0f
    private var rotY = 0f

    val hasGyro get() = gyro != null

    /** Rotazione accumulata (radianti attorno agli assi x e y del telefono) dall'ultima chiamata. */
    @Synchronized
    fun consumeRotation(): FloatArray {
        val r = floatArrayOf(rotX, rotY)
        rotX = 0f; rotY = 0f
        return r
    }

    fun start() {
        gravitySensor?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        gyro?.let { sm.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
        lastGyroTs = 0L
    }

    fun stop() = sm.unregisterListener(this)

    override fun onSensorChanged(e: SensorEvent) {
        when (e.sensor.type) {
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                val a = if (e.sensor.type == Sensor.TYPE_GRAVITY) 0.5f else 0.15f
                gx += (e.values[0] - gx) * a
                gy += (e.values[1] - gy) * a
                gz += (e.values[2] - gz) * a
                if (gyro == null) {
                    // senza giroscopio: stabilità dalle variazioni dell'accelerometro
                    val d = abs(e.values[0] - lastAccel[0]) + abs(e.values[1] - lastAccel[1]) + abs(e.values[2] - lastAccel[2])
                    spin += (d * 0.3f - spin) * 0.2f
                    e.values.copyInto(lastAccel)
                }
                publish()
            }
            Sensor.TYPE_GYROSCOPE -> {
                if (lastGyroTs != 0L) {
                    val dt = (e.timestamp - lastGyroTs) / 1e9f
                    if (dt in 0f..0.2f) synchronized(this) {
                        rotX += e.values[0] * dt
                        rotY += e.values[1] * dt
                    }
                }
                lastGyroTs = e.timestamp
                val m = sqrt(e.values[0] * e.values[0] + e.values[1] * e.values[1] + e.values[2] * e.values[2])
                spin += (m - spin) * 0.2f
            }
        }
    }

    private fun publish() {
        val roll = Math.toDegrees(atan2(-gx.toDouble(), gy.toDouble())).toFloat()
        val flat = hypot(gx, gy) < 4f
        val quarter = (roll / 90f).roundToInt()
        val err = roll - quarter * 90f
        val rot = when (((quarter % 4) + 4) % 4) {
            1 -> Surface.ROTATION_270
            2 -> Surface.ROTATION_180
            3 -> Surface.ROTATION_90
            else -> Surface.ROTATION_0
        }
        val prev = _state.value
        _state.value = Motion(
            levelError = err,
            roll = roll,
            flat = flat,
            stable = spin < 0.12f,
            surfaceRotation = if (flat) prev.surfaceRotation else rot,
            quarter = if (flat) prev.quarter else ((quarter % 4) + 4) % 4,
        )
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
