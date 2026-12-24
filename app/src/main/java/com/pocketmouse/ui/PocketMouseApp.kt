package com.pocketmouse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.pocketmouse.bluetooth.BondedDevice
import com.pocketmouse.bluetooth.HidConnectionState
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.bluetooth.HidRegistrationState
import com.pocketmouse.compatibility.AndroidBluetoothPlatform
import com.pocketmouse.compatibility.CompatibilityChecker
import com.pocketmouse.compatibility.CompatibilityResult
import com.pocketmouse.data.AppStateRepository
import com.pocketmouse.data.DeviceRepository
import com.pocketmouse.data.LastDevice
import com.pocketmouse.data.MouseSettings
import com.pocketmouse.data.SettingsRepository
import com.pocketmouse.diagnostics.DiagnosticSnapshotProvider
import com.pocketmouse.input.PocketMouseInputController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class AppTab(val label: String) {
    MOUSE("鼠标"),
    DEVICE("设备"),
    SETTINGS("设置")
}

/**
 * MVP 应用外壳：底部三项导航 + 一次性首次引导 + 共享连接/设置/输入状态。
 */
@Composable
fun PocketMouseApp(
    manager: HidDeviceManager,
    settingsRepository: SettingsRepository,
    deviceRepository: DeviceRepository,
    appStateRepository: AppStateRepository,
    onRequestPermissions: () -> Unit,
    onRequestDiscoverable: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onControllerAvailable: (PocketMouseInputController?) -> Unit = {}
) {
    val state by manager.state.collectAsState()
    val proxyReady by manager.proxyReady.collectAsState()
    val bluetoothEnabled by manager.bluetoothEnabled.collectAsState()
    val permissionsGranted by manager.permissionsGranted.collectAsState()
    val settings by settingsRepository.settings.collectAsState(MouseSettings())
    val lastDevice by deviceRepository.lastDevice.collectAsState(null)
    val onboardingCompleted by appStateRepository.onboardingCompleted.collectAsState(false)

    val controller = remember(manager) { PocketMouseInputController(manager, settings) }
    val context = LocalContext.current
    val platform = remember(context.applicationContext) {
        AndroidBluetoothPlatform(context.applicationContext)
    }
    val checker = remember(platform) { CompatibilityChecker(platform) }
    val snapshotProvider = remember(context.applicationContext, platform) {
        DiagnosticSnapshotProvider(context.applicationContext, platform)
    }
    val scope = rememberCoroutineScope()

    var currentTab by remember { mutableStateOf(AppTab.MOUSE) }
    var showM0Verification by remember { mutableStateOf(false) }
    var pendingConnectAddress by remember { mutableStateOf<String?>(null) }
    var bondedDevices by remember { mutableStateOf(emptyList<BondedDevice>()) }
    var onboardingCompatibility by remember { mutableStateOf<CompatibilityResult?>(null) }

    LaunchedEffect(onboardingCompleted, permissionsGranted, bluetoothEnabled) {
        if (!onboardingCompleted) onboardingCompatibility = checker.check()
    }

    val isConnected = state.connection == HidConnectionState.CONNECTED

    LaunchedEffect(settings) { controller.setSettings(settings) }
    LaunchedEffect(isConnected) { controller.setConnected(isConnected) }
    DisposableEffect(controller) {
        onControllerAvailable(controller)
        onDispose {
            controller.forceRelease()
            onControllerAvailable(null)
        }
    }

    LaunchedEffect(state.registration, state.connection, state.connectedDeviceAddress, permissionsGranted) {
        bondedDevices = if (permissionsGranted) {
            withContext(Dispatchers.Default) { manager.bondedDevices() }
        } else {
            emptyList()
        }
    }

    // 仅保存上次连接的设备标识与本地展示信息，不保存配对密钥（docs/05）
    LaunchedEffect(state.connection, state.connectedDeviceAddress) {
        val address = state.connectedDeviceAddress
        if (state.connection == HidConnectionState.CONNECTED && address != null) {
            val existing = deviceRepository.lastDevice.first()
            deviceRepository.save(
                LastDevice(
                    address = address,
                    displayName = bondedDevices.firstOrNull { it.address == address }?.name
                        ?: existing?.displayName,
                    lastConnectedAtEpochMillis = System.currentTimeMillis(),
                    userAlias = existing?.userAlias
                )
            )
        }
    }

    LaunchedEffect(state.registration, pendingConnectAddress) {
        val address = pendingConnectAddress
        if (address != null && state.registration == HidRegistrationState.REGISTERED) {
            pendingConnectAddress = null
            manager.connect(address)
        }
    }

    fun ensureRegistered() {
        if (!permissionsGranted || !bluetoothEnabled) return
        manager.ensureRegistered()
    }

    fun requestConnect(address: String) {
        if (state.registration == HidRegistrationState.REGISTERED) {
            manager.connect(address)
        } else {
            pendingConnectAddress = address
            ensureRegistered()
        }
    }

    fun requestNewConnection() {
        ensureRegistered()
        onRequestDiscoverable()
    }

    if (!onboardingCompleted) {
        OnboardingScreen(
            manager = manager,
            permissionsGranted = permissionsGranted,
            bluetoothEnabled = bluetoothEnabled,
            compatibility = onboardingCompatibility,
            onRequestPermissions = onRequestPermissions,
            onRequestDiscoverable = ::requestNewConnection,
            onFinish = {
                scope.launch { appStateRepository.markOnboardingCompleted() }
                currentTab = AppTab.MOUSE
            }
        )
        return
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = currentTab == tab,
                        onClick = { currentTab = tab },
                        icon = {
                            Icon(
                                imageVector = when (tab) {
                                    AppTab.MOUSE -> Icons.Filled.Home
                                    AppTab.DEVICE -> Icons.Filled.Info
                                    AppTab.SETTINGS -> Icons.Filled.Settings
                                },
                                contentDescription = tab.label
                            )
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentAlignment = Alignment.TopStart
        ) {
            when (currentTab) {
                AppTab.MOUSE -> MouseScreen(
                    manager = manager,
                    controller = controller,
                    isConnected = isConnected,
                    settings = settings,
                    connectedDeviceName = connectedDeviceName(state, bondedDevices),
                    onOpenSettings = { currentTab = AppTab.SETTINGS }
                )

                AppTab.DEVICE -> {
                    if (showM0Verification) {
                        M0Screen(
                            manager = manager,
                            onRequestPermissions = onRequestPermissions,
                            onRequestDiscoverable = onRequestDiscoverable
                        )
                    } else {
                        DeviceScreen(
                            manager = manager,
                            state = state,
                            proxyReady = proxyReady,
                            bluetoothEnabled = bluetoothEnabled,
                            permissionsGranted = permissionsGranted,
                            bondedDevices = bondedDevices,
                            lastDevice = lastDevice,
                            checker = checker,
                            snapshotProvider = snapshotProvider,
                            onRequestPermissions = onRequestPermissions,
                            onRequestNewConnection = ::requestNewConnection,
                            onConnect = ::requestConnect,
                            onOpenBluetoothSettings = onOpenBluetoothSettings,
                            onClearLastDevice = {
                                scope.launch { deviceRepository.clear() }
                            },
                            onToggleM0Verification = { showM0Verification = !showM0Verification }
                        )
                    }
                }

                AppTab.SETTINGS -> SettingsScreen(
                    settings = settings,
                    onUpdate = { transform ->
                        scope.launch { settingsRepository.update(transform) }
                    },
                    onReset = {
                        scope.launch { settingsRepository.reset() }
                    }
                )
            }
        }
    }
}

internal fun connectedDeviceName(
    state: com.pocketmouse.bluetooth.HidRuntimeState,
    bondedDevices: List<BondedDevice>
): String? {
    val address = state.connectedDeviceAddress ?: return null
    return bondedDevices.firstOrNull { it.address == address }?.name ?: maskDeviceAddress(address)
}

internal fun maskDeviceAddress(address: String): String {
    val parts = address.split(":")
    return if (parts.size >= 2) "**:**:**:${parts.takeLast(2).joinToString(":")}" else "****"
}
