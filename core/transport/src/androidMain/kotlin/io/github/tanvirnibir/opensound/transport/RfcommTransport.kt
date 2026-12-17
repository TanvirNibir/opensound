package io.github.tanvirnibir.opensound.transport

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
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
    val streams =
        object : StreamSocket {
            @Volatile private var socket: BluetoothSocket? = null

            @Volatile private var closed = false

            // Created here, not up front: with Bluetooth off it throws IOException,
            // which SocketTransport.connect maps to CONNECT_FAILED.
            @SuppressLint("MissingPermission") // documented precondition above; callers check it
            override fun connect() {
                val created = device.createRfcommSocketToServiceRecord(SONY_SERVICE_UUID)
                socket = created
                // close() may have run before `socket` was set; it couldn't close this one, so stop here.
                if (closed) created.close()
                created.connect()
            }

            override val inputStream get() = checkNotNull(socket) { "not connected" }.inputStream

            override val outputStream get() = checkNotNull(socket) { "not connected" }.outputStream

            override fun close() {
                closed = true
                socket?.close()
            }
        }
    return SocketTransport(streams) { Log.d(LOG_TAG, it) }
}
