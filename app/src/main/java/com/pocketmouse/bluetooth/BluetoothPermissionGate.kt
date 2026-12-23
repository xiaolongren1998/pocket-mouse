package com.pocketmouse.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * 权限检查（只检查，不弹窗）。弹窗由 UI 层通过 Activity Result API 发起。
 * Android 12+ 需要 BLUETOOTH_CONNECT / BLUETOOTH_ADVERTISE；
 * Android 11 及以下使用 Manifest 中声明的 legacy 蓝牙权限（安装时授予）。
 */
object BluetoothPermissionGate {

    // Manifest.permission.BLUETOOTH_* 为编译期内联字符串常量，仅在 API 31+ 分支使用
    @SuppressLint("InlinedApi")
    fun requiredPermissions(apiLevel: Int = Build.VERSION.SDK_INT): List<String> =
        if (apiLevel >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            emptyList()
        }

    fun missingPermissions(context: Context): List<String> =
        requiredPermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }

    fun hasAllPermissions(context: Context): Boolean = missingPermissions(context).isEmpty()
}
