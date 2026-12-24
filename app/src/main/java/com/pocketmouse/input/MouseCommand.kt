package com.pocketmouse.input

import com.pocketmouse.hid.MouseButton

typealias MouseButton = com.pocketmouse.hid.MouseButton

/**
 * 语义鼠标命令（见 docs/03）。由 input/ 层产生，由蓝牙层实现消费。
 */
sealed interface MouseCommand {
    data class Move(val dx: Int, val dy: Int) : MouseCommand
    data class ButtonDown(val button: MouseButton) : MouseCommand
    data class ButtonUp(val button: MouseButton) : MouseCommand
    data class Scroll(val vertical: Int, val horizontal: Int = 0) : MouseCommand
    data object ReleaseAll : MouseCommand
}
