package com.pocketmouse.input

/**
 * 触控层原始事件（坐标与时钟均为同一单调时钟）。由 Compose pointerInput 适配后喂给 GestureDetector。
 */
sealed interface TouchEvent {
    data class Down(val pointerId: Int, val x: Float, val y: Float, val timeMs: Long) : TouchEvent
    data class Move(val pointerId: Int, val x: Float, val y: Float, val timeMs: Long) : TouchEvent
    data class Up(val pointerId: Int, val x: Float, val y: Float, val timeMs: Long) : TouchEvent
    data class Cancel(val timeMs: Long) : TouchEvent
}

/**
 * 手势语义事件。冲突优先级见 docs/06：
 * 锁定拖拽 > 双指滚动 > 长按拖拽识别 > 普通 tap/double tap。
 */
sealed interface Gesture {
    data class CursorMove(val dxPx: Float, val dyPx: Float, val deltaTimeMs: Long) : Gesture
    data class Scroll(val deltaPx: Float) : Gesture
    data object Tap : Gesture
    data object DoubleTap : Gesture
    data object LongPressDragCandidate : Gesture
    data object DragStart : Gesture
    data class DragMove(val dxPx: Float, val dyPx: Float, val deltaTimeMs: Long) : Gesture
    data object DragEnd : Gesture
    data object LongPressDragCancelled : Gesture
}

data class GestureConfig(
    val touchSlopPx: Float = 12f,
    val longPressTimeoutMs: Long = 350L,
    val tapTimeoutMs: Long = 200L,
    val doubleTapTimeoutMs: Long = 300L,
    val doubleTapSlopPx: Float = 48f,
    val longPressDragEnabled: Boolean = true
)
