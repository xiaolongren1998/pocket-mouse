package com.pocketmouse.input

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import kotlin.math.sqrt

/**
 * 原生模式传感器输入：优先使用 game rotation vector（免磁力计漂移），
 * 缺失时退回 rotation vector；以约 50Hz 采样，输出相邻姿态的相对旋转角度。
 */
class AirMouseSensor(context: Context) {

    private val sensorManager =
        context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val tracker = AirMouseTracker()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val sensor: Sensor? = sensorManager?.let { manager ->
        manager.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
            ?: manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    }

    private var listener: ((AirRotationDelta, Long) -> Unit)? = null
    private var lastTimestampNs = 0L

    @Volatile
    private var paused = false

    @Volatile
    private var running = false

    val isSupported: Boolean get() = sensor != null

    private val eventListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (!running) return
            val values = event.values
            if (values.size < 3) return
            val qx = values[0]
            val qy = values[1]
            val qz = values[2]
            val qw = if (values.size >= 4) {
                values[3]
            } else {
                val w2 = 1f - qx * qx - qy * qy - qz * qz
                if (w2 <= 0f) return
                sqrt(w2)
            }

            if (paused) {
                tracker.setReference(qx, qy, qz, qw)
                lastTimestampNs = event.timestamp
                return
            }
            if (lastTimestampNs == 0L) {
                tracker.setReference(qx, qy, qz, qw)
                lastTimestampNs = event.timestamp
                return
            }
            val deltaNs = event.timestamp - lastTimestampNs
            lastTimestampNs = event.timestamp
            if (deltaNs <= 0L || deltaNs > MAX_FRAME_GAP_NS) {
                // 掉帧或时间回退时重建参考姿态，避免一次大跳变
                tracker.setReference(qx, qy, qz, qw)
                return
            }
            val delta = tracker.update(qx, qy, qz, qw)
            if (!delta.isZero) {
                val dtMs = (deltaNs / 1_000_000L).coerceIn(1L, MAX_FRAME_GAP_MS)
                listener?.invoke(delta, dtMs)
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun start(onRotation: (AirRotationDelta, Long) -> Unit): Boolean {
        val manager = sensorManager ?: return false
        val target = sensor ?: return false
        listener = onRotation
        if (running) return true
        lastTimestampNs = 0L
        paused = false
        tracker.reset()
        val accepted = manager.registerListener(
            eventListener,
            target,
            SensorManager.SENSOR_DELAY_GAME,
            mainHandler
        )
        if (!accepted) {
            listener = null
            return false
        }
        running = true
        return true
    }

    fun stop() {
        listener = null
        if (!running) return
        running = false
        sensorManager?.unregisterListener(eventListener)
        lastTimestampNs = 0L
        paused = false
        tracker.reset()
    }

    /** 暂停时持续用最新姿态作为参考，恢复后不会因期间转动产生跳变。 */
    fun setPaused(value: Boolean) {
        paused = value
    }

    companion object {
        private const val MAX_FRAME_GAP_NS = 100_000_000L
        private const val MAX_FRAME_GAP_MS = 100L
    }
}
