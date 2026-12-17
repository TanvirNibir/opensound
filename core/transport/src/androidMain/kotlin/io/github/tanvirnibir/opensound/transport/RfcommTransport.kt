package io.github.tanvirnibir.opensound.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.util.Log
import java.util.UUID

/** Sony headset control service, from the SDP record in docs/protocol-ult900n.md#transport. */
val SONY_SERVICE_UUID: UUID = UUID.fromString("956c7b26-d49a-4ba8-b03f-b17d393cb6e2")

private const val LOG_TAG = "OpenSound"

/**
 * RFCOMM [Transport] to [device]'s Sony control service.
 * The caller must hold BLUETOOTH_CONNECT (API 31+) or BLUETOOTH (API ≤ 30) before [Transport.connect]:
 * BluetoothSocket.connect requires it (Android SDK source, @RequiresBluetoothConnectPermission).
 */
fun rfcommTransport(device: BluetoothDevice): Transport {
    val socket = device.createRfcommSocketToServiceRecord(SONY_SERVICE_UUID)
    val streams =
        object : StreamSocket {
            @SuppressLint("MissingPermission") // documented precondition above; callers check it
            override fun connect() = socket.connect()

            override val inputStream get() = socket.inputStream

            override val outputStream get() = socket.outputStream

            override fun close() = socket.close()
        }
    return SocketTransport(streams) { Log.d(LOG_TAG, it) }
}
