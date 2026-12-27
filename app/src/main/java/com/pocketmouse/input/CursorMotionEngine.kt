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
 * 标定依据（M0 实机报告）：Windows「增强指针精度」使 ±20 count 放大为约 ±25～32 px
 * （约 1.6 倍），因此 BASE_GAIN = 1 / 1.6 ≈ 0.62 count/px，使慢速移动接近手指 1:1。
 * 加速度曲线在阈值以下保持线性 1.0，避免慢速精准定位被提前放大；
 * 快速甩动才进入饱和加速，满足「慢速精准、快甩跨屏」。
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
        AccelerationMode.STANDARD -> {
            val excess = (speedPxPerMs - STANDARD_SPEED_THRESHOLD).coerceAtLeast(0f)
            (1f + excess / STANDARD_SPEED_DIVISOR).coerceIn(1f, STANDARD_MAX)
        }
        AccelerationMode.ENHANCED -> {
            val excess = (speedPxPerMs - ENHANCED_SPEED_THRESHOLD).coerceAtLeast(0f)
            (1f + excess / ENHANCED_SPEED_DIVISOR).coerceIn(1f, ENHANCED_MAX)
        }
    }

    companion object {
        /** 补偿 Windows 约 1.6 倍指针放大，达到手指 1:1 初值。 */
        const val BASE_GAIN = 0.62f
        const val MIN_SENSITIVITY = 0.4f
        const val MAX_SENSITIVITY = 2.5f
        /** 约 500 px/s 以下保持线性，保护慢速精准定位。 */
        const val STANDARD_SPEED_THRESHOLD = 0.5f
        const val STANDARD_SPEED_DIVISOR = 2.0f
        const val STANDARD_MAX = 2.0f
        /** 约 300 px/s 以下保持线性。 */
        const val ENHANCED_SPEED_THRESHOLD = 0.3f
        const val ENHANCED_SPEED_DIVISOR = 1.0f
        const val ENHANCED_MAX = 3.0f
    }
}
