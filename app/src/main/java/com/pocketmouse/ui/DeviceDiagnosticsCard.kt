package com.pocketmouse.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pocketmouse.bluetooth.ErrorMessages
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.compatibility.CompatibilityChecker
import com.pocketmouse.compatibility.CompatibilityResult
import com.pocketmouse.compatibility.CompatibilityStatus
import com.pocketmouse.data.DiagnosticSnapshot
import com.pocketmouse.diagnostics.DiagnosticSnapshotProvider
import com.pocketmouse.diagnostics.toDisplayText
import kotlinx.coroutines.launch

/**
 * 兼容性检测与本地诊断展示，供 M2 验证页与 M3 设备页复用。
 */
@Composable
fun DeviceDiagnosticsCard(
    manager: HidDeviceManager,
    checker: CompatibilityChecker,
    snapshotProvider: DiagnosticSnapshotProvider
) {
    val state by manager.state.collectAsState()
    val proxyReady by manager.proxyReady.collectAsState()
    val scope = rememberCoroutineScope()
    var compatibility by remember { mutableStateOf<CompatibilityResult?>(null) }
    var checking by remember { mutableStateOf(false) }
    var snapshot by remember { mutableStateOf<DiagnosticSnapshot?>(null) }

    fun runCheck() {
        scope.launch {
            checking = true
            compatibility = checker.check()
            checking = false
        }
    }

    LaunchedEffect(Unit) { runCheck() }

    SectionCard("兼容性检测与诊断") {
        val current = compatibility
        StatusRow(
            "兼容性检测结果",
            if (checking) "检测中" else current?.status?.label() ?: "未检测"
        )
        if (current != null && current.status != CompatibilityStatus.SUPPORTED) {
            Text(current.userMessage, style = MaterialTheme.typography.bodySmall)
            current.reasonCode?.let {
                Text("错误码: $it", style = MaterialTheme.typography.bodySmall)
            }
        }
        val errorMessage = ErrorMessages.messageFor(state.lastErrorCode)
        if (errorMessage != null) {
            Text("状态提示: $errorMessage", style = MaterialTheme.typography.bodySmall)
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = { runCheck() },
                enabled = !checking,
                modifier = Modifier.weight(1f),
                contentPadding = CompactButtonPadding
            ) {
                Text(if (checking) "检测中…" else "运行兼容性检测", maxLines = 1)
            }
            OutlinedButton(
                onClick = {
                    snapshot = snapshotProvider.capture(manager.state.value, manager.proxyReady.value)
                },
                modifier = Modifier.weight(1f),
                contentPadding = CompactButtonPadding
            ) {
                Text("查看诊断", maxLines = 1)
            }
        }
        snapshot?.let { snap ->
            Text(
                text = snap.toDisplayText(),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

private fun CompatibilityStatus.label(): String = when (this) {
    CompatibilityStatus.CHECKING -> "检测中"
    CompatibilityStatus.SUPPORTED -> "支持"
    CompatibilityStatus.UNSUPPORTED_API -> "Android 版本不支持"
    CompatibilityStatus.NO_BLUETOOTH -> "无蓝牙硬件"
    CompatibilityStatus.HID_PROFILE_UNAVAILABLE -> "不支持 HID Device"
    CompatibilityStatus.PERMISSION_REQUIRED -> "需要权限"
    CompatibilityStatus.BLUETOOTH_OFF -> "蓝牙未开启"
    CompatibilityStatus.UNKNOWN -> "未知"
}
