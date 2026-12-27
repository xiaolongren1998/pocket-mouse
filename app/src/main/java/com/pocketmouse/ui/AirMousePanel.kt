package com.pocketmouse.ui

import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.pocketmouse.data.Handedness
import com.pocketmouse.data.MouseSettings
import com.pocketmouse.input.AirMouseSensor
import com.pocketmouse.input.PocketMouseInputController

/**
 * 原生模式（体感鼠标）页面区域：
 * - 中央暂停/重定位区：按住暂停光标移动并刷新姿态参考，松手后不跳变继续；
 * - 下方左右键直接复用现有按下/释放报告；
 * - 侧边滚轮条：上下拖动按格发送滚轮。
 */
@Composable
internal fun AirMousePanel(
    controller: PocketMouseInputController,
    isConnected: Boolean,
    settings: MouseSettings,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = remember(context) { context.findLifecycleOwner() }
    val sensor = remember(context) { AirMouseSensor(context) }
    val leftButtonDown by controller.leftButtonDown.collectAsState()
    var sensorActive by remember(sensor) { mutableStateOf(false) }
    var clutching by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner, sensor, controller) {
        fun startSensor() {
            sensorActive = sensor.start { delta, dtMs ->
                controller.onAirMouseRotation(delta, dtMs)
            }
        }

        val observer = lifecycleOwner?.let { owner ->
            LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> startSensor()
                    Lifecycle.Event.ON_PAUSE -> {
                        sensor.stop()
                        sensorActive = false
                    }
                    else -> Unit
                }
            }.also { owner.lifecycle.addObserver(it) }
        }
        if (lifecycleOwner == null ||
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            startSensor()
        }
        onDispose {
            if (lifecycleOwner != null && observer != null) {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
            sensor.stop()
            sensor.setPaused(false)
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (settings.handedness == Handedness.LEFT) {
                ScrollWheelRail(
                    controller = controller,
                    isConnected = isConnected,
                    modifier = Modifier
                        .width(64.dp)
                        .fillMaxHeight()
                )
                ClutchZone(
                    sensor = sensor,
                    sensorSupported = sensor.isSupported,
                    sensorActive = sensorActive,
                    isConnected = isConnected,
                    clutching = clutching,
                    leftButtonDown = leftButtonDown,
                    onClutchChange = { clutching = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            } else {
                ClutchZone(
                    sensor = sensor,
                    sensorSupported = sensor.isSupported,
                    sensorActive = sensorActive,
                    isConnected = isConnected,
                    clutching = clutching,
                    leftButtonDown = leftButtonDown,
                    onClutchChange = { clutching = it },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                ScrollWheelRail(
                    controller = controller,
                    isConnected = isConnected,
                    modifier = Modifier
                        .width(64.dp)
                        .fillMaxHeight()
                )
            }
        }

        MouseButtonsRow(
            controller = controller,
            isConnected = isConnected,
            settings = settings
        )

        DragFooter(
            controller = controller,
            isConnected = isConnected,
            settings = settings,
            hint = "按住左键转动手机 = 拖动 · 按住上方暂停重定位"
        )
    }
}

@Composable
private fun ClutchZone(
    sensor: AirMouseSensor,
    sensorSupported: Boolean,
    sensorActive: Boolean,
    isConnected: Boolean,
    clutching: Boolean,
    leftButtonDown: Boolean,
    onClutchChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    val title = when {
        !sensorSupported -> "原生模式不可用"
        !sensorActive -> "原生模式未启动"
        clutching -> "已暂停 · 可重新摆正手部"
        !isConnected -> "请先连接电脑"
        leftButtonDown -> "左键按住中 · 转动手机拖动"
        else -> "转动手机控制光标"
    }
    val subtitle = when {
        !sensorSupported -> "当前设备未提供可用的陀螺仪/旋转矢量传感器，可在设置切回触控板"
        !sensorActive -> "请返回前台重试，或在设置切回触控板"
        clutching -> "松手后从当前姿势继续控制光标"
        else -> "按住此处暂停并重新定位手部\n左键/右键在下方，滚轮在侧边"
    }
    Box(
        modifier = modifier
            .background(
                color = if (clutching) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                shape = shape
            )
            .then(
                if (sensorSupported) {
                    Modifier.pointerInput(sensor) {
                        var localPressed = false
                        try {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val pressed = event.changes.any { it.pressed }
                                    if (pressed != localPressed) {
                                        localPressed = pressed
                                        sensor.setPaused(pressed)
                                        onClutchChange(pressed)
                                    }
                                    event.changes.forEach { it.consume() }
                                }
                            }
                        } finally {
                            if (localPressed) {
                                sensor.setPaused(false)
                                onClutchChange(false)
                            }
                        }
                    }
                } else {
                    Modifier
                }
            )
            .semantics { contentDescription = "原生模式暂停与重定位区" }
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun ScrollWheelRail(
    controller: PocketMouseInputController,
    isConnected: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .background(
                color = if (isConnected) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                shape = shape
            )
            .then(
                if (isConnected) {
                    Modifier.pointerInput(controller) {
                        awaitPointerEventScope {
                            var lastY: Float? = null
                            while (true) {
                                val event = awaitPointerEvent()
                                when (event.type) {
                                    PointerEventType.Press -> {
                                        event.changes.forEach { change ->
                                            if (lastY == null) lastY = change.position.y
                                            change.consume()
                                        }
                                    }

                                    PointerEventType.Move -> {
                                        event.changes.filter { it.pressed }.forEach { change ->
                                            val previous = lastY
                                            if (previous != null) {
                                                val dy = change.position.y - previous
                                                if (dy != 0f) controller.onScroll(dy)
                                            }
                                            lastY = change.position.y
                                            change.consume()
                                        }
                                    }

                                    PointerEventType.Release -> {
                                        lastY = null
                                        event.changes.forEach { it.consume() }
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
            .semantics { contentDescription = "滚轮，上下滑动" }
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("▲", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "滚\n轮",
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )
            Text("▼", style = MaterialTheme.typography.titleMedium)
        }
    }
}

private fun Context.findLifecycleOwner(): LifecycleOwner? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is LifecycleOwner) return current
        current = current.baseContext
    }
    return null
}
