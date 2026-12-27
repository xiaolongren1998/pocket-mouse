package com.pocketmouse.input

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/** 一次采样中设备相对旋转的角度增量（度）。horizontal 正值向右转，vertical 正值向前下方转。 */
data class AirRotationDelta(val horizontalDeg: Float, val verticalDeg: Float) {
    val isZero: Boolean get() = horizontalDeg == 0f && verticalDeg == 0f
}

/**
 * 根据旋转矢量传感器四元数 (x, y, z, w) 计算相邻采样的相对旋转角：
 * - q_rel = conj(q_prev) * q_curr，得到设备本体系中上一姿态到当前姿态的旋转；
 * - 绕设备 Y 轴（竖轴）为左右转向 → horizontalDeg；
 * - 绕设备 X 轴（横轴）为抬头/低头 → verticalDeg。
 *
 * 不直接累加角速度，静置时不会产生积分漂移；clutch/暂停时调用 [setReference] 更新参考姿态。
 */
class AirMouseTracker(
    private val deadzoneDeg: Float = DEFAULT_DEADZONE_DEG,
    private val maxDeltaDeg: Float = DEFAULT_MAX_DELTA_DEG
) {
    private var hasReference = false
    private var refX = 0f
    private var refY = 0f
    private var refZ = 0f
    private var refW = 1f

    fun reset() {
        hasReference = false
    }

    /** 使用当前姿态作为新参考（clutch 暂停期间持续调用，保证恢复时不跳变）。 */
    fun setReference(qx: Float, qy: Float, qz: Float, qw: Float) {
        val n = norm(qx, qy, qz, qw)
        if (n <= MIN_NORM) return
        storeReference(qx / n, qy / n, qz / n, qw / n)
    }

    fun update(qx: Float, qy: Float, qz: Float, qw: Float): AirRotationDelta {
        val n = norm(qx, qy, qz, qw)
        if (n <= MIN_NORM) return ZERO
        val cx = qx / n
        val cy = qy / n
        val cz = qz / n
        val cw = qw / n
        if (!hasReference) {
            storeReference(cx, cy, cz, cw)
            return ZERO
        }

        // q_rel = conj(ref) * current，结果为设备本体系下的相对旋转
        val ax = -refX
        val ay = -refY
        val az = -refZ
        val aw = refW
        var dx = aw * cx + ax * cw + ay * cz - az * cy
        var dy = aw * cy - ax * cz + ay * cw + az * cx
        var dz = aw * cz + ax * cy - ay * cx + az * cw
        var dw = aw * cw - ax * cx - ay * cy - az * cz
        // 前进参考，避免累积误差
        storeReference(cx, cy, cz, cw)

        if (dw < 0f) {
            dx = -dx
            dy = -dy
            dz = -dz
            dw = -dw
        }
        val vNorm = sqrt(dx * dx + dy * dy + dz * dz)
        if (vNorm <= MIN_NORM) return ZERO
        val angleDeg = (2f * atan2(vNorm, dw)) * (180f / PI.toFloat())
        val horizontal = dy / vNorm * angleDeg
        val vertical = dx / vNorm * angleDeg
        val magnitude = hypot(horizontal, vertical)
        if (magnitude < deadzoneDeg) return ZERO
        return if (magnitude > maxDeltaDeg) {
            val scale = maxDeltaDeg / magnitude
            AirRotationDelta(horizontal * scale, vertical * scale)
        } else {
            AirRotationDelta(horizontal, vertical)
        }
    }

    private fun storeReference(x: Float, y: Float, z: Float, w: Float) {
        refX = x
        refY = y
        refZ = z
        refW = w
        hasReference = true
    }

    companion object {
        private const val MIN_NORM = 1e-6f
        const val DEFAULT_DEADZONE_DEG = 0.04f
        const val DEFAULT_MAX_DELTA_DEG = 20f
        val ZERO = AirRotationDelta(0f, 0f)

        private fun norm(x: Float, y: Float, z: Float, w: Float): Float =
            sqrt(x * x + y * y + z * z + w * w)
    }
}
