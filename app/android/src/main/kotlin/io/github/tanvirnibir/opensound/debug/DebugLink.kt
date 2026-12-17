package io.github.tanvirnibir.opensound.debug

import io.github.tanvirnibir.opensound.protocol.Command
import io.github.tanvirnibir.opensound.protocol.DecodeResult
import io.github.tanvirnibir.opensound.protocol.Event
import io.github.tanvirnibir.opensound.protocol.Packet
import io.github.tanvirnibir.opensound.protocol.PacketCodec
import io.github.tanvirnibir.opensound.protocol.PacketType
import io.github.tanvirnibir.opensound.transport.Transport
import io.github.tanvirnibir.opensound.transport.TransportException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Debug-screen link: sends commands, ACKs every data frame (seq = 1 − received, docs/protocol-ult900n.md#framing)
 * and reports each decoded frame to [onLog].
 * shortcut: no ACK wait, retry or command queue; DeviceSession replaces this in Step 4.
 */
class DebugLink(
    private val transport: Transport,
    private val scope: CoroutineScope,
    private val onLog: (String) -> Unit,
    private val onEvent: (Event) -> Unit = {},
) {
    private val encoder = PacketCodec()
    private val decoder = PacketCodec()
    private var seq = 0

    /** Connects and keeps reading until the link drops. */
    fun start() =
        scope.launch {
            try {
                transport.connect()
                onLog("connected")
                transport.incoming.collect { bytes -> decoder.decode(bytes).forEach { handle(it) } }
            } catch (e: TransportException) {
                onLog("transport: ${e.error}")
            }
        }

    /** Sends [command] with the next sequence number. */
    fun send(command: Command) =
        scope.launch {
            try {
                transport.send(encoder.encode(Packet(PacketType.DATA, seq, command.payload)))
                seq = 1 - seq // only after a successful send, so a failed one doesn't use up a number
                onLog("sent $command")
            } catch (e: TransportException) {
                onLog("send failed: ${e.error}")
            }
        }

    /** Closes the link. */
    fun close() = transport.close()

    @OptIn(ExperimentalStdlibApi::class)
    private suspend fun handle(result: DecodeResult) {
        when (result) {
            is DecodeResult.Corrupt -> onLog("corrupt ${result.error} ${result.raw.toHexString()}")
            is DecodeResult.Decoded -> {
                val packet = result.packet
                if (packet.type == PacketType.ACK) return
                transport.send(encoder.encode(Packet(PacketType.ACK, 1 - packet.seq, ByteArray(0))))
                val event = Event.parse(packet.payload)
                val detail = if (event is Event.Unknown || event is Event.Malformed) packet.toString() else ""
                onLog("${event::class.simpleName}: $event $detail")
                onEvent(event)
            }
        }
    }
}
