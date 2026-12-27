package com.pocketmouse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pocketmouse.bluetooth.ErrorMessages
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.data.Handedness
import com.pocketmouse.data.InputMode
import com.pocketmouse.data.MouseSettings
import com.pocketmouse.hid.MouseButton
import com.pocketmouse.input.PocketMouseInputController

/**
 * 页面 A：鼠标页（docs/06 §2）。
 * 保持全屏大行程触控区与最少模式，避免盲操作时频繁抬指重摆或记忆控件位置。
 */
@Composable
fun MouseScreen(
    manager: HidDeviceManager,
    controller: PocketMouseInputController,
    isConnected: Boolean,
    settings: MouseSettings,
    connectedDeviceName: String?,
    onOpenSettings: () -> Unit
) {
    val state by manager.state.collectAsState()
    val errorMessage = ErrorMessages.messageFor(state.lastErrorCode)
    val leftButtonDown by controller.leftButtonDown.collectAsState()

    DisposableEffect(controller) {
        onDispose { controller.forceRelease() }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Pocket Mouse", style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (isConnected) "● 已连接" else "○ 未连接",
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isConnected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                IconButton(onClick = onOpenSettings) {
                    Icon(
                        imageVector = Icons.Filled.Settings,
                        contentDescription = "设置"
                    )
                }
            }
        }

        StatusRow(
            "当前电脑",
            connectedDeviceName ?: "未连接（先到「设备」页连接电脑）"
        )
        errorMessage?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        if (settings.inputMode == InputMode.AIR_MOUSE) {
            AirMousePanel(
                controller = controller,
                isConnected = isConnected,
                settings = settings,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            TouchpadArea(
                controller = controller,
                isConnected = isConnected,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                hint = if (leftButtonDown) {
                    "左键按住中 · 移动即可拖动"
                } else if (settings.longPressDragEnabled) {
                    "单指移动 / 点击 / 双击 / 双指滚动 / 长按拖拽"
                } else {
                    "单指移动 / 点击 / 双击 / 双指滚动"
                }
            )

            MouseButtonsRow(
                controller = controller,
                isConnected = isConnected,
                settings = settings
            )

            DragFooter(
                controller = controller,
                isConnected = isConnected,
                settings = settings,
                hint = "双指上下滑动 = 滚轮 · 按住左键再滑动 = 拖动"
            )
        }
    }
}

@Composable
internal fun MouseButtonsRow(
    controller: PocketMouseInputController,
    isConnected: Boolean,
    settings: MouseSettings,
    modifier: Modifier = Modifier
) {
    val leftButtonDown by controller.leftButtonDown.collectAsState()
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val buttons = if (settings.handedness == Handedness.LEFT) {
            listOf(MouseButton.RIGHT, MouseButton.LEFT)
        } else {
            listOf(MouseButton.LEFT, MouseButton.RIGHT)
        }
        buttons.forEach { button ->
            MouseButtonPad(
                label = when (button) {
                    MouseButton.LEFT -> "左键"
                    MouseButton.RIGHT -> "右键"
                    MouseButton.MIDDLE -> "中键"
                },
                button = button,
                controller = controller,
                enabled = isConnected,
                externalPressed = button == MouseButton.LEFT && leftButtonDown,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
internal fun DragFooter(
    controller: PocketMouseInputController,
    isConnected: Boolean,
    settings: MouseSettings,
    hint: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (settings.lockedDragEnabled) {
            LockedDragButton(
                controller = controller,
                isConnected = isConnected,
                modifier = Modifier.weight(1f)
            )
        }
        Text(
            text = hint,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun MouseButtonPad(
    label: String,
    button: MouseButton,
    controller: PocketMouseInputController,
    enabled: Boolean,
    externalPressed: Boolean = false,
    modifier: Modifier = Modifier
) {
    val pressedState = remember { mutableStateOf(false) }
    val pressed = pressedState.value || (enabled && externalPressed)

    LaunchedEffect(enabled) {
        if (!enabled && pressedState.value) {
            pressedState.value = false
            controller.onButtonUp(button)
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            if (pressedState.value) {
                pressedState.value = false
                controller.onButtonUp(button)
            }
        }
    }

    Box(
        modifier = modifier
            .heightIn(min = 72.dp)
            .background(
                color = when {
                    !enabled -> MaterialTheme.colorScheme.surfaceVariant
                    pressed -> MaterialTheme.colorScheme.primaryContainer
                    else -> MaterialTheme.colorScheme.secondaryContainer
                },
                shape = RoundedCornerShape(12.dp)
            )
            .then(
                if (enabled) {
                    Modifier.pointerInput(controller, button) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                when (event.type) {
                                    PointerEventType.Press -> {
                                        event.changes.filter { it.pressed && !it.previousPressed }
                                            .forEach { change ->
                                                pressedState.value = true
                                                controller.onButtonDown(button)
                                                change.consume()
                                            }
                                    }

                                    PointerEventType.Release -> {
                                        // Release 同时覆盖抬起与取消，保证按钮一定释放
                                        event.changes.filter { !it.pressed && it.previousPressed }
                                            .forEach { change ->
                                                pressedState.value = false
                                                controller.onButtonUp(button)
                                                change.consume()
                                            }
                                    }

                                    else -> Unit
                                }
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
            .semantics {
                contentDescription = label
                role = androidx.compose.ui.semantics.Role.Button
            }
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1
        )
    }
}
