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
import io.github.tanvirnibir.opensound.protocol.Command
import io.github.tanvirnibir.opensound.protocol.Event
import io.github.tanvirnibir.opensound.transport.rfcommTransport

/**
 * Debug screen: paired devices, connect, raw commands and a live log.
 * Every frame is also in logcat (tag OpenSound).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DebugScreen() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(hasConnectPermission(context)) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    val log = remember { mutableStateListOf<String>() }
    val presetIds = remember { mutableStateListOf<Int>() }
    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf<DebugLink?>(null) }
    DisposableEffect(link) {
        val opened = link // capture: by onDispose time `link` already holds the next value
        onDispose { opened?.close() }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("OpenSound debug", style = MaterialTheme.typography.titleLarge)
        val current = link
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
                        link =
                            DebugLink(rfcommTransport(device), scope, onLog = { log.add(0, it) }) { event ->
                                if (event is Event.EqPresets) {
                                    presetIds.apply {
                                        clear()
                                        addAll(event.ids)
                                    }
                                }
                            }.also { it.start() }
                    }) { Text("Connect $name") }
                }
            else -> Controls(current, presetIds) { link = null }
        }
        LazyColumn {
            items(log) { Text(it, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Controls(
    link: DebugLink,
    presetIds: List<Int>,
    onDisconnect: () -> Unit,
) {
    FlowRow {
        Button(onClick = { link.send(Command.Init) }) { Text("Init") }
        Button(onClick = { link.send(Command.GetBattery) }) { Text("Battery") }
        Button(onClick = { link.send(Command.GetModelName) }) { Text("Model") }
        Button(onClick = { link.send(Command.GetFirmwareVersion) }) { Text("Firmware") }
        Button(onClick = { link.send(Command.GetEqPresets) }) { Text("EQ presets") }
        Button(onClick = { link.send(Command.GetEq) }) { Text("Get EQ") }
        OutlinedButton(onClick = onDisconnect) { Text("Disconnect") }
    }
    Text("Set EQ preset (tap \"EQ presets\" first):")
    FlowRow {
        presetIds.forEach { id ->
            OutlinedButton(onClick = { link.send(Command.SetEqPreset(id)) }) { Text("%02x".format(id)) }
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
