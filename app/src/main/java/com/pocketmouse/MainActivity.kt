package com.pocketmouse

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.pocketmouse.bluetooth.BluetoothPermissionGate
import com.pocketmouse.bluetooth.HidDeviceManager
import com.pocketmouse.data.AppStateRepository
import com.pocketmouse.data.DataStoreAppStateRepository
import com.pocketmouse.data.DataStoreDeviceRepository
import com.pocketmouse.data.DataStoreSettingsRepository
import com.pocketmouse.input.PocketMouseInputController
import com.pocketmouse.ui.PocketMouseApp

class MainActivity : ComponentActivity() {

    private var hidManager: HidDeviceManager? = null
    private var inputController: PocketMouseInputController? = null

    override fun onResume() {
        super.onResume()
        hidManager?.onForeground()
    }

    override fun onPause() {
        super.onPause()
        // 退到后台时强制退出拖拽并释放按键，避免残留状态
        val controller = inputController
        if (controller != null) {
            controller.forceRelease()
        } else {
            hidManager?.releaseAll()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val manager = remember {
                        HidDeviceManager(applicationContext).also { hidManager = it }
                    }
                    val settingsRepository = remember { DataStoreSettingsRepository(applicationContext) }
                    val deviceRepository = remember { DataStoreDeviceRepository(applicationContext) }
                    val appStateRepository = remember { DataStoreAppStateRepository(applicationContext) }
                    DisposableEffect(manager) {
                        onDispose {
                            inputController = null
                            manager.close()
                            hidManager = null
                        }
                    }
                    val permissionLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestMultiplePermissions()
                    ) { result ->
                        manager.onPermissionsResult(result)
                    }
                    val discoverableLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.StartActivityForResult()
                    ) { result ->
                        manager.onDiscoverabilityResult(result.resultCode.takeIf { it > 0 })
                    }
                    PocketMouseApp(
                        manager = manager,
                        settingsRepository = settingsRepository,
                        deviceRepository = deviceRepository,
                        appStateRepository = appStateRepository,
                        onRequestPermissions = {
                            val missing = BluetoothPermissionGate.missingPermissions(this@MainActivity)
                            if (missing.isEmpty()) {
                                val granted = BluetoothPermissionGate.requiredPermissions()
                                    .associateWith { true }
                                manager.onPermissionsResult(granted)
                            } else {
                                permissionLauncher.launch(missing.toTypedArray())
                            }
                        },
                        onRequestDiscoverable = {
                            val intent = Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                                putExtra(
                                    BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION,
                                    DISCOVERABLE_DURATION_SECONDS
                                )
                            }
                            try {
                                discoverableLauncher.launch(intent)
                            } catch (e: Exception) {
                                manager.onDiscoverabilityResult(null)
                            }
                        },
                        onOpenBluetoothSettings = {
                            try {
                                startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                            } catch (e: Exception) {
                                android.util.Log.w("PocketMouse", "无法打开系统蓝牙设置", e)
                            }
                        },
                        onControllerAvailable = { inputController = it }
                    )
                }
            }
        }
    }

    companion object {
        private const val DISCOVERABLE_DURATION_SECONDS = 120
    }
}
