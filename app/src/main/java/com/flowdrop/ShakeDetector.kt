package com.flowdrop

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import kotlin.math.sqrt

/** Detects a deliberate shake using the accelerometer. Low-cost: SENSOR_DELAY_GAME, no allocations per event. */
class ShakeDetector(context: Context, private val onShake: () -> Unit) : SensorEventListener {

    private val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val accelerometer = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private var lastShakeAt = 0L
    private var shakeCount = 0
    private var firstShakeAt = 0L

    fun start() {
        accelerometer?.let { sensorManager.registerListener(this, it, SensorManager.SENSOR_DELAY_GAME) }
    }

    fun stop() {
        sensorManager.unregisterListener(this)
    }

    override fun onSensorChanged(event: SensorEvent) {
        val x = event.values[0]
        val y = event.values[1]
        val z = event.values[2]
        val gForce = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        if (gForce < SHAKE_THRESHOLD_G) return

        val now = System.currentTimeMillis()
        if (now - lastShakeAt < DEBOUNCE_MS) return
        lastShakeAt = now

        if (shakeCount == 0 || now - firstShakeAt > WINDOW_MS) {
            firstShakeAt = now
            shakeCount = 1
            return
        }
        shakeCount++
        if (shakeCount >= REQUIRED_SHAKES) {
            shakeCount = 0
            onShake()
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit

    private companion object {
        const val SHAKE_THRESHOLD_G = 2.7f
        const val DEBOUNCE_MS = 120L
        const val WINDOW_MS = 700L
        const val REQUIRED_SHAKES = 2
    }
}
