package io.github.tanvirnibir.opensound

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.tanvirnibir.opensound.home.DevicePicker
import io.github.tanvirnibir.opensound.home.HomeIntent
import io.github.tanvirnibir.opensound.home.HomeScreen
import io.github.tanvirnibir.opensound.home.HomeViewModel
import io.github.tanvirnibir.opensound.transport.rfcommTransport

private const val LAST_DEVICE = "last_device"

class MainActivity : ComponentActivity() {
    // developer.android.com/topic/libraries/architecture/viewmodel/viewmodel-factories
    private val home by viewModels<HomeViewModel> {
        viewModelFactory {
            initializer {
                // developer.android.com/training/data-storage/shared-preferences
                val prefs = getSharedPreferences("opensound", MODE_PRIVATE)
                HomeViewModel(
                    savedAddress = prefs.getString(LAST_DEVICE, null),
                    save = { prefs.edit().putString(LAST_DEVICE, it).apply() },
                ) { address -> rfcommTransport(bluetooth().getRemoteDevice(address)) }
            }
        }
    }

    private var resumeCount by mutableIntStateOf(0)

    override fun onResume() {
        super.onResume()
        resumeCount++
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { OpenSoundTheme { Surface(Modifier.fillMaxSize()) { App() } } }
    }

    @Composable
    private fun App() {
        val context = LocalContext.current
        // Re-read permission and paired devices on every resume: the user may pair or allow in Settings and come back.
        val resumes = resumeCount
        var granted by remember(resumes) { mutableStateOf(hasConnectPermission(context)) }
        val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
        val ui by home.state.collectAsState()
        if (!granted || ui.device == null) {
            DevicePicker(
                granted = granted,
                paired = remember(granted, resumes) { pairedDevices(context) },
                // granted is always true below API 31 (no runtime permission there).
                onAllow = {
                    if (Build.VERSION.SDK_INT >=
                        Build.VERSION_CODES.S
                    ) {
                        request.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    }
                },
                onPick = { home.onIntent(HomeIntent.Pick(it)) },
            )
        } else {
            HomeScreen(ui, home::onIntent)
        }
    }

    // getRemoteDevice needs no permission: developer.android.com/reference/android/bluetooth/BluetoothAdapter
    private fun bluetooth(): BluetoothAdapter = getSystemService(BluetoothManager::class.java).adapter
}

/**
 * Material 3 with the wallpaper's colors (API 31+) and the system's dark mode.
 * developer.android.com/develop/ui/compose/designsystems/material3#dynamic_color_schemes
 */
@Composable
private fun OpenSoundTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors =
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
            dark -> darkColorScheme()
            else -> lightColorScheme()
        }
    MaterialTheme(colorScheme = colors, content = content)
}

// developer.android.com/develop/connectivity/bluetooth/bt-permissions: BLUETOOTH_CONNECT is runtime on API 31+.
private fun hasConnectPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

// (name, address) of every paired device; empty without permission or Bluetooth.
// developer.android.com/reference/android/bluetooth/BluetoothAdapter#getBondedDevices()
@SuppressLint("MissingPermission") // checked on the first line
private fun pairedDevices(context: Context): List<Pair<String, String>> {
    if (!hasConnectPermission(context)) return emptyList()
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
    return adapter.bondedDevices.orEmpty().map { (it.name ?: it.address) to it.address }
}
