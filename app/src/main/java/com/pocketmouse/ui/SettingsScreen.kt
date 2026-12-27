package com.pocketmouse.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pocketmouse.data.AccelerationMode
import com.pocketmouse.data.Handedness
import com.pocketmouse.data.InputMode
import com.pocketmouse.data.MouseSettings

/**
 * 页面 C：设置页（docs/06 §5）。所有改动立即写入 DataStore。
 */
@Composable
fun SettingsScreen(
    settings: MouseSettings,
    onUpdate: ((MouseSettings) -> MouseSettings) -> Unit,
    onReset: () -> Unit
) {
    var showResetConfirm by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("设置", style = MaterialTheme.typography.titleLarge)

        SectionCard("操作模式") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingOptionChip(
                    label = "触控板",
                    selected = settings.inputMode == InputMode.TOUCHPAD,
                    onClick = { onUpdate { it.copy(inputMode = InputMode.TOUCHPAD) } }
                )
                SettingOptionChip(
                    label = "原生模式",
                    selected = settings.inputMode == InputMode.AIR_MOUSE,
                    onClick = { onUpdate { it.copy(inputMode = InputMode.AIR_MOUSE) } }
                )
            }
            Text(
                text = when (settings.inputMode) {
                    InputMode.TOUCHPAD ->
                        "触控板：在屏幕大触控区滑动控制光标，轻点左键、双指滚动。"
                    InputMode.AIR_MOUSE ->
                        "原生模式：握持手机并转动来控制光标；下方左右键、右侧滚轮，按住上方区域可暂停并重新定位手部。"
                },
                style = MaterialTheme.typography.bodySmall
            )
        }

        SectionCard("指针速度") {
            val presets = listOf("低" to 0.7f, "中" to 1.0f, "高" to 1.6f)
            val presetName = presets.firstOrNull { kotlin.math.abs(settings.sensitivity - it.second) < 0.01f }?.first
                ?: "自定义"
            Text(
                text = "当前：$presetName",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { (label, value) ->
                    SettingOptionChip(
                        label = label,
                        selected = kotlin.math.abs(settings.sensitivity - value) < 0.01f,
                        onClick = { onUpdate { it.copy(sensitivity = value) } }
                    )
                }
            }
            Slider(
                value = settings.sensitivity,
                onValueChange = { value -> onUpdate { it.copy(sensitivity = value) } },
                valueRange = 0.4f..2.5f,
                modifier = Modifier.semantics { contentDescription = "指针速度" }
            )
        }

        SectionCard("加速度") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AccelerationMode.entries.forEach { mode ->
                    SettingOptionChip(
                        label = when (mode) {
                            AccelerationMode.OFF -> "关闭"
                            AccelerationMode.STANDARD -> "标准"
                            AccelerationMode.ENHANCED -> "增强"
                        },
                        selected = settings.accelerationMode == mode,
                        onClick = { onUpdate { it.copy(accelerationMode = mode) } }
                    )
                }
            }
            Text(
                text = "关闭：匀速移动；标准：慢移稳、快移快；增强：快甩跨屏更快。",
                style = MaterialTheme.typography.bodySmall
            )
        }

        SectionCard("滚动速度") {
            val scrollPresets = listOf("低" to 0.7f, "中" to 1.0f, "高" to 1.5f)
            val scrollPresetName = scrollPresets.firstOrNull {
                kotlin.math.abs(settings.scrollSensitivity - it.second) < 0.01f
            }?.first ?: "自定义"
            Text(
                text = "当前：$scrollPresetName",
                style = MaterialTheme.typography.bodySmall
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                scrollPresets.forEach { (label, value) ->
                    SettingOptionChip(
                        label = label,
                        selected = kotlin.math.abs(settings.scrollSensitivity - value) < 0.01f,
                        onClick = { onUpdate { it.copy(scrollSensitivity = value) } }
                    )
                }
            }
            Slider(
                value = settings.scrollSensitivity,
                onValueChange = { value -> onUpdate { it.copy(scrollSensitivity = value) } },
                valueRange = 0.5f..2.0f,
                modifier = Modifier.semantics { contentDescription = "滚动速度" }
            )
        }

        SectionCard("操作与反馈") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingOptionChip(
                    label = "右手模式",
                    selected = settings.handedness == Handedness.RIGHT,
                    onClick = { onUpdate { it.copy(handedness = Handedness.RIGHT) } }
                )
                SettingOptionChip(
                    label = "左手模式",
                    selected = settings.handedness == Handedness.LEFT,
                    onClick = { onUpdate { it.copy(handedness = Handedness.LEFT) } }
                )
            }
            SettingSwitch(
                title = "触控区单击",
                checked = settings.tapToClickEnabled,
                onCheckedChange = { value -> onUpdate { it.copy(tapToClickEnabled = value) } }
            )
            SettingSwitch(
                title = "触觉反馈（点击/滚轮/拖拽）",
                checked = settings.hapticFeedbackEnabled,
                onCheckedChange = { value -> onUpdate { it.copy(hapticFeedbackEnabled = value) } }
            )
            SettingSwitch(
                title = "按键提示音（受系统音量影响）",
                checked = settings.soundFeedbackEnabled,
                onCheckedChange = { value -> onUpdate { it.copy(soundFeedbackEnabled = value) } }
            )
            SettingSwitch(
                title = "鼠标页屏幕常亮",
                checked = settings.keepScreenOnInMousePage,
                onCheckedChange = { value -> onUpdate { it.copy(keepScreenOnInMousePage = value) } }
            )
        }

        SectionCard("拖拽") {
            val onlyLongPress = settings.longPressDragEnabled && !settings.lockedDragEnabled
            val onlyLockedDrag = !settings.longPressDragEnabled && settings.lockedDragEnabled
            SettingSwitch(
                title = "长按拖拽",
                checked = settings.longPressDragEnabled,
                enabled = !onlyLongPress,
                onCheckedChange = { value -> onUpdate { it.copy(longPressDragEnabled = value) } }
            )
            SettingSwitch(
                title = "锁定拖拽",
                checked = settings.lockedDragEnabled,
                enabled = !onlyLockedDrag,
                onCheckedChange = { value -> onUpdate { it.copy(lockedDragEnabled = value) } }
            )
            Text(
                text = "长按拖拽与锁定拖拽至少保留一项开启。",
                style = MaterialTheme.typography.bodySmall
            )
        }

        OutlinedButton(
            onClick = { showResetConfirm = true },
            modifier = Modifier.fillMaxWidth(),
            contentPadding = CompactButtonPadding
        ) {
            Text("恢复默认设置")
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("恢复默认设置") },
            text = { Text("将清除全部本地鼠标与手势设置，已配对设备不受影响。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showResetConfirm = false
                        onReset()
                    }
                ) {
                    Text("确认")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun SettingOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp)
            .background(
                color = if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = shape
            )
            .then(
                if (!selected) {
                    Modifier.border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
                } else {
                    Modifier
                }
            )
            .clickable(onClick = onClick)
            .semantics {
                contentDescription = label
                role = androidx.compose.ui.semantics.Role.Button
            }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary
            else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun SettingSwitch(
    title: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.semantics { contentDescription = title }
        )
    }
}
