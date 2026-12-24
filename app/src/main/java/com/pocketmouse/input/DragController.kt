package com.pocketmouse.input

enum class DragMode { IDLE, LONG_PRESS_PENDING, LONG_PRESS_DRAGGING, LOCKED_DRAGGING }

/**
 * 长按拖拽与锁定拖拽状态机：只负责按键状态转换，位移由 CursorMotionEngine 统一计算。
 * 任何断连/离开页面/取消都应调用 forceRelease()，避免粘滞按键。
 */
class DragController {

    var mode: DragMode = DragMode.IDLE
        private set

    val isLocked: Boolean get() = mode == DragMode.LOCKED_DRAGGING
    val isButtonHeld: Boolean
        get() = mode == DragMode.LONG_PRESS_DRAGGING || mode == DragMode.LOCKED_DRAGGING
    val isDragMoveAllowed: Boolean get() = isButtonHeld

    fun onLongPressCandidate(): List<MouseCommand> {
        if (mode == DragMode.IDLE) mode = DragMode.LONG_PRESS_PENDING
        return emptyList()
    }

    fun onDragStart(): List<MouseCommand> {
        if (mode != DragMode.LONG_PRESS_PENDING) return emptyList()
        mode = DragMode.LONG_PRESS_DRAGGING
        return listOf(MouseCommand.ButtonDown(MouseButton.LEFT))
    }

    fun onDragEnd(): List<MouseCommand> {
        if (mode != DragMode.LONG_PRESS_DRAGGING) return emptyList()
        mode = DragMode.IDLE
        return listOf(MouseCommand.ButtonUp(MouseButton.LEFT))
    }

    fun onLongPressCancelled(): List<MouseCommand> {
        if (mode == DragMode.LONG_PRESS_PENDING) mode = DragMode.IDLE
        return emptyList()
    }

    fun toggleLockedDrag(): List<MouseCommand> = when (mode) {
        DragMode.LOCKED_DRAGGING -> {
            mode = DragMode.IDLE
            listOf(MouseCommand.ButtonUp(MouseButton.LEFT))
        }

        DragMode.LONG_PRESS_DRAGGING -> {
            // 左键已经按下，仅切换为锁定态，不重复发送按下
            mode = DragMode.LOCKED_DRAGGING
            emptyList()
        }

        DragMode.IDLE, DragMode.LONG_PRESS_PENDING -> {
            mode = DragMode.LOCKED_DRAGGING
            listOf(MouseCommand.ButtonDown(MouseButton.LEFT))
        }
    }

    fun forceRelease(): List<MouseCommand> {
        val commands = if (isButtonHeld) listOf(MouseCommand.ButtonUp(MouseButton.LEFT)) else emptyList()
        mode = DragMode.IDLE
        return commands
    }
}
