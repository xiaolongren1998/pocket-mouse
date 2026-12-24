package com.pocketmouse.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.input.DragMode
import com.pocketmouse.input.PocketMouseInputController
import com.pocketmouse.input.TouchEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

private val TouchpadButtonPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)

/**
 * M1 触控板验证区：把 Compose 指针事件喂给输入状态机，命令经 HidDeviceManager 发送。
 * 仍属于验证界面，最终产品 UI 在 M3 实现。
 */
@Composable
fun TouchpadVerificationCard(
    manager: HidDeviceManager,
    isConnected: Boolean
) {
    val controller = remember(manager) { PocketMouseInputController(manager) }
    val dragMode by controller.dragModeState.collectAsState()
    val hapticFeedback = LocalHapticFeedback.current

    LaunchedEffect(isConnected) {
        controller.setConnected(isConnected)
    }
    DisposableEffect(controller) {
        onDispose { controller.forceRelease() }
    }
    LaunchedEffect(controller) {
        while (isActive) {
            delay(50L)
            controller.onTimeTick(SystemClock.uptimeMillis())
        }
    }

    SectionCard("M1 触控板验证（手势）") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    color = if (isConnected) {
                        MaterialTheme.colorScheme.surfaceVariant
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    shape = RoundedCornerShape(12.dp)
                )
                .then(
                    if (isConnected) {
                        Modifier.pointerInput(Unit) { detectTouchpadGestures(controller) }
                    } else {
                        Modifier
                    }
                )
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = if (isConnected) {
                        "单指移动 / 点击 / 双击 / 双指滚动 / 长按拖拽"
                    } else {
                        "请先连接电脑"
                    },
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = dragModeLabel(dragMode),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        OutlinedButton(
            onClick = {
                controller.onLockedDragToggle()
                if (controller.isLocked) {
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                }
            },
            enabled = isConnected,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = TouchpadButtonPadding
        ) {
            Text(
                text = if (dragMode == DragMode.LOCKED_DRAGGING) {
                    "拖拽已锁定，再次点击结束"
                } else {
                    "锁定拖拽"
                }
            )
        }
    }
}

private suspend fun PointerInputScope.detectTouchpadGestures(
    controller: PocketMouseInputController
) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val timeMs = SystemClock.uptimeMillis()
            when (event.type) {
                PointerEventType.Press -> {
                    event.changes.filter { it.pressed && !it.previousPressed }.forEach { change ->
                        controller.handle(
                            TouchEvent.Down(change.id.value.toInt(), change.position.x, change.position.y, timeMs)
                        )
                    }
                }

                PointerEventType.Move -> {
                    event.changes.filter { it.pressed }.forEach { change ->
                        controller.handle(
                            TouchEvent.Move(change.id.value.toInt(), change.position.x, change.position.y, timeMs)
                        )
                    }
                }

                PointerEventType.Release -> {
                    // ACTION_UP 与 ACTION_CANCEL 均归为 Release，确保拖拽时按键一定被释放
                    event.changes.filter { !it.pressed && it.previousPressed }.forEach { change ->
                        controller.handle(
                            TouchEvent.Up(change.id.value.toInt(), change.position.x, change.position.y, timeMs)
                        )
                    }
                }

                else -> Unit
            }
            // 消费触控事件，避免外层纵向滚动容器抢走手势
            event.changes.forEach(PointerInputChange::consume)
        }
    }
}

private fun dragModeLabel(mode: DragMode): String = when (mode) {
    DragMode.IDLE -> "拖拽状态：未激活"
    DragMode.LONG_PRESS_PENDING -> "拖拽状态：长按候选（继续移动开始拖拽）"
    DragMode.LONG_PRESS_DRAGGING -> "拖拽状态：长按拖拽中"
    DragMode.LOCKED_DRAGGING -> "拖拽状态：已锁定，再次点击「锁定拖拽」释放"
}
