package com.pocketmouse.input

import kotlin.math.hypot

/**
 * 纯 Kotlin 手势状态机：单指移动/点击/双击、长按拖拽候选、双指垂直滚动。
 *
 * 产品决策（docs/01 FR-04）：长按达到阈值但未移动抬起视为取消，不触发点击。
 */
class GestureDetector(private val config: GestureConfig = GestureConfig()) {

    enum class Mode { IDLE, SINGLE, TWO_FINGER_SCROLL, LONG_PRESS_CANDIDATE, DRAGGING }

    var mode: Mode = Mode.IDLE
        private set

    private data class Pointer(val x: Float, val y: Float)

    private val pointers = mutableMapOf<Int, Pointer>()
    private var primaryId = -1
    private var downX = 0f
    private var downY = 0f
    private var downTimeMs = 0L
    private var lastX = 0f
    private var lastY = 0f
    private var lastTimeMs = 0L
    private var movedBeyondSlop = false
    private var longPressTriggered = false
    private var scrollAvgY = 0f
    private var lastTapTimeMs = -1L
    private var lastTapX = 0f
    private var lastTapY = 0f

    fun handle(event: TouchEvent): List<Gesture> = when (event) {
        is TouchEvent.Down -> onDown(event)
        is TouchEvent.Move -> onMove(event)
        is TouchEvent.Up -> onUp(event)
        is TouchEvent.Cancel -> onCancel()
    }

    /** 由外部定时器驱动，用于手指静止时也能识别长按。 */
    fun onTimeTick(timeMs: Long): List<Gesture> = checkTimeouts(timeMs)

    private fun onDown(event: TouchEvent.Down): List<Gesture> {
        val prior = checkTimeouts(event.timeMs)
        pointers[event.pointerId] = Pointer(event.x, event.y)
        when (mode) {
            Mode.IDLE -> {
                primaryId = event.pointerId
                downX = event.x
                downY = event.y
                downTimeMs = event.timeMs
                lastX = event.x
                lastY = event.y
                lastTimeMs = event.timeMs
                movedBeyondSlop = false
                longPressTriggered = false
                mode = Mode.SINGLE
            }

            Mode.SINGLE, Mode.LONG_PRESS_CANDIDATE -> {
                if (pointers.size >= 2) {
                    // 双指滚动优先于单指移动与长按拖拽候选（此时左键尚未按下）
                    scrollAvgY = averageY()
                    primaryId = -1
                    clearTapState()
                    mode = Mode.TWO_FINGER_SCROLL
                }
            }

            Mode.DRAGGING, Mode.TWO_FINGER_SCROLL -> Unit
        }
        return prior
    }

    private fun onMove(event: TouchEvent.Move): List<Gesture> {
        val prior = checkTimeouts(event.timeMs)
        if (pointers.containsKey(event.pointerId)) {
            pointers[event.pointerId] = Pointer(event.x, event.y)
        }
        if (mode == Mode.TWO_FINGER_SCROLL) {
            val newAvgY = averageY()
            val delta = newAvgY - scrollAvgY
            scrollAvgY = newAvgY
            return prior + listOfNotNull(Gesture.Scroll(delta).takeIf { delta != 0f })
        }
        if (event.pointerId != primaryId) return prior

        val dx = event.x - lastX
        val dy = event.y - lastY
        val dt = event.timeMs - lastTimeMs
        lastX = event.x
        lastY = event.y
        lastTimeMs = event.timeMs

        if (!movedBeyondSlop && hypot(event.x - downX, event.y - downY) > config.touchSlopPx) {
            movedBeyondSlop = true
        }

        return when (mode) {
            Mode.SINGLE -> {
                if (movedBeyondSlop) {
                    clearTapState()
                    prior + Gesture.CursorMove(dx, dy, dt)
                } else {
                    prior
                }
            }

            Mode.LONG_PRESS_CANDIDATE -> {
                if (movedBeyondSlop) {
                    clearTapState()
                    mode = Mode.DRAGGING
                    prior + listOf(Gesture.DragStart, Gesture.DragMove(dx, dy, dt))
                } else {
                    prior
                }
            }

            Mode.DRAGGING -> prior + Gesture.DragMove(dx, dy, dt)
            else -> prior
        }
    }

