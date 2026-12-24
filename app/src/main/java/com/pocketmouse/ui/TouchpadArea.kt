package com.pocketmouse.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pocketmouse.input.DragMode
import com.pocketmouse.input.PocketMouseInputController
import com.pocketmouse.input.TouchEvent
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * 主触控区：单指移动/点击/双击/长按拖拽、双指垂直滚动。
 * 冲突优先级由 PocketMouseInputController + GestureDetector 保证（docs/06）。
 */
@Composable
fun TouchpadArea(
    controller: PocketMouseInputController,
    isConnected: Boolean,
    modifier: Modifier = Modifier,
    hint: String = "单指移动 / 点击 / 双击 / 双指滚动 / 长按拖拽"
) {
    val dragMode by controller.dragModeState.collectAsState()

    LaunchedEffect(controller) {
        while (isActive) {
            delay(50L)
            controller.onTimeTick(SystemClock.uptimeMillis())
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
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
            .semantics { contentDescription = "鼠标触控区" }
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = if (isConnected) hint else "请先连接电脑",
                style = MaterialTheme.typography.bodyMedium
            )
            Text(
                text = dragModeLabel(dragMode),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun LockedDragButton(
    controller: PocketMouseInputController,
    isConnected: Boolean,
    hapticEnabled: Boolean,
    modifier: Modifier = Modifier
) {
    val dragMode by controller.dragModeState.collectAsState()
    val hapticFeedback = LocalHapticFeedback.current
    val locked = dragMode == DragMode.LOCKED_DRAGGING
    OutlinedButton(
        onClick = {
            controller.onLockedDragToggle()
            if (controller.isLocked && hapticEnabled) {
                hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        },
        enabled = isConnected,
        modifier = modifier.heightIn(min = 48.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 12.dp,
            vertical = 8.dp
        )
    ) {
        Text(
            text = if (locked) "拖拽已锁定，再次点击结束" else "锁定拖拽",
            maxLines = 1
        )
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

internal fun dragModeLabel(mode: DragMode): String = when (mode) {
    DragMode.IDLE -> "拖拽状态：未激活"
    DragMode.LONG_PRESS_PENDING -> "拖拽状态：长按候选（继续移动开始拖拽）"
    DragMode.LONG_PRESS_DRAGGING -> "拖拽状态：长按拖拽中"
    DragMode.LOCKED_DRAGGING -> "拖拽状态：已锁定，再次点击「锁定拖拽」释放"
}
