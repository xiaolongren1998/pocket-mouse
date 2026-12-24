package com.pocketmouse.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.input.PocketMouseInputController

/**
 * M1 触控板验证区：把 Compose 指针事件喂给输入状态机，命令经 HidDeviceManager 发送。
 */
@Composable
fun TouchpadVerificationCard(
    manager: HidDeviceManager,
    isConnected: Boolean
) {
    val controller = remember(manager) { PocketMouseInputController(manager) }

    LaunchedEffect(isConnected) {
        controller.setConnected(isConnected)
    }
    DisposableEffect(controller) {
        onDispose { controller.forceRelease() }
    }

    SectionCard("M1 触控板验证（手势）") {
        TouchpadArea(controller = controller, isConnected = isConnected)
        LockedDragButton(
            controller = controller,
            isConnected = isConnected,
            hapticEnabled = true
        )
    }
}
