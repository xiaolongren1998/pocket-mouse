package com.pocketmouse

import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.os.Bundle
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
import com.pocketmouse.ui.M0Screen

class MainActivity : ComponentActivity() {

    private var hidManager: HidDeviceManager? = null

    override fun onResume() {
        super.onResume()
        hidManager?.onForeground()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val manager = remember {
                        HidDeviceManager(applicationContext).also { hidManager = it }
                    }
                    DisposableEffect(manager) {
                        onDispose {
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
                    M0Screen(
                        manager = manager,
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
                        }
                    )
                }
            }
        }
    }

    companion object {
        private const val DISCOVERABLE_DURATION_SECONDS = 120
    }
}
