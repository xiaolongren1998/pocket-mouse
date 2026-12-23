package com.pocketmouse.hid

enum class MouseButton(val mask: Int) {
    LEFT(0x01),
    RIGHT(0x02),
    MIDDLE(0x04)
}

data class MouseReport(
    val buttons: Int,
    val x: Int,
    val y: Int,
    val wheel: Int
)
