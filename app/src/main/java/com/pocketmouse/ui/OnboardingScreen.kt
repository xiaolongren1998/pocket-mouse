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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pocketmouse.bluetooth.ErrorMessages
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.bluetooth.HidRegistrationState
import com.pocketmouse.compatibility.CompatibilityResult
import com.pocketmouse.compatibility.CompatibilityStatus

/**
 * 首次连接一次性引导（docs/06 §4）。
 * 引导只出现一次；连接可在之后随时从「设备」页发起。
 */
@Composable
fun OnboardingScreen(
    manager: HidDeviceManager,
    permissionsGranted: Boolean,
    bluetoothEnabled: Boolean,
    compatibility: CompatibilityResult?,
    onRequestPermissions: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onFinish: () -> Unit
) {
    val state by manager.state.collectAsState()

    // Step 2：权限与蓝牙就绪后自动注册 HID
    LaunchedEffect(permissionsGranted, bluetoothEnabled) {
        if (permissionsGranted && bluetoothEnabled) manager.ensureRegistered()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("欢迎使用 Pocket Mouse", style = MaterialTheme.typography.titleLarge)
        Text(
            "把手机变成标准蓝牙鼠标，电脑端无需安装程序、无需账号、无广告。",
            style = MaterialTheme.typography.bodyMedium
        )

        SectionCard("Step 1 · 授予附近设备权限") {
            Text(
                "仅用于本机蓝牙 HID 连接与可发现性，不扫描周围设备、不收集位置。",
                style = MaterialTheme.typography.bodySmall
            )
            if (!permissionsGranted) {
                Button(
                    onClick = onRequestPermissions,
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = CompactButtonPadding
                ) {
                    Text("授予权限")
                }
            } else {
                StatusRow("权限状态", "已授予")
            }
            if (!bluetoothEnabled) {
                Text("请先打开手机蓝牙。", style = MaterialTheme.typography.bodySmall)
            }
        }

        SectionCard("Step 2 · 注册 HID 鼠标") {
            StatusRow(
                "注册状态",
                when (state.registration) {
                    HidRegistrationState.REGISTERED -> "已注册"
                    HidRegistrationState.REGISTERING -> "注册中"
                    HidRegistrationState.FAILED -> "失败，可重试"
                    HidRegistrationState.UNREGISTERING -> "注销中"
                    HidRegistrationState.NOT_REQUESTED -> "等待权限与蓝牙"
                }
            )
            Text(
                "由 App 自动完成；若设备不支持 Android 蓝牙 HID Device 能力，将在此提示。",
                style = MaterialTheme.typography.bodySmall
            )
            if (compatibility != null && compatibility.status != CompatibilityStatus.SUPPORTED) {
                Text(
                    text = compatibility.userMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                compatibility.reasonCode?.let {
                    Text("错误码: $it", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        SectionCard("Step 3 · 允许系统发现本机") {
            Text(
                "点击后由 Android 系统弹出可发现性确认页；确认页返回后 App 会自动恢复 HID 注册。",
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = onRequestDiscoverable,
                enabled = permissionsGranted && bluetoothEnabled,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = CompactButtonPadding
            ) {
                Text("允许发现(120s)")
            }
        }

        SectionCard("Step 4～5 · 在 Windows 添加手机") {
            Text(
                "在 Windows 打开「设置 > 蓝牙和设备 > 添加设备 > 蓝牙」，选择本机（Pocket Mouse）并完成系统配对，" +
                    "随后等待鼠标连接建立。不同 Windows 版本的菜单名称可能略有差异。",
                style = MaterialTheme.typography.bodySmall
            )
            StatusRow(
                "HID 连接",
                when (state.connection) {
                    com.pocketmouse.bluetooth.HidConnectionState.CONNECTED -> "已连接"
                    com.pocketmouse.bluetooth.HidConnectionState.CONNECTING -> "连接中"
                    else -> "未连接"
                }
            )
            ErrorMessages.messageFor(state.lastErrorCode)?.let {
                Text(
                    text = "提示：$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        SectionCard("Step 6 · 开始使用") {
            Text(
                "单指移动光标，单指轻点/双击为左键，双指上下滑动为滚轮，长按后移动可拖拽；" +
                    "也可使用底部独立左右键和锁定拖拽。",
                style = MaterialTheme.typography.bodySmall
            )
            Button(
                onClick = onFinish,
                modifier = Modifier.fillMaxWidth(),
                contentPadding = CompactButtonPadding
            ) {
                Text("进入鼠标页")
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onFinish) {
                Text("跳过引导（之后可在设备页随时连接）")
            }
        }
    }
}
