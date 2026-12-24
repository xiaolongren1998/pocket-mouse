package com.pocketmouse.bluetooth

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.pocketmouse.hid.HidDescriptor
import com.pocketmouse.hid.HidReportBuilder
import com.pocketmouse.hid.MouseButton
import com.pocketmouse.hid.MouseReportSender
import com.pocketmouse.hid.ReportTransport
import com.pocketmouse.input.MouseCommand
import com.pocketmouse.input.MouseCommandSink
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * M0 HID 技术验证核心：
 * - 获取 BluetoothHidDevice Profile Proxy
 * - 注册 HID 应用（以 onAppStatusChanged 回调为注册成功的唯一依据）
 * - 监听 Bond 与 HID 连接状态（以 onConnectionStateChanged 的 STATE_CONNECTED 为可操作依据）
 * - 通过 4 字节基础鼠标报告控制光标
 *
 * 注意：BluetoothHidDevice 要求 App 处于前台；进入后台可能被系统注销，由回调驱动状态更新。
 */
class HidDeviceManager(context: Context) : MouseCommandSink {

    private val appContext = context.applicationContext
    private val adapter: BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val mainExecutor = ContextCompat.getMainExecutor(appContext)
    private val sendExecutor = Executors.newSingleThreadExecutor()
    private val closed = AtomicBoolean(false)

    private val _state = MutableStateFlow(HidRuntimeState())
    val state: StateFlow<HidRuntimeState> = _state.asStateFlow()

    private val _proxyReady = MutableStateFlow(false)
    val proxyReady: StateFlow<Boolean> = _proxyReady.asStateFlow()

    private val _bluetoothEnabled = MutableStateFlow(isBluetoothEnabled())
    val bluetoothEnabled: StateFlow<Boolean> = _bluetoothEnabled.asStateFlow()

    private val _permissionsGranted = MutableStateFlow(BluetoothPermissionGate.hasAllPermissions(appContext))
    val permissionsGranted: StateFlow<Boolean> = _permissionsGranted.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    @Volatile
    private var hidDevice: BluetoothHidDevice? = null

    @Volatile
    private var connectedDevice: BluetoothDevice? = null

    private var profileRequested = false
    private var unregisterRequested = false
    private var registerWhenProxyReady = false

