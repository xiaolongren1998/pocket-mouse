package com.pocketmouse.data

/**
 * 本地鼠标设置模型（见 docs/05、docs/06）。
 * 保持大行程触控区与最少模式，避免盲操作时增加记忆负担。
 */
data class MouseSettings(
    val inputMode: InputMode = InputMode.TOUCHPAD,
    val sensitivity: Float = 1.0f,       // 建议范围 0.4..2.5
    val accelerationMode: AccelerationMode = AccelerationMode.STANDARD,
    val scrollSensitivity: Float = 1.0f, // 建议范围 0.5..2.0
    val tapToClickEnabled: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val soundFeedbackEnabled: Boolean = false,
    val keepScreenOnInMousePage: Boolean = true,
    val handedness: Handedness = Handedness.RIGHT,
    val longPressDragEnabled: Boolean = true,
    val lockedDragEnabled: Boolean = true
)

/** 操作模式：触控板（手指滑动）或原生模式（握持手机转动控制光标）。 */
enum class InputMode { TOUCHPAD, AIR_MOUSE }
enum class AccelerationMode { OFF, STANDARD, ENHANCED }
enum class Handedness { RIGHT, LEFT }
