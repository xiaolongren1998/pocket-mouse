package com.pocketmouse.ui

import com.pocketmouse.bluetooth.BondedDevice
import com.pocketmouse.bluetooth.HidConnectionState
import com.pocketmouse.bluetooth.HidRegistrationState
import com.pocketmouse.bluetooth.HidRuntimeState
import com.pocketmouse.bluetooth.PairingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UiStateTextTest {

    @Test
    fun maskDeviceAddress_hidesAllButLastTwoOctets() {
        assertEquals("**:**:**:EE:79", maskDeviceAddress("AA:BB:CC:DD:EE:79"))
        assertEquals("****", maskDeviceAddress("invalid"))
    }

    @Test
    fun connectedDeviceName_prefersBondedNameAndFallsBackToMaskedAddress() {
        val state = HidRuntimeState(connectedDeviceAddress = "AA:BB:CC:DD:EE:79")
        assertEquals(
            "LAPTOP",
            connectedDeviceName(state, listOf(BondedDevice("LAPTOP", "AA:BB:CC:DD:EE:79")))
        )
        assertEquals("**:**:**:EE:79", connectedDeviceName(state, emptyList()))
        assertNull(connectedDeviceName(HidRuntimeState(), emptyList()))
    }

    @Test
    fun registrationAndConnectionLabels_coverAllStates() {
        assertEquals("未注册", registrationLabel(HidRegistrationState.NOT_REQUESTED))
        assertEquals("注册中", registrationLabel(HidRegistrationState.REGISTERING))
        assertEquals("已注册", registrationLabel(HidRegistrationState.REGISTERED))
        assertEquals("注销中", registrationLabel(HidRegistrationState.UNREGISTERING))
        assertEquals("失败", registrationLabel(HidRegistrationState.FAILED))
        assertEquals("未连接", connectionLabel(HidConnectionState.DISCONNECTED))
        assertEquals("连接中", connectionLabel(HidConnectionState.CONNECTING))
        assertEquals("已连接", connectionLabel(HidConnectionState.CONNECTED))
        assertEquals("断开中", connectionLabel(HidConnectionState.DISCONNECTING))
        assertEquals("未知", connectionLabel(HidConnectionState.UNKNOWN))
    }

    @Test
    fun statusHint_coversPermissionBluetoothFailureAndNotRequested() {
        val base = HidRuntimeState()
        assertEquals(
            "需要“附近设备”权限才能连接蓝牙电脑",
            statusHint(base, permissionsGranted = false, bluetoothEnabled = true, deviceName = null)
        )
        assertEquals(
            "请先打开手机蓝牙",
            statusHint(base, permissionsGranted = true, bluetoothEnabled = false, deviceName = null)
        )
        assertTrue(
            statusHint(
                base.copy(registration = HidRegistrationState.FAILED),
                permissionsGranted = true,
                bluetoothEnabled = true,
                deviceName = null
            ).contains("HID 注册失败")
        )
        assertTrue(
            statusHint(base, permissionsGranted = true, bluetoothEnabled = true, deviceName = null)
                .contains("尚未注册")
        )
        assertEquals(
            "已连接到 LAPTOP",
            statusHint(
                base.copy(
                    registration = HidRegistrationState.REGISTERED,
                    connection = HidConnectionState.CONNECTED
                ),
                permissionsGranted = true,
                bluetoothEnabled = true,
                deviceName = "LAPTOP"
            )
        )
        assertEquals(
            "已完成配对，正在等待电脑建立鼠标连接",
            statusHint(
                base.copy(
                    registration = HidRegistrationState.REGISTERED,
                    bonded = PairingState.BONDED
                ),
                permissionsGranted = true,
                bluetoothEnabled = true,
                deviceName = null
            )
        )
    }
}