    private val sender = MouseReportSender(object : ReportTransport {
        override val isReady: Boolean
            get() = hidDevice != null && connectedDevice != null

        override fun sendRaw(report: ByteArray): Boolean {
            val proxy = hidDevice ?: return false
            val device = connectedDevice ?: return false
            return try {
                proxy.sendReport(device, HidReportBuilder.REPORT_ID, report)
            } catch (e: SecurityException) {
                Log.w(TAG, "sendReport SecurityException", e)
                false
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "sendReport IllegalArgumentException", e)
                false
            }
        }
    })

    private val hidCallback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            if (closed.get()) return
            log("onAppStatusChanged: registered=$registered, pluggedDevice=${pluggedDevice?.let(::describeDevice) ?: "null"}")
            if (registered) {
                unregisterRequested = false
                _state.update { it.copy(registration = HidRegistrationState.REGISTERED, lastErrorCode = null) }
                if (pluggedDevice != null) {
                    val bonded = mapBondState(safeBondState(pluggedDevice))
                    _state.update { it.copy(bonded = bonded) }
                }
            } else {
                val wasUnregister = unregisterRequested
                unregisterRequested = false
                val previousRegistration = _state.value.registration
                val errorCode = when {
                    wasUnregister -> null
                    previousRegistration == HidRegistrationState.REGISTERED -> ErrorCodes.APP_BACKGROUND_UNREGISTERED
                    else -> ErrorCodes.HID_REGISTER_FAILED
                }
                connectedDevice = null
                _state.update {
                    it.copy(
                        registration = if (wasUnregister) {
                            HidRegistrationState.NOT_REQUESTED
                        } else {
                            HidRegistrationState.FAILED
                        },
                        connection = HidConnectionState.DISCONNECTED,
                        connectedDeviceAddress = null,
                        lastErrorCode = errorCode
                    )
                }
                runOnSendExecutor { sender.reset() }
                if (!wasUnregister) {
                    log("HID 应用未处于注册状态（error=$errorCode），若 App 刚退到后台请返回前台重新注册")
                }
            }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, connectionState: Int) {
            if (closed.get()) return
            val mapped = when (connectionState) {
                BluetoothProfile.STATE_CONNECTED -> HidConnectionState.CONNECTED
                BluetoothProfile.STATE_CONNECTING -> HidConnectionState.CONNECTING
                BluetoothProfile.STATE_DISCONNECTED -> HidConnectionState.DISCONNECTED
                BluetoothProfile.STATE_DISCONNECTING -> HidConnectionState.DISCONNECTING
                else -> HidConnectionState.UNKNOWN
            }
            log("onConnectionStateChanged: ${describeDevice(device)} -> $mapped")
            when (mapped) {
                HidConnectionState.CONNECTED -> {
                    connectedDevice = device
                    _state.update {
                        it.copy(
                            connection = HidConnectionState.CONNECTED,
                            connectedDeviceAddress = safeAddress(device),
                            bonded = PairingState.BONDED,
                            lastErrorCode = null
                        )
                    }
                    // 重连后必须先发送全释放状态，避免上一次会话残留按键
                    runOnSendExecutor { sender.releaseAll() }
                }

                HidConnectionState.DISCONNECTING -> {
                    _state.update { it.copy(connection = HidConnectionState.DISCONNECTING) }
                    // best-effort 释放按键
                    runOnSendExecutor { sender.releaseAll() }
                }

                HidConnectionState.DISCONNECTED -> {
                    connectedDevice = null
                    _state.update {
                        it.copy(
                            connection = HidConnectionState.DISCONNECTED,
                            connectedDeviceAddress = null
                        )
                    }
                    runOnSendExecutor { sender.reset() }
                }

                HidConnectionState.CONNECTING, HidConnectionState.UNKNOWN -> {
                    _state.update { it.copy(connection = mapped) }
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            log("onGetReport: ${describeDevice(device)}, type=$type, id=$id, bufferSize=$bufferSize（M0 未实现 replyReport）")
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray) {
            log("onSetReport: ${describeDevice(device)}, type=$type, id=$id")
        }

        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            log("onSetProtocol: ${describeDevice(device)}, protocol=$protocol")
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            log("onVirtualCableUnplug: ${describeDevice(device)}")
        }
    }

    private val serviceListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile?) {
            if (closed.get()) return
            if (profile != BluetoothProfile.HID_DEVICE) return
            profileRequested = false
            if (proxy is BluetoothHidDevice) {
                hidDevice = proxy
                _proxyReady.value = true
                log("onServiceConnected: 已获得 BluetoothHidDevice Profile Proxy")
                if (registerWhenProxyReady) {
                    registerWhenProxyReady = false
                    log("返回前台恢复：Profile 就绪后自动注册 HID")
                    register()
                }
            } else {
                _proxyReady.value = false
                reportError(ErrorCodes.HID_PROXY_UNAVAILABLE, "onServiceConnected 未返回 BluetoothHidDevice")
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (closed.get()) return
            if (profile != BluetoothProfile.HID_DEVICE) return
            profileRequested = false
            registerWhenProxyReady = false
            hidDevice = null
            connectedDevice = null
            _proxyReady.value = false
            log("onServiceDisconnected: HID Device Profile 已断开")
            _state.update {
                it.copy(
                    registration = HidRegistrationState.NOT_REQUESTED,
                    connection = HidConnectionState.DISCONNECTED,
                    connectedDeviceAddress = null
                )
            }
            runOnSendExecutor { sender.reset() }
        }
    }

    private val bondStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothDevice.ACTION_BOND_STATE_CHANGED) return
            val device = extractDevice(intent)
            val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
            val mapped = mapBondState(bondState)
            log("Bond 状态变化: ${device?.let(::describeDevice) ?: "未知设备"} -> $mapped")
            val current = connectedDevice
            val currentAddress = current?.let(::safeAddress)
            val deviceAddress = device?.let(::safeAddress)
            val isRelevant = currentAddress == null || deviceAddress == null || currentAddress == deviceAddress
            if (isRelevant) {
                _state.update {
                    it.copy(
                        bonded = mapped,
                        lastErrorCode = if (mapped == PairingState.BONDED) null else it.lastErrorCode
                    )
                }
            }
        }
    }

    private val adapterStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            val newState = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
            val enabled = newState == BluetoothAdapter.STATE_ON
            _bluetoothEnabled.value = enabled
            log("蓝牙开关状态变化: enabled=$enabled")
            if (!enabled) {
                connectedDevice = null
                _state.update {
                    it.copy(
                        connection = HidConnectionState.DISCONNECTED,
                        connectedDeviceAddress = null,
                        lastErrorCode = ErrorCodes.BT_DISABLED
                    )
                }
                runOnSendExecutor { sender.reset() }
            }
        }
    }

    init {
        try {
            appContext.registerReceiver(
                bondStateReceiver,
                IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
            )
            appContext.registerReceiver(
                adapterStateReceiver,
                IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED)
            )
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "registerReceiver failed", e)
        }
    }

    fun isBluetoothEnabled(): Boolean = try {
        adapter?.isEnabled == true
    } catch (e: SecurityException) {
        false
    }

    /**
     * 获取 HID Device Profile Proxy。结果以 proxyReady StateFlow / onServiceConnected 日志为准。
     */
    fun acquireProfile(): Boolean {
        if (!requirePermissions()) return false
        val adapter = adapter ?: run {
            reportError(ErrorCodes.NO_BLUETOOTH, "设备没有可用蓝牙")
            return false
        }
        if (!isBluetoothEnabled()) {
            reportError(ErrorCodes.BT_DISABLED, "请先打开手机蓝牙")
            return false
        }
        if (hidDevice != null) {
            log("HID Profile Proxy 已就绪，无需重复获取")
            return true
        }
        if (profileRequested) {
            log("Profile Proxy 请求进行中，等待回调")
            return false
        }
        profileRequested = true
        val requested = try {
            adapter.getProfileProxy(appContext, serviceListener, BluetoothProfile.HID_DEVICE)
        } catch (e: SecurityException) {
            log("getProfileProxy SecurityException: ${e.message}")
            false
        }
        if (!requested) {
            profileRequested = false
            reportError(ErrorCodes.HID_PROXY_UNAVAILABLE, "请求 HID Device Profile Proxy 失败")
            return false
        }
        log("已请求 HID Device Profile Proxy，等待 onServiceConnected")
        return true
    }

    /**
     * 发起 HID 应用注册。registerApp 返回 true 只代表请求被接受，必须等待 onAppStatusChanged 回调。
     */
    fun register() {
        if (!requirePermissions()) return
        val proxy = hidDevice ?: run {
            reportError(ErrorCodes.HID_PROXY_UNAVAILABLE, "HID Profile Proxy 尚未就绪")
            return
        }
        val current = _state.value.registration
        if (current == HidRegistrationState.REGISTERING || current == HidRegistrationState.REGISTERED) {
            log("HID 应用已注册或注册中，忽略重复注册")
            return
        }
        val sdp = BluetoothHidDeviceAppSdpSettings(
            SDP_NAME,
            SDP_DESCRIPTION,
            SDP_PROVIDER,
            BluetoothHidDevice.SUBCLASS1_MOUSE,
            HidDescriptor.mouseReportDescriptor
        )
        unregisterRequested = false
        _state.update { it.copy(registration = HidRegistrationState.REGISTERING, lastErrorCode = null) }
        val accepted = try {
            proxy.registerApp(sdp, null, null, mainExecutor, hidCallback)
        } catch (e: SecurityException) {
            refreshPermissions()
            log("registerApp SecurityException: ${e.message}")
            _state.update { it.copy(registration = HidRegistrationState.NOT_REQUESTED) }
            reportError(ErrorCodes.PERMISSION_DENIED, "缺少“附近设备”权限（BLUETOOTH_CONNECT / BLUETOOTH_ADVERTISE）")
            return
        }
        // M0 实机结论：registerApp() 返回 false 仍可能回调 registered=true，
        // 因此返回值只作日志，不判定失败；始终等待 onAppStatusChanged。
        log("registerApp 请求被接受: $accepted（不等于注册成功，等待 onAppStatusChanged）")
    }

    fun unregister() {
        val proxy = hidDevice ?: run {
            log("无法注销：HID Profile Proxy 尚未就绪")
            return
        }
        unregisterRequested = true
        _state.update { it.copy(registration = HidRegistrationState.UNREGISTERING) }
        val accepted = try {
            proxy.unregisterApp()
        } catch (e: SecurityException) {
            log("unregisterApp SecurityException: ${e.message}")
            false
        }
        log("unregisterApp 请求被接受: $accepted")
        if (!accepted) {
            unregisterRequested = false
            _state.update { it.copy(registration = HidRegistrationState.REGISTERED) }
        }
    }

    /**
     * 对已 Bond 设备发起 HID 连接请求。最终是否连接以 onConnectionStateChanged 为准。
     */
    fun connect(address: String): Boolean {
        if (!requirePermissions()) return false
        val proxy = hidDevice ?: run {
            reportError(ErrorCodes.HID_PROXY_UNAVAILABLE, "HID Profile Proxy 尚未就绪")
            return false
        }
        val device = runCatching { adapter?.getRemoteDevice(address) }.getOrNull() ?: run {
            reportError(ErrorCodes.UNKNOWN, "无效的设备地址")
            return false
        }
        val accepted = try {
            proxy.connect(device)
        } catch (e: SecurityException) {
            log("connect SecurityException: ${e.message}")
            false
        }
        log("connect(${maskAddress(address)}) 请求被接受: $accepted（最终状态以 onConnectionStateChanged 为准）")
        return accepted
    }

    fun bondedDevices(): List<BondedDevice> {
        if (!BluetoothPermissionGate.hasAllPermissions(appContext)) return emptyList()
        val adapter = adapter ?: return emptyList()
        return try {
            adapter.bondedDevices.orEmpty().mapNotNull { device ->
                val address = safeAddress(device) ?: return@mapNotNull null
                BondedDevice(
                    name = safeName(device)?.takeIf { it.isNotBlank() },
                    address = address
                )
            }
        } catch (e: SecurityException) {
            log("读取已配对设备失败: ${e.message}")
            emptyList()
        }
    }

    fun move(dx: Int, dy: Int) = enqueueSend("move($dx,$dy)") { it.move(dx, dy) }

    fun scroll(wheel: Int) = enqueueSend("scroll($wheel)") { it.scroll(wheel) }

    fun click(button: MouseButton) = enqueueSend("click($button)") { it.click(button) }

    fun buttonDown(button: MouseButton) = enqueueSend("down($button)") { it.buttonDown(button) }

    fun buttonUp(button: MouseButton) = enqueueSend("up($button)") { it.buttonUp(button) }

    fun releaseAll() = enqueueSend("releaseAll") { it.releaseAll() }

    override fun accept(command: MouseCommand) {
        when (command) {
            is MouseCommand.Move -> move(command.dx, command.dy)
            is MouseCommand.ButtonDown -> buttonDown(command.button)
            is MouseCommand.ButtonUp -> buttonUp(command.button)
            is MouseCommand.Scroll -> {
                if (command.horizontal != 0) {
                    log("忽略横向滚动：MVP 仅支持双指垂直滚动")
                }
                scroll(command.vertical)
            }
            MouseCommand.ReleaseAll -> releaseAll()
        }
    }

    fun refreshPermissions() {
        _permissionsGranted.value = BluetoothPermissionGate.hasAllPermissions(appContext)
    }

    /**
     * 确保 HID 应用已注册：Profile Proxy 尚未就绪时先获取，回调到位后自动注册。
     * 用户主动注销、注册中或已注册时不干预。
     */
    fun ensureRegistered() {
        if (closed.get()) return
        val registration = _state.value.registration
        if (registration != HidRegistrationState.NOT_REQUESTED &&
            registration != HidRegistrationState.FAILED
        ) {
            return
        }
        if (!requirePermissions() || !isBluetoothEnabled()) return
        if (hidDevice != null) {
            register()
        } else {
            registerWhenProxyReady = true
            acquireProfile()
        }
    }

    /**
     * App 返回前台时调用：刷新权限状态，并恢复可能因系统可发现性确认页而注销的 HID 注册。
     */
    fun onForeground() {
        refreshPermissions()
        ensureRegistered()
    }

    fun onPermissionsResult(granted: Map<String, Boolean>) {
        if (granted.isEmpty()) {
            log("当前系统版本无需运行时蓝牙权限")
            refreshPermissions()
            return
        }
        val denied = granted.filterValues { !it }.keys
        refreshPermissions()
        if (denied.isEmpty()) {
            log("蓝牙权限已授予: ${granted.keys.joinToString()}")
            _state.update {
                if (it.lastErrorCode == ErrorCodes.PERMISSION_DENIED) it.copy(lastErrorCode = null) else it
            }
        } else {
            reportError(ErrorCodes.PERMISSION_DENIED, "权限被拒绝: ${denied.joinToString()}")
        }
    }

    fun onDiscoverabilityResult(durationSeconds: Int?) {
        if (durationSeconds != null && durationSeconds > 0) {
            log("系统已确认可发现 ${durationSeconds}s；请在 Windows 蓝牙设置中添加本机并完成配对")
        } else {
            log("可发现性未开启（用户取消或系统拒绝）")
            _state.update { it.copy(lastErrorCode = ErrorCodes.DISCOVERABILITY_CANCELLED) }
        }
    }

    /**
     * 释放按键、注销 HID、关闭 Profile Proxy。用于 Activity 销毁/退出。
     */
    fun close() {
        if (!closed.compareAndSet(false, true)) return
        val device = connectedDevice
        val proxy = hidDevice
        if (device != null && proxy != null) {
            try {
                proxy.sendReport(device, HidReportBuilder.REPORT_ID, HidReportBuilder.build(buttons = 0))
            } catch (e: SecurityException) {
                Log.w(TAG, "release-all on close failed", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "release-all on close failed", e)
            }
        }
        connectedDevice = null
        val registration = _state.value.registration
        if ((registration == HidRegistrationState.REGISTERED || registration == HidRegistrationState.REGISTERING) &&
            proxy != null
        ) {
            unregisterRequested = true
            try {
                proxy.unregisterApp()
            } catch (e: SecurityException) {
                Log.w(TAG, "unregisterApp on close failed", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "unregisterApp on close failed", e)
            }
        }
        if (proxy != null) {
            try {
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, proxy)
            } catch (e: SecurityException) {
                Log.w(TAG, "closeProfileProxy failed", e)
            } catch (e: RuntimeException) {
                Log.w(TAG, "closeProfileProxy failed", e)
            }
        }
        hidDevice = null
        _proxyReady.value = false
        try {
            appContext.unregisterReceiver(bondStateReceiver)
            appContext.unregisterReceiver(adapterStateReceiver)
        } catch (e: IllegalArgumentException) {
            Log.w(TAG, "unregisterReceiver failed", e)
        }
        sendExecutor.shutdownNow()
    }

    private fun enqueueSend(action: String, block: (MouseReportSender) -> Boolean) {
        if (closed.get()) return
        val current = _state.value
        if (current.connection != HidConnectionState.CONNECTED || connectedDevice == null) {
            log("忽略发送($action)：HID 尚未连接")
            return
        }
        runOnSendExecutor {
            val result = try {
                block(sender)
            } catch (e: Throwable) {
                log("发送异常($action): ${e.message}")
                false
            }
            if (!result) {
                log("发送失败($action)")
                _state.update { it.copy(lastErrorCode = ErrorCodes.SEND_REPORT_FAILED) }
            }
        }
    }

    private fun runOnSendExecutor(block: () -> Unit) {
        if (closed.get()) return
        try {
            sendExecutor.execute {
                if (!closed.get()) block()
            }
        } catch (e: java.util.concurrent.RejectedExecutionException) {
            Log.w(TAG, "sendExecutor rejected task", e)
        }
    }

    private fun requirePermissions(): Boolean {
        if (BluetoothPermissionGate.hasAllPermissions(appContext)) return true
        reportError(ErrorCodes.PERMISSION_DENIED, "缺少“附近设备”权限（BLUETOOTH_CONNECT / BLUETOOTH_ADVERTISE）")
        return false
    }

    private fun reportError(code: String, message: String) {
        log("$code: $message")
        _state.update { it.copy(lastErrorCode = code) }
    }

    private fun extractDevice(intent: Intent): BluetoothDevice? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }

    private fun mapBondState(bondState: Int): PairingState = when (bondState) {
        BluetoothDevice.BOND_BONDED -> PairingState.BONDED
        BluetoothDevice.BOND_BONDING -> PairingState.BONDING
        BluetoothDevice.BOND_NONE -> PairingState.BOND_NONE
        else -> PairingState.UNKNOWN
    }

    private fun describeDevice(device: BluetoothDevice): String {
        val name = safeName(device)?.takeIf { it.isNotBlank() } ?: "未知设备"
        val address = safeAddress(device)?.let(::maskAddress) ?: "??"
        return "$name($address)"
    }

    private fun safeBondState(device: BluetoothDevice): Int = try {
        device.bondState
    } catch (e: SecurityException) {
        BluetoothDevice.BOND_NONE
    }

    private fun safeName(device: BluetoothDevice): String? = try {
        device.name
    } catch (e: SecurityException) {
        null
    }

    private fun safeAddress(device: BluetoothDevice): String? = try {
        device.address
    } catch (e: SecurityException) {
        null
    }

    private fun maskAddress(address: String): String {
        val parts = address.split(":")
        return if (parts.size >= 2) "**:**:**:${parts.takeLast(2).joinToString(":")}" else "****"
    }

    private fun log(message: String) {
        val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val line = "$time $message"
        _logs.update { (it + line).takeLast(MAX_LOGS) }
        Log.d(TAG, message)
    }

    companion object {
        private const val TAG = "PocketMouseHid"
        private const val MAX_LOGS = 200

        private const val SDP_NAME = "Pocket Mouse"
        private const val SDP_DESCRIPTION = "Pocket Mouse HID Mouse"
        private const val SDP_PROVIDER = "Pocket Mouse"
    }
}
