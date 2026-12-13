package com.example.hardware

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.SystemClock
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlin.math.abs

class CompassTracker(context: Context) {
    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager

    fun observeHeadingDegrees(): Flow<Double> = callbackFlow {
        val manager = sensorManager
        if (manager == null) {
            trySend(0.0)
            awaitClose { }
            return@callbackFlow
        }

        val rotationSensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val accelSensor = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val magnetSensor = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)

        val gravity = FloatArray(3)
        val geomagnetic = FloatArray(3)
        var hasGravity = false
        var hasMagnet = false
        val rotationMatrix = FloatArray(9)
        val orientation = FloatArray(3)

        var smoothedHeading: Double? = null
        var lastEmittedHeading = Double.NaN
        var lastEmitTimeMs = 0L

        fun emitSmoothed(rawDeg: Double) {
            if (!rawDeg.isFinite()) return
            val normalized = ((rawDeg % 360.0) + 360.0) % 360.0
            val current = smoothedHeading
            val next = if (current == null) {
                normalized
            } else {
                // Interpolation circulaire pour éviter les sauts autour de 0°/360°
                val delta = ((normalized - current + 540.0) % 360.0) - 180.0
                ((current + delta * 0.25) + 360.0) % 360.0
            }
            smoothedHeading = next

            val now = SystemClock.elapsedRealtime()
            val angularDelta = if (lastEmittedHeading.isNaN()) {
                360.0
            } else {
                abs(((next - lastEmittedHeading + 540.0) % 360.0) - 180.0)
            }
            if (angularDelta >= 1.5 && (now - lastEmitTimeMs >= 50L || lastEmitTimeMs == 0L)) {
                lastEmittedHeading = next
                lastEmitTimeMs = now
                trySend(next)
            }
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                when (event.sensor.type) {
                    Sensor.TYPE_ROTATION_VECTOR -> {
                        SensorManager.getRotationMatrixFromVector(rotationMatrix, event.values)
                        SensorManager.getOrientation(rotationMatrix, orientation)
                        emitSmoothed(Math.toDegrees(orientation[0].toDouble()))
                    }
                    Sensor.TYPE_ACCELEROMETER -> {
                        System.arraycopy(event.values, 0, gravity, 0, 3)
                        hasGravity = true
                        if (hasMagnet && SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
                            SensorManager.getOrientation(rotationMatrix, orientation)
                            emitSmoothed(Math.toDegrees(orientation[0].toDouble()))
                        }
                    }
                    Sensor.TYPE_MAGNETIC_FIELD -> {
                        System.arraycopy(event.values, 0, geomagnetic, 0, 3)
                        hasMagnet = true
                        if (hasGravity && SensorManager.getRotationMatrix(rotationMatrix, null, gravity, geomagnetic)) {
                            SensorManager.getOrientation(rotationMatrix, orientation)
                            emitSmoothed(Math.toDegrees(orientation[0].toDouble()))
                        }
                    }
                }
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        if (rotationSensor != null) {
            manager.registerListener(listener, rotationSensor, SensorManager.SENSOR_DELAY_UI)
        } else if (accelSensor != null && magnetSensor != null) {
            manager.registerListener(listener, accelSensor, SensorManager.SENSOR_DELAY_UI)
            manager.registerListener(listener, magnetSensor, SensorManager.SENSOR_DELAY_UI)
        } else {
            trySend(0.0)
        }

        awaitClose {
            manager.unregisterListener(listener)
        }
    }
}
