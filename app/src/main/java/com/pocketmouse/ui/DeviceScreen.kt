package com.pocketmouse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketmouse.bluetooth.BondedDevice
import com.pocketmouse.bluetooth.ErrorMessages
import com.pocketmouse.bluetooth.HidConnectionState
import com.pocketmouse.bluetooth.HidRegistrationState
import com.pocketmouse.bluetooth.HidRuntimeState
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.compatibility.CompatibilityChecker
import com.pocketmouse.data.LastDevice
import com.pocketmouse.diagnostics.DiagnosticSnapshotProvider

/**
 * 页面 B：设备页（docs/06 §3），诊断信息作为二级入口放在本页。
 */
@Composable
fun DeviceScreen(
    manager: HidDeviceManager,
    state: HidRuntimeState,
    proxyReady: Boolean,
    bluetoothEnabled: Boolean,
    permissionsGranted: Boolean,
    bondedDevices: List<BondedDevice>,
    lastDevice: LastDevice?,
    checker: CompatibilityChecker,
    snapshotProvider: DiagnosticSnapshotProvider,
    onRequestPermissions: () -> Unit,
    onRequestNewConnection: () -> Unit,
    onConnect: (String) -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onClearLastDevice: () -> Unit,
    onForgetDevice: (String) -> Unit,
    onToggleM0Verification: () -> Unit
) {
    val isConnected = state.connection == HidConnectionState.CONNECTED
    val currentName = connectedDeviceName(state, bondedDevices)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("设备", style = MaterialTheme.typography.titleLarge)

        SectionCard("状态") {
            StatusRow("蓝牙", if (bluetoothEnabled) "已开启" else "已关闭")
            StatusRow("HID Profile", if (proxyReady) "可用" else "不可用/检测中")
            StatusRow("HID 注册", registrationLabel(state.registration))
            StatusRow("HID 连接", connectionLabel(state.connection))
            StatusRow("当前电脑", currentName ?: "无")
            Text(
                text = statusHint(
                    state = state,
                    permissionsGranted = permissionsGranted,
                    bluetoothEnabled = bluetoothEnabled,
                    deviceName = currentName
                ),
                style = MaterialTheme.typography.bodySmall
            )
            ErrorMessages.messageFor(state.lastErrorCode)?.let {
                Text(
                    text = "提示：$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        SectionCard("连接电脑") {
            if (!permissionsGranted) {
                Button(
                    onClick = onRequestPermissions,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("授予附近设备权限")
                }
            }
            Button(
                onClick = onRequestNewConnection,
                enabled = permissionsGranted && bluetoothEnabled,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = CompactButtonPadding
            ) {
                Text("连接新电脑")
            }
            OutlinedButton(
                onClick = onOpenBluetoothSettings,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = CompactButtonPadding
            ) {
                Text("打开系统蓝牙设置")
            }
            Text(
                text = "点击「连接新电脑」后先确认系统可发现性提示，再在 Windows 的「设置 > 蓝牙和设备 > 添加设备 > 蓝牙」中选择本机，" +
                    "完成系统配对后等待鼠标连接。不同 Windows 版本的菜单名称可能略有差异。",
                style = MaterialTheme.typography.bodySmall
            )
        }

        SectionCard("本应用配对/连接的电脑") {
            if (bondedDevices.isEmpty()) {
                Text(
                    text = "暂无本应用配对或连接过的电脑。点击「连接新电脑」并完成与 Windows 的配对后，会显示在这里；" +
                        "手机系统里其他蓝牙设备（耳机、手环等）不会列出。",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                bondedDevices.forEach { device ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = device.name ?: "未知设备",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = maskDeviceAddress(device.address) +
                                    if (lastDevice?.address.equals(device.address, ignoreCase = true)) " · 上次连接" else "",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        OutlinedButton(
                            onClick = { onConnect(device.address) },
                            enabled = permissionsGranted && proxyReady && !isConnected,
                            contentPadding = CompactButtonPadding
                        ) {
                            Text("重新连接", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { onForgetDevice(device.address) },
                            enabled = !isConnected || state.connectedDeviceAddress != device.address,
                            contentPadding = CompactButtonPadding
                        ) {
                            Text("移除", maxLines = 1)
                        }
                    }
                }
            }
            if (lastDevice != null) {
                OutlinedButton(
                    onClick = onClearLastDevice,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("清除上次设备记录（停用自动重连）")
                }
            }
        }

        DeviceDiagnosticsCard(
            manager = manager,
            checker = checker,
            snapshotProvider = snapshotProvider
        )

        OutlinedButton(
            onClick = onToggleM0Verification,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding
        ) {
            Text("进入 M0 技术验证页")
        }
    }
}

internal fun statusHint(
    state: HidRuntimeState,
    permissionsGranted: Boolean,
    bluetoothEnabled: Boolean,
    deviceName: String?
): String = when {
    !permissionsGranted -> "需要“附近设备”权限才能连接蓝牙电脑"
    !bluetoothEnabled -> "请先打开手机蓝牙"
    state.registration == HidRegistrationState.FAILED ->
        "HID 注册失败，可重试；若设备不提供 HID Device 能力请查看兼容性检测结果"
    state.registration == HidRegistrationState.REGISTERING ||
        state.registration == HidRegistrationState.UNREGISTERING -> "正在准备蓝牙鼠标…"
    state.connection == HidConnectionState.CONNECTED -> "已连接到 ${deviceName ?: "电脑"}"
    state.registration == HidRegistrationState.NOT_REQUESTED ->
        "尚未注册 HID，点击「连接新电脑」开始"
    state.bonded == com.pocketmouse.bluetooth.PairingState.BONDED ->
        "已完成配对，正在等待电脑建立鼠标连接"
    else -> "请确认系统可发现性已开启，并在 Windows 蓝牙设置中添加本机"
}

internal fun registrationLabel(state: HidRegistrationState): String = when (state) {
    HidRegistrationState.NOT_REQUESTED -> "未注册"
    HidRegistrationState.REGISTERING -> "注册中"
    HidRegistrationState.REGISTERED -> "已注册"
    HidRegistrationState.UNREGISTERING -> "注销中"
    HidRegistrationState.FAILED -> "失败"
}

internal fun connectionLabel(state: HidConnectionState): String = when (state) {
    HidConnectionState.DISCONNECTED -> "未连接"
    HidConnectionState.CONNECTING -> "连接中"
    HidConnectionState.CONNECTED -> "已连接"
    HidConnectionState.DISCONNECTING -> "断开中"
    HidConnectionState.UNKNOWN -> "未知"
}
