package io.github.tanvirnibir.opensound.debug

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.tanvirnibir.opensound.device.DeviceSession
import io.github.tanvirnibir.opensound.protocol.Command
import io.github.tanvirnibir.opensound.protocol.NoiseControl
import io.github.tanvirnibir.opensound.transport.rfcommTransport
import kotlinx.coroutines.launch
import kotlin.time.TimeSource

private const val AMBIENT_MAX = 20 // docs/protocol-ult900n.md: ambient level 1–20
private const val TOGGLES = 20

/**
 * Debug screen: paired devices, connect, DeviceState, a few commands and their results.
 * Every frame is also in logcat as hex (tag OpenSound).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugScreen() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasConnectPermission(context)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val log = remember { mutableStateListOf<String>() }
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<DeviceSession?>(null) }
    DisposableEffect(session) {
        val opened = session // capture: by onDispose time `session` already holds the next value
        onDispose { opened?.close() }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("OpenSound debug", style = MaterialTheme.typography.titleLarge)
        val current = session
        when {
            // granted is always true below API 31 (no runtime permission there).
            !granted && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
                Button(onClick = { request.launch(Manifest.permission.BLUETOOTH_CONNECT) }) {
                    Text("Allow nearby devices")
                }
            current == null ->
                pairedDevices(context).forEach { (name, device) ->
                    OutlinedButton(onClick = {
                        log.clear()
                        session = DeviceSession(scope) { rfcommTransport(device) }.also { it.start() }
                    }) { Text("Connect $name") }
                }
            else -> {
                val state by current.state.collectAsState()
                Text(state.toString(), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                Controls(state.eqPresetIds, onDisconnect = { session = null }) { commands ->
                    scope.launch {
                        val start = TimeSource.Monotonic.markNow()
                        val failed = commands.mapNotNull { current.send(it) }
                        val took = start.elapsedNow()
                        log.add(0, "${commands.first()} ×${commands.size}: ${failed.size} failed $failed, $took")
                    }
                }
            }
        }
        LazyColumn {
            items(log) { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(
    presetIds: List<Int>,
    onDisconnect: () -> Unit,
    send: (List<Command>) -> Unit,
) {
    val anc = Command.SetNoiseControl(NoiseControl(enabled = true, ambient = false, ambientLevel = AMBIENT_MAX))
    val ambient = Command.SetNoiseControl(NoiseControl(enabled = true, ambient = true, ambientLevel = AMBIENT_MAX))
    val off = Command.SetNoiseControl(NoiseControl(enabled = false, ambient = false, ambientLevel = AMBIENT_MAX))
    FlowRow {
        Button(onClick = { send(listOf(anc)) }) { Text("ANC") }
        Button(onClick = { send(listOf(ambient)) }) { Text("Ambient") }
        Button(onClick = { send(listOf(off)) }) { Text("Off") }
        // Step 4 hardware test: 20 alternating ANC/ambient changes, back to back.
        Button(onClick = { send(List(TOGGLES) { if (it % 2 == 0) ambient else anc }) }) { Text("Toggle ×$TOGGLES") }
        Button(onClick = { send(listOf(Command.GetBattery)) }) { Text("Battery") }
        OutlinedButton(onClick = onDisconnect) { Text("Disconnect") }
    }
    FlowRow {
        presetIds.forEach { id ->
            OutlinedButton(onClick = { send(listOf(Command.SetEqPreset(id))) }) { Text("%02x".format(id)) }
        }
    }
}

private fun hasConnectPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

// Name and device of every paired device; empty without permission.
@SuppressLint("MissingPermission") // checked on the first line
private fun pairedDevices(context: Context): List<Pair<String, BluetoothDevice>> {
    if (!hasConnectPermission(context)) return emptyList()
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter ?: return emptyList()
    return adapter.bondedDevices.orEmpty().map { (it.name ?: it.address) to it }
}
