package com.pocketmouse.input

import com.pocketmouse.data.MouseSettings
import kotlin.math.roundToInt

/**
 * 将双指垂直移动的像素增量转换为相对滚轮计数。
 * 手指上移（deltaPx < 0）输出负 wheel，与 docs/04 示例一致；方向仍需在 Windows 真机确认。
 */
class ScrollController(initialSettings: MouseSettings = MouseSettings()) {

    private var settings: MouseSettings = initialSettings
    private var remainderPx = 0f

    fun updateSettings(newSettings: MouseSettings) {
        settings = newSettings
        reset()
    }

    fun reset() {
        remainderPx = 0f
    }

    fun toWheel(deltaPx: Float): Int {
        if (deltaPx == 0f && remainderPx == 0f) return 0
        val scaled = deltaPx * settings.scrollSensitivity.coerceIn(
            MIN_SCROLL_SENSITIVITY,
            MAX_SCROLL_SENSITIVITY
        ) + remainderPx
        val wheel = (scaled / PIXELS_PER_WHEEL_COUNT).roundToInt()
        remainderPx = scaled - wheel * PIXELS_PER_WHEEL_COUNT
        return wheel
    }

    companion object {
        const val PIXELS_PER_WHEEL_COUNT = 24f
        const val MIN_SCROLL_SENSITIVITY = 0.5f
        const val MAX_SCROLL_SENSITIVITY = 2.0f
    }
}
