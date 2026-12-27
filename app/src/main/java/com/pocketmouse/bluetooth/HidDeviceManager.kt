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
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import com.pocketmouse.hid.HidDescriptor
import com.pocketmouse.hid.HidReportBuilder
import com.pocketmouse.hid.MouseButton
import com.pocketmouse.hid.MouseReportSender
import com.pocketmouse.hid.MoveCoalescer
import com.pocketmouse.hid.ReportTransport
import com.pocketmouse.input.MouseCommand
import com.pocketmouse.input.MouseCommandSink
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val sendExecutor = Executors.newSingleThreadScheduledExecutor()
    private val closed = AtomicBoolean(false)
    private val moveCoalescer = MoveCoalescer()
    @Volatile
    private var moveFlushFuture: ScheduledFuture<*>? = null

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

    /** 在本应用开启可发现性窗口期间新完成系统配对的设备地址，用于筛选本应用配对过的电脑。 */
    private val _appBondedDevices = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val appBondedDevices: SharedFlow<String> = _appBondedDevices.asSharedFlow()

    @Volatile
    private var hidDevice: BluetoothHidDevice? = null

    @Volatile
    private var connectedDevice: BluetoothDevice? = null

    private var profileRequested = false
    private var unregisterRequested = false
    private var registerWhenProxyReady = false
    private var autoConnectAfterRegister = false
    private var autoReconnectAddress: String? = null
    private var discoverableUntilEpochMillis = 0L
    private var restoreAttempts = 0
    private var reconnectAttempts = 0
    private var reconnectScheduled = false
    @Volatile
    private var consecutiveSendFailures = 0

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
                restoreAttempts = 0
                _state.update { it.copy(registration = HidRegistrationState.REGISTERED, lastErrorCode = null) }
                if (pluggedDevice != null) {
                    val bonded = mapBondState(safeBondState(pluggedDevice))
                    // 注册成功时若已带 pluggedDevice，说明 HID 链路已建立（常见于重注册/前台恢复），
                    // 不能只等 onConnectionStateChanged，否则会误判未连接并丢弃所有输入。
                    connectedDevice = pluggedDevice
                    safeAddress(pluggedDevice)?.let { autoReconnectAddress = it }
                    cancelAutoReconnect()
                    _state.update {
                        it.copy(
                            bonded = bonded,
                            connection = HidConnectionState.CONNECTED,
                            connectedDeviceAddress = safeAddress(pluggedDevice),
                            lastErrorCode = null
                        )
                    }
                    runOnSendExecutor {
                        resetSendPipelineOnSendThread()
                        sender.releaseAll()
                    }
                    log("注册时 pluggedDevice 已连接，直接进入 CONNECTED 并发送全释放")
                }
                if (autoConnectAfterRegister) {
                    autoConnectAfterRegister = false
                    autoConnectLastDevice("HID 重新注册成功")
                }
            } else {
                val wasUnregister = unregisterRequested
                unregisterRequested = false
                autoConnectAfterRegister = false
                cancelAutoReconnect()
                val previousRegistration = _state.value.registration
                val errorCode = when {
                    wasUnregister -> null
                    !isBluetoothEnabled() -> ErrorCodes.BT_DISABLED
                    previousRegistration == HidRegistrationState.REGISTERED -> ErrorCodes.APP_BACKGROUND_UNREGISTERED
                    else -> ErrorCodes.HID_REGISTER_FAILED
                }
                connectedDevice = null
                _state.update {
                    it.copy(
                        registration = if (wasUnregister || !isBluetoothEnabled()) {
                            HidRegistrationState.NOT_REQUESTED
                        } else {
                            HidRegistrationState.FAILED
                        },
                        connection = HidConnectionState.DISCONNECTED,
                        connectedDeviceAddress = null,
                        lastErrorCode = errorCode
                    )
                }
                runOnSendExecutor { resetSendPipelineOnSendThread() }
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
                    safeAddress(device)?.let { autoReconnectAddress = it }
                    cancelAutoReconnect()
                    consecutiveSendFailures = 0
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
                    runOnSendExecutor { resetSendPipelineOnSendThread() }
                    scheduleReconnect("HID 连接断开")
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
                    log("自动恢复：Profile 就绪后自动注册 HID")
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
            autoConnectAfterRegister = false
            cancelAutoReconnect()
            restoreAttempts = 0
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
            runOnSendExecutor { resetSendPipelineOnSendThread() }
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
            // 在本应用开启可发现性并完成 HID 注册期间新配对的设备，归入本应用配对过的电脑
            if (mapped == PairingState.BONDED &&
                deviceAddress != null &&
                discoverableUntilEpochMillis > System.currentTimeMillis() &&
                (_state.value.registration == HidRegistrationState.REGISTERED ||
                    _state.value.registration == HidRegistrationState.REGISTERING)
            ) {
                log("本应用配对流程中新增已配对设备: ${device?.let(::describeDevice)}")
                _appBondedDevices.tryEmit(deviceAddress)
            }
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
            when (newState) {
                BluetoothAdapter.STATE_OFF -> {
                    _bluetoothEnabled.value = false
                    handleBluetoothOff()
                }
                BluetoothAdapter.STATE_ON -> {
                    _bluetoothEnabled.value = true
                    handleBluetoothOn()
                }
                else -> log("蓝牙开关状态变化: state=$newState")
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
        autoConnectAfterRegister = false
        cancelAutoReconnect()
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
        cancelAutoReconnect()
        return connectInternal(address)
    }

    private fun connectInternal(address: String): Boolean {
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

    /** 相对位移进入约 60Hz 合帧窗口，窗口到期或遇到离散事件时冲刷。 */
    fun move(dx: Int, dy: Int) = enqueueMove(dx, dy)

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
     * 同步“上次连接设备”地址，作为蓝牙重新开启后自动重连的目标。
     * 传 null 表示用户已清除上次设备记录，不再自动重连。
     */
    fun setAutoReconnectAddress(address: String?) {
        autoReconnectAddress = address
        log("自动重连目标: ${address?.let(::maskAddress) ?: "无"}")
    }

    /**
     * App 返回前台时调用：刷新权限状态，并恢复可能因系统可发现性确认页而注销的 HID 注册。
     */
    fun onForeground() {
        refreshPermissions()
        val registration = _state.value.registration
        val needsRegistration = registration == HidRegistrationState.NOT_REQUESTED ||
            registration == HidRegistrationState.FAILED
        if (needsRegistration) autoConnectAfterRegister = true
        ensureRegistered()
        if (!needsRegistration) scheduleReconnect("返回前台")
    }

    private fun handleBluetoothOff() {
        mainHandler.removeCallbacks(restoreRunnable)
        cancelAutoReconnect()
        restoreAttempts = 0
        autoConnectAfterRegister = false
        registerWhenProxyReady = false
        profileRequested = false
        connectedDevice = null
        // 蓝牙关闭后系统层 Profile Proxy 已失效，必须丢弃引用，否则 STATE_ON 时
        // ensureRegistered() 会误判已注册并跳过重新获取 Profile 与注册。
        hidDevice = null
        _proxyReady.value = false
        _state.update {
            it.copy(
                registration = HidRegistrationState.NOT_REQUESTED,
                connection = HidConnectionState.DISCONNECTED,
                connectedDeviceAddress = null,
                bonded = PairingState.UNKNOWN,
                lastErrorCode = ErrorCodes.BT_DISABLED
            )
        }
        runOnSendExecutor { resetSendPipelineOnSendThread() }
        log("蓝牙已关闭：清理失效 HID Profile，重新开启后将自动恢复注册并重连上次电脑")
    }

    private fun handleBluetoothOn() {
        cancelAutoReconnect()
        refreshPermissions()
        _state.update { it.copy(lastErrorCode = null) }
        log("蓝牙已重新开启：开始恢复 HID 注册与上次电脑连接")
        attemptRestoreAfterBluetoothOn()
    }

    private val restoreRunnable = Runnable { attemptRestoreAfterBluetoothOn() }

    private fun attemptRestoreAfterBluetoothOn() {
        if (closed.get() || !isBluetoothEnabled() || !requirePermissions()) return
        if (hidDevice != null) {
            registerWhenProxyReady = false
            if (_state.value.registration == HidRegistrationState.REGISTERED) {
                autoConnectAfterRegister = false
                autoConnectLastDevice("蓝牙重新开启")
            } else {
                autoConnectAfterRegister = true
                register()
            }
            return
        }
        if (profileRequested) return
        if (restoreAttempts >= MAX_RESTORE_ATTEMPTS) {
            log("蓝牙恢复：多次请求 HID Profile 未成功，请返回前台或点击连接新电脑重试")
            _state.update { it.copy(lastErrorCode = ErrorCodes.HID_PROXY_UNAVAILABLE) }
            return
        }
        restoreAttempts++
        registerWhenProxyReady = true
        autoConnectAfterRegister = true
        if (!acquireProfile() && isBluetoothEnabled() &&
            BluetoothPermissionGate.hasAllPermissions(appContext)
        ) {
            mainHandler.postDelayed(restoreRunnable, RESTORE_RETRY_DELAY_MS)
        }
    }

    private fun autoConnectLastDevice(reason: String) {
        if (_state.value.connection == HidConnectionState.CONNECTED) {
            log("$reason：HID 已处于连接状态，跳过自动重连")
            return
        }
        val target = autoReconnectAddress
        if (target == null) {
            log("$reason：无上次连接设备，跳过自动重连")
            return
        }
        val bondedAddresses = try {
            adapter?.bondedDevices?.mapNotNull(::safeAddress).orEmpty()
        } catch (e: SecurityException) {
            emptyList()
        }
        if (!shouldAutoReconnect(target, bondedAddresses)) {
            log("$reason：上次设备 ${maskAddress(target)} 已不在系统配对列表，跳过自动重连")
            return
        }
        if (discoverableUntilEpochMillis > System.currentTimeMillis()) {
            log("$reason：正在配对新电脑，跳过对上次设备的自动重连")
            return
        }
        log("$reason：自动重连上次设备 ${maskAddress(target)}")
        connectInternal(target)
    }

    private val reconnectRunnable = Runnable { attemptAutoReconnect() }

    /** HID 意外断连或连续发送失败时，按退避策略自动恢复与上次电脑的连接。 */
    private fun scheduleReconnect(reason: String) {
        // 统一切到主线程调度，避免发送线程与 HID 回调线程并发读写重连状态
        mainHandler.post { scheduleReconnectOnMain(reason) }
    }

    private fun scheduleReconnectOnMain(reason: String) {
        if (closed.get() || reconnectScheduled) return
        if (!isBluetoothEnabled() || !requirePermissions()) return
        if (_state.value.registration != HidRegistrationState.REGISTERED) return
        if (_state.value.connection == HidConnectionState.CONNECTED) {
            reconnectAttempts = 0
            return
        }
        val target = autoReconnectAddress ?: return
        if (discoverableUntilEpochMillis > System.currentTimeMillis()) return
        val delayMs = reconnectDelayMs(reconnectAttempts)
        if (delayMs == null) {
            log("$reason：自动重连已达上限，请在设备页手动点「重新连接」")
            return
        }
        reconnectScheduled = true
        mainHandler.postDelayed(reconnectRunnable, delayMs)
        log("$reason：${delayMs}ms 后自动重连 ${maskAddress(target)}（第 ${reconnectAttempts + 1} 次）")
    }

    private fun attemptAutoReconnect() {
        reconnectScheduled = false
        if (closed.get() || !isBluetoothEnabled() || !requirePermissions()) return
        if (_state.value.registration != HidRegistrationState.REGISTERED ||
            _state.value.connection == HidConnectionState.CONNECTED
        ) return
        val target = autoReconnectAddress ?: return
        val bondedAddresses = try {
            adapter?.bondedDevices?.mapNotNull(::safeAddress).orEmpty()
        } catch (e: SecurityException) {
            emptyList()
        }
        if (!shouldAutoReconnect(target, bondedAddresses)) {
            log("自动重连：${maskAddress(target)} 已不在系统配对列表，停止尝试")
            return
        }
        reconnectAttempts++
        log("自动重连尝试 #$reconnectAttempts: ${maskAddress(target)}")
        if (!connectInternal(target)) scheduleReconnect("自动重连请求失败")
    }

    private fun cancelAutoReconnect() {
        mainHandler.removeCallbacks(reconnectRunnable)
        reconnectScheduled = false
        reconnectAttempts = 0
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
            discoverableUntilEpochMillis = System.currentTimeMillis() + durationSeconds * 1000L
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
        mainHandler.removeCallbacks(restoreRunnable)
        cancelAutoReconnect()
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
        cancelMoveFlush()
        sendExecutor.shutdownNow()
    }

    private fun enqueueMove(dx: Int, dy: Int) {
        if (closed.get()) return
        if (_state.value.connection != HidConnectionState.CONNECTED || connectedDevice == null) {
            log("忽略发送(move)：HID 尚未连接")
            return
        }
        runOnSendExecutor {
            val decision = moveCoalescer.accumulate(dx, dy)
            if (decision.delayMs == 0L) {
                cancelMoveFlush()
                if (decision.dx != 0 || decision.dy != 0) {
                    performSend("move(${decision.dx},${decision.dy})") {
                        it.move(decision.dx, decision.dy)
                    }
                }
            } else if (moveFlushFuture?.isDone != false) {
                moveFlushFuture = sendExecutor.schedule(
                    moveFlushRunnable, decision.delayMs, TimeUnit.MILLISECONDS
                )
            }
        }
    }

    private val moveFlushRunnable = Runnable {
        moveFlushFuture = null
        runOnSendExecutor { flushPendingMoveOnSendThread() }
    }

    private fun flushPendingMoveOnSendThread() {
        cancelMoveFlush()
        val pending = moveCoalescer.drain()
        if (pending.dx != 0 || pending.dy != 0) {
            performSend("moveFlush(${pending.dx},${pending.dy})") {
                it.move(pending.dx, pending.dy)
            }
        }
    }

    private fun cancelMoveFlush() {
        moveFlushFuture?.cancel(false)
        moveFlushFuture = null
    }

    private fun resetSendPipelineOnSendThread() {
        cancelMoveFlush()
        moveCoalescer.clear()
        consecutiveSendFailures = 0
        sender.reset()
    }

    private fun enqueueSend(action: String, block: (MouseReportSender) -> Boolean) {
        if (closed.get()) return
        val current = _state.value
        if (current.connection != HidConnectionState.CONNECTED || connectedDevice == null) {
            log("忽略发送($action)：HID 尚未连接")
            return
        }
        runOnSendExecutor {
            // 离散事件前冲刷合帧中的位移，保证「先移动、后按键/滚轮」的顺序
            flushPendingMoveOnSendThread()
            performSend(action, block)
        }
    }

    private fun performSend(action: String, block: (MouseReportSender) -> Boolean) {
        val result = try {
            block(sender)
        } catch (e: Throwable) {
            log("发送异常($action): ${e.message}")
            false
        }
        if (result) {
            consecutiveSendFailures = 0
            return
        }
        consecutiveSendFailures++
        log("发送失败($action)，连续失败 $consecutiveSendFailures/$MAX_CONSECUTIVE_SEND_FAILURES")
        if (consecutiveSendFailures < MAX_CONSECUTIVE_SEND_FAILURES) {
            _state.update { it.copy(lastErrorCode = ErrorCodes.SEND_REPORT_FAILED) }
            return
        }
        // 连续失败通常意味着主机侧已悄悄断开或链路卡死：
        // 取消合帧、best-effort 全释放并清理本地按键，防止粘滞键，再进入退避重连。
        consecutiveSendFailures = 0
        cancelMoveFlush()
        moveCoalescer.clear()
        sender.releaseAll()
        sender.reset()
        connectedDevice = null
        _state.update {
            it.copy(
                connection = HidConnectionState.DISCONNECTED,
                connectedDeviceAddress = null,
                lastErrorCode = ErrorCodes.SEND_REPORT_FAILED
            )
        }
        scheduleReconnect("连续发送失败")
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
        private const val MAX_RESTORE_ATTEMPTS = 3
        private const val RESTORE_RETRY_DELAY_MS = 400L
        /** 断连/发送失败后的退避重连间隔：1s -> 3s -> 8s，避免蓝牙栈被高频 connect 打满。 */
        private val RECONNECT_DELAYS_MS = longArrayOf(1_000L, 3_000L, 8_000L)
        private const val MAX_CONSECUTIVE_SEND_FAILURES = 3

        internal fun reconnectDelayMs(attemptIndex: Int): Long? =
            RECONNECT_DELAYS_MS.getOrNull(attemptIndex)

        private const val SDP_NAME = "Pocket Mouse"
        private const val SDP_DESCRIPTION = "Pocket Mouse HID Mouse"
        private const val SDP_PROVIDER = "Pocket Mouse"
    }
}

/** 蓝牙恢复后仅当上次设备仍存在于系统配对列表中才自动发起 HID 连接。 */
internal fun shouldAutoReconnect(
    targetAddress: String?,
    bondedAddresses: Collection<String>
): Boolean = targetAddress != null &&
    bondedAddresses.any { it.equals(targetAddress, ignoreCase = true) }

/** 按尝试序号返回退避重连间隔；超出上限返回 null 表示停止自动重连。 */
internal fun reconnectDelayMs(attemptIndex: Int): Long? =
    HidDeviceManager.reconnectDelayMs(attemptIndex)
