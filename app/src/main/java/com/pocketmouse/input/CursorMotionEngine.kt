package com.pocketmouse.input

import com.pocketmouse.data.AccelerationMode
import com.pocketmouse.data.MouseSettings
import kotlin.math.hypot

data class MotionDelta(val dx: Int, val dy: Int)

/**
 * 将触控像素位移转换为相对 HID 位移计数。
 * - 速度估算：位移 / deltaTimeMs
 * - 加速度曲线：OFF / STANDARD / ENHANCED（带饱和上限，防止甩动过头）
 * - 小数余数按轴累积，避免慢速移动被截断为 0
 *
 * BASE_GAIN 是初始标定值：M0 实测 Windows 指针加速约 1.6 倍，
 * 20 count → 约 32 px，因此 0.6 count/px 约为 1:1 手感初值，M1 真机再校准。
 */
class CursorMotionEngine(initialSettings: MouseSettings = MouseSettings()) {

    private var settings: MouseSettings = initialSettings
    private var remainderX = 0f
    private var remainderY = 0f

    fun updateSettings(newSettings: MouseSettings) {
        settings = newSettings
        reset()
    }

    fun reset() {
        remainderX = 0f
        remainderY = 0f
    }

    fun map(dxPx: Float, dyPx: Float, deltaTimeMs: Long): MotionDelta {
        val dt = deltaTimeMs.coerceAtLeast(1L)
        val speedPxPerMs = hypot(dxPx.toDouble(), dyPx.toDouble()).toFloat() / dt
        val gain = BASE_GAIN *
            settings.sensitivity.coerceIn(MIN_SENSITIVITY, MAX_SENSITIVITY) *
            accelerationFactor(speedPxPerMs)

        val rawX = dxPx * gain + remainderX
        val rawY = dyPx * gain + remainderY
        val outX = rawX.toInt() // 向零截断，余数为同号小数
        val outY = rawY.toInt()
        remainderX = rawX - outX
        remainderY = rawY - outY
        return MotionDelta(outX, outY)
    }

    fun accelerationFactor(speedPxPerMs: Float): Float = when (settings.accelerationMode) {
        AccelerationMode.OFF -> 1f
        AccelerationMode.STANDARD ->
            (1f + speedPxPerMs / STANDARD_SPEED_DIVISOR).coerceIn(1f, STANDARD_MAX)
        AccelerationMode.ENHANCED ->
            (1f + speedPxPerMs / ENHANCED_SPEED_DIVISOR).coerceIn(1f, ENHANCED_MAX)
    }

    companion object {
        const val BASE_GAIN = 0.6f
        const val MIN_SENSITIVITY = 0.4f
        const val MAX_SENSITIVITY = 2.5f
        const val STANDARD_SPEED_DIVISOR = 2.0f
        const val STANDARD_MAX = 2.0f
        const val ENHANCED_SPEED_DIVISOR = 1.0f
        const val ENHANCED_MAX = 3.0f
    }
}