    private fun onUp(event: TouchEvent.Up): List<Gesture> {
        pointers.remove(event.pointerId)
        val gestures = mutableListOf<Gesture>()
        when (mode) {
            Mode.TWO_FINGER_SCROLL -> {
                if (pointers.size < 2) {
                    pointers.clear()
                    primaryId = -1
                    clearTapState()
                    mode = Mode.IDLE
                }
            }

            Mode.DRAGGING -> {
                if (event.pointerId == primaryId) {
                    gestures += Gesture.DragEnd
                    pointers.clear()
                    primaryId = -1
                    clearTapState()
                    mode = Mode.IDLE
                }
            }

            Mode.LONG_PRESS_CANDIDATE -> {
                if (event.pointerId == primaryId) {
                    gestures += Gesture.LongPressDragCancelled
                    pointers.clear()
                    primaryId = -1
                    clearTapState()
                    mode = Mode.IDLE
                }
            }

            Mode.SINGLE -> {
                if (event.pointerId == primaryId) {
                    val elapsed = event.timeMs - downTimeMs
                    val distance = hypot(event.x - downX, event.y - downY)
                    val isTap = !movedBeyondSlop && !longPressTriggered &&
                        elapsed <= config.tapTimeoutMs && distance <= config.touchSlopPx
                    if (isTap) {
                        val isDoubleTap = lastTapTimeMs >= 0 &&
                            event.timeMs - lastTapTimeMs <= config.doubleTapTimeoutMs &&
                            hypot(event.x - lastTapX, event.y - lastTapY) <= config.doubleTapSlopPx
                        if (isDoubleTap) {
                            gestures += Gesture.DoubleTap
                            clearTapState()
                        } else {
                            gestures += Gesture.Tap
                            lastTapTimeMs = event.timeMs
                            lastTapX = event.x
                            lastTapY = event.y
                        }
                    } else {
                        clearTapState()
                    }
                    pointers.clear()
                    primaryId = -1
                    mode = Mode.IDLE
                }
            }

            Mode.IDLE -> Unit
        }
        return gestures
    }

    private fun onCancel(): List<Gesture> {
        val gestures = mutableListOf<Gesture>()
        when (mode) {
            Mode.DRAGGING -> gestures += Gesture.DragEnd
            Mode.LONG_PRESS_CANDIDATE -> gestures += Gesture.LongPressDragCancelled
            else -> Unit
        }
        reset()
        return gestures
    }

    fun reset() {
        pointers.clear()
        primaryId = -1
        movedBeyondSlop = false
        longPressTriggered = false
        clearTapState()
        mode = Mode.IDLE
    }

    private fun checkTimeouts(timeMs: Long): List<Gesture> {
        if (mode != Mode.SINGLE || movedBeyondSlop || longPressTriggered) return emptyList()
        val elapsed = timeMs - downTimeMs
        if (config.longPressDragEnabled && elapsed >= config.longPressTimeoutMs) {
            longPressTriggered = true
            mode = Mode.LONG_PRESS_CANDIDATE
            // 长按等待时间不计入下一次位移的速度估算，重置位移采样基线
            pointers[primaryId]?.let {
                lastX = it.x
                lastY = it.y
            }
            lastTimeMs = timeMs
            clearTapState()
            return listOf(Gesture.LongPressDragCandidate)
        }
        return emptyList()
    }

    private fun averageY(): Float = pointers.values.map { it.y }.average().toFloat()

    private fun clearTapState() {
        lastTapTimeMs = -1L
    }
}
