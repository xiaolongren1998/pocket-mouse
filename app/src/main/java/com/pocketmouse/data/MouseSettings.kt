package com.pocketmouse.data

/**
 * 本地鼠标设置模型（见 docs/05）。M1 阶段先以默认值驱动输入引擎，持久化在 M3 接入 DataStore。
 */
data class MouseSettings(
    val sensitivity: Float = 1.0f,       // 建议范围 0.4..2.5
    val accelerationMode: AccelerationMode = AccelerationMode.STANDARD,
    val scrollSensitivity: Float = 1.0f, // 建议范围 0.5..2.0
    val tapToClickEnabled: Boolean = true,
    val hapticFeedbackEnabled: Boolean = true,
    val keepScreenOnInMousePage: Boolean = true,
    val handedness: Handedness = Handedness.RIGHT,
    val longPressDragEnabled: Boolean = true,
    val lockedDragEnabled: Boolean = true
)

enum class AccelerationMode { OFF, STANDARD, ENHANCED }
enum class Handedness { RIGHT, LEFT }
