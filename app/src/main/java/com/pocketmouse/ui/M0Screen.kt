package com.pocketmouse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pocketmouse.bluetooth.BondedDevice
import com.pocketmouse.bluetooth.HidConnectionState
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.bluetooth.HidRegistrationState
import com.pocketmouse.bluetooth.PairingState
import com.pocketmouse.hid.MouseButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val CompactButtonPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp)

/**
 * M0 技术验证页：只验证真实 HID 链路，不是最终产品 UI。
 */
@Composable
fun M0Screen(
    manager: HidDeviceManager,
    onRequestPermissions: () -> Unit,
    onRequestDiscoverable: () -> Unit
) {
    val state by manager.state.collectAsState()
    val proxyReady by manager.proxyReady.collectAsState()
    val bluetoothEnabled by manager.bluetoothEnabled.collectAsState()
    val logs by manager.logs.collectAsState()
    val permissionsGranted by manager.permissionsGranted.collectAsState()
    var bondedDevices by remember { mutableStateOf(emptyList<BondedDevice>()) }

    LaunchedEffect(state.registration, state.connection, state.bonded, proxyReady, permissionsGranted) {
        bondedDevices = withContext(Dispatchers.Default) { manager.bondedDevices() }
    }

    val isConnected = state.connection == HidConnectionState.CONNECTED

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Pocket Mouse · M0 技术验证", style = MaterialTheme.typography.titleLarge)
        Text(
            "仅用于实机验证 Android 蓝牙 HID 鼠标链路，非最终产品界面。",
            style = MaterialTheme.typography.bodySmall
        )

        SectionCard("运行状态") {
            StatusRow("必需权限", if (permissionsGranted) "已授予" else "未授予")
            StatusRow("蓝牙开关", if (bluetoothEnabled) "已开启" else "已关闭")
            StatusRow("HID Profile", if (proxyReady) "可用" else "未就绪")
            StatusRow("HID 注册", registrationLabel(state.registration))
            StatusRow("HID 连接", connectionLabel(state.connection))
            StatusRow("配对状态", pairingLabel(state.bonded))
            StatusRow("当前电脑", state.connectedDeviceAddress?.let(::maskAddress) ?: "无")
            StatusRow("最近错误码", state.lastErrorCode ?: "无")
        }

        SectionCard("连接准备") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onRequestPermissions,
                    enabled = !permissionsGranted,
                    modifier = Modifier.weight(1f),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("授予权限", maxLines = 1)
                }
                Button(
                    onClick = { manager.acquireProfile() },
                    enabled = permissionsGranted && bluetoothEnabled && !proxyReady,
                    modifier = Modifier.weight(1f),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("获取 Profile", maxLines = 1)
                }
                Button(
                    onClick = { manager.register() },
                    enabled = proxyReady &&
                        state.registration != HidRegistrationState.REGISTERED &&
                        state.registration != HidRegistrationState.REGISTERING,
                    modifier = Modifier.weight(1f),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("注册 HID", maxLines = 1)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { manager.unregister() },
                    enabled = proxyReady && state.registration == HidRegistrationState.REGISTERED,
                    modifier = Modifier.weight(1f),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("注销 HID", maxLines = 1)
                }
                OutlinedButton(
                    onClick = onRequestDiscoverable,
                    enabled = permissionsGranted && bluetoothEnabled,
                    modifier = Modifier.weight(1f),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("允许发现(120s)", maxLines = 1)
                }
            }
            Text(
                "顺序：授予权限 → 允许发现(120s) → 获取 Profile → 注册 HID → 在 Windows 蓝牙设置中添加本机 → 等待 HID 连接。" +
                    "系统可发现性确认页会让 App 短暂退到后台，返回前台后将自动重新注册 HID。",
                style = MaterialTheme.typography.bodySmall
            )
        }

        SectionCard("已配对设备") {
            if (bondedDevices.isEmpty()) {
                Text(
                    "暂无已配对设备。Windows 端完成配对后会显示在这里。",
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
                            Text(device.name ?: "未知设备", style = MaterialTheme.typography.bodyMedium)
                            Text(maskAddress(device.address), style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(
                            onClick = { manager.connect(device.address) },
                            enabled = proxyReady && permissionsGranted && !isConnected,
                            contentPadding = CompactButtonPadding
                        ) {
                            Text("连接")
                        }
                    }
                }
            }
        }

        SectionCard("报告测试（需 HID 已连接）") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TestButton("上移", enabled = isConnected, modifier = Modifier.weight(1f)) {
                    manager.move(0, -MOVE_STEP)
                }
                TestButton("下移", enabled = isConnected, modifier = Modifier.weight(1f)) {
                    manager.move(0, MOVE_STEP)
                }
                TestButton("左移", enabled = isConnected, modifier = Modifier.weight(1f)) {
                    manager.move(-MOVE_STEP, 0)
                }
                TestButton("右移", enabled = isConnected, modifier = Modifier.weight(1f)) {
                    manager.move(MOVE_STEP, 0)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TestButton("左键单击", enabled = isConnected, modifier = Modifier.weight(1f)) {
                    manager.click(MouseButton.LEFT)
                }
                TestButton("右键单击", enabled = isConnected, modifier = Modifier.weight(1f)) {
                    manager.click(MouseButton.RIGHT)
                }
                TestButton("滚轮上", enabled = isConnected, modifier = Modifier.weight(1f)) {
                    manager.scroll(-1)
                }
                TestButton("滚轮下", enabled = isConnected, modifier = Modifier.weight(1f)) {
                    manager.scroll(1)
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { manager.releaseAll() },
                    enabled = isConnected,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("发送全释放报告")
                }
            }
        }

        TouchpadVerificationCard(manager = manager, isConnected = isConnected)

        SectionCard("日志（最新在前）") {
            if (logs.isEmpty()) {
                Text("暂无日志", style = MaterialTheme.typography.bodySmall)
            }
            logs.takeLast(MAX_VISIBLE_LOGS).reversed().forEach { line ->
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
internal fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun StatusRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun TestButton(
    label: String,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier,
        contentPadding = CompactButtonPadding
    ) {
        Text(label, maxLines = 1)
    }
}

private fun registrationLabel(state: HidRegistrationState): String = when (state) {
    HidRegistrationState.NOT_REQUESTED -> "未发起"
    HidRegistrationState.REGISTERING -> "注册中"
    HidRegistrationState.REGISTERED -> "已注册"
    HidRegistrationState.UNREGISTERING -> "注销中"
    HidRegistrationState.FAILED -> "失败"
}

private fun connectionLabel(state: HidConnectionState): String = when (state) {
    HidConnectionState.DISCONNECTED -> "未连接"
    HidConnectionState.CONNECTING -> "连接中"
    HidConnectionState.CONNECTED -> "已连接"
    HidConnectionState.DISCONNECTING -> "断开中"
    HidConnectionState.UNKNOWN -> "未知"
}

private fun pairingLabel(state: PairingState): String = when (state) {
    PairingState.NOT_BONDED -> "未配对"
    PairingState.BONDING -> "配对中"
    PairingState.BONDED -> "已配对"
    PairingState.BOND_NONE -> "未配对"
    PairingState.UNKNOWN -> "未知"
}

private fun maskAddress(address: String): String {
    val parts = address.split(":")
    return if (parts.size >= 2) "**:**:**:${parts.takeLast(2).joinToString(":")}" else "****"
}

private const val MOVE_STEP = 20
private const val MAX_VISIBLE_LOGS = 60
