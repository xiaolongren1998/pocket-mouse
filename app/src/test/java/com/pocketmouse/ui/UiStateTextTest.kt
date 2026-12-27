package com.pocketmouse.ui

import com.pocketmouse.bluetooth.BondedDevice
import com.pocketmouse.bluetooth.HidConnectionState
import com.pocketmouse.bluetooth.HidRegistrationState
import com.pocketmouse.bluetooth.HidRuntimeState
import com.pocketmouse.bluetooth.PairingState
import com.pocketmouse.bluetooth.reconnectDelayMs
import com.pocketmouse.bluetooth.shouldAutoReconnect
import com.pocketmouse.data.LastDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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

    @Test
    fun appPairedDevices_onlyKeepsSystemBondedDevicesKnownToThisApp() {
        val systemBonded = listOf(
            BondedDevice("LAPTOP-K8CS7JON", "AA:BB:CC:DD:EE:79"),
            BondedDevice("Headphones", "11:22:33:44:55:66"),
            BondedDevice(null, "AA:BB:CC:DD:EE:80")
        )
        val known = listOf(
            LastDevice("AA:BB:CC:DD:EE:79", "LAPTOP-K8CS7JON", 123L),
            LastDevice("aa:bb:cc:dd:ee:80", "Saved-Laptop", null)
        )
        val named = namedBondedDevices(systemBonded, known)
        val filtered = appPairedDevices(named, known)
        assertEquals(2, filtered.size)
        assertEquals("LAPTOP-K8CS7JON", filtered[0].name)
        assertEquals("Saved-Laptop", filtered[1].name)
        assertTrue(appPairedDevices(named, emptyList()).isEmpty())
    }

    @Test
    fun shouldAutoReconnect_requiresBothTargetAndCurrentBond() {
        assertTrue(shouldAutoReconnect("AA:BB:CC:DD:EE:79", listOf("aa:bb:cc:dd:ee:79")))
        assertFalse(shouldAutoReconnect(null, listOf("AA:BB:CC:DD:EE:79")))
        assertFalse(shouldAutoReconnect("AA:BB:CC:DD:EE:79", listOf("11:22:33:44:55:66")))
        assertFalse(shouldAutoReconnect("AA:BB:CC:DD:EE:79", emptyList()))
    }

    @Test
    fun reconnectDelayMs_backsOffThenStops() {
        assertEquals(1_000L, reconnectDelayMs(0))
        assertEquals(3_000L, reconnectDelayMs(1))
        assertEquals(8_000L, reconnectDelayMs(2))
        assertNull(reconnectDelayMs(3))
        assertNull(reconnectDelayMs(-1))
    }
}
