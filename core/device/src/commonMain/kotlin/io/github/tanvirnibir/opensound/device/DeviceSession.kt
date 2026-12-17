package io.github.tanvirnibir.opensound.device

import io.github.tanvirnibir.opensound.protocol.Command
import io.github.tanvirnibir.opensound.protocol.DecodeResult
import io.github.tanvirnibir.opensound.protocol.Event
import io.github.tanvirnibir.opensound.protocol.NoiseControl
import io.github.tanvirnibir.opensound.protocol.Packet
import io.github.tanvirnibir.opensound.protocol.PacketCodec
import io.github.tanvirnibir.opensound.protocol.PacketType
import io.github.tanvirnibir.opensound.transport.Transport
import io.github.tanvirnibir.opensound.transport.TransportError
import io.github.tanvirnibir.opensound.transport.TransportException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.concurrent.Volatile
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Why [DeviceSession.send] failed. */
sealed interface DeviceError {
    /** No link right now; the session is (re)connecting. */
    data object NotConnected : DeviceError

    /** The headset never ACKed, even after retries; the session reconnects. */
    data object NoAck : DeviceError

    /** The link dropped while the command was in flight. */
    data object LinkLost : DeviceError

    /** Connected, but the headset hasn't reported the value this needs yet (connect queries still running). */
    data object NotReady : DeviceError

    /** Connected, but OpenSound has no profile for this model yet. */
    data object UnsupportedModel : DeviceError
}

/** Whether the session currently has a working link. */
enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED }

/** Everything known about the headset. Values keep their last known value while disconnected. */
data class DeviceState(
    val connection: ConnectionState = ConnectionState.DISCONNECTED,
    /** Why the last connection failed or dropped; cleared on connect. */
    val lastError: TransportError? = null,
    val model: String? = null,
    val firmware: String? = null,
    val battery: Int? = null,
    val noise: NoiseControl? = null,
    val eqPresetIds: List<Int> = emptyList(),
    val eqPresetId: Int? = null,
    val eqValues: List<Int> = emptyList(),
)

// What Sony Sound Connect asks right after connecting (docs/captures/ult900n/connect.txt).
private val CONNECT_QUERIES =
    listOf(
        Command.Init,
        Command.GetModelName,
        Command.GetFirmwareVersion,
        Command.GetBattery,
        Command.GetNoiseControl,
        Command.GetEqPresets,
        Command.GetEq,
    )

private val MAX_BACKOFF = 30.seconds
private const val BACKOFF_DOUBLINGS = 5

// 1 s, 2 s, 4 s … up to 30 s; failures is at least 1 here.
private fun backoff(failures: Int): Duration =
    minOf(MAX_BACKOFF, 1.seconds * (1 shl (failures - 1).coerceIn(0, BACKOFF_DOUBLINGS)))

/**
 * One headset connection. A single reader coroutine handles ACKs, replies and notifications;
 * commands go through a [Channel] so only one is in flight, each retried [retries] times after
 * [ackTimeout] without its ACK (docs/protocol-ult900n.md#framing). Reconnects with exponential backoff
 * until [close]. A command that gets no ACK after all retries drops the link, which then reconnects.
 */
class DeviceSession(
    private val scope: CoroutineScope,
    private val ackTimeout: Duration = 1.seconds,
    private val retries: Int = 2,
    private val openTransport: () -> Transport,
) {
    private class Request(
        val command: Command,
    ) {
        val done = CompletableDeferred<DeviceError?>()
    }

    private val mutableState = MutableStateFlow(DeviceState())
    private val requests = Channel<Request>(Channel.UNLIMITED)
    private var job: Job? = null
    private var failures = 0

    @Volatile private var current: Transport? = null

    /** The headset as last reported. */
    val state: StateFlow<DeviceState> = mutableState.asStateFlow()

    /** Starts connecting; does nothing if already started. Call [start] and [close] from one thread. */
    fun start() {
        if (job == null) job = scope.launch { connectForever() }
    }

    /** Disconnects and stops reconnecting. */
    fun close() {
        job?.cancel()
        job = null
        current?.close() // a blocking connect or read ignores cancellation; closing the socket ends it
    }

    /** Sends [command] after any queued ones. Returns null once the headset ACKs it, else why it failed. */
    suspend fun send(command: Command): DeviceError? {
        if (state.value.connection != ConnectionState.CONNECTED) return DeviceError.NotConnected
        val request = Request(command)
        requests.send(request)
        if (job?.isActive != true) failQueued() // closed between the check above and the enqueue
        return request.done.await()
    }

    private suspend fun connectForever() {
        while (true) {
            mutableState.update { it.copy(connection = ConnectionState.CONNECTING) }
            var transport: Transport? = null
            try {
                transport = openTransport().also { current = it }
                transport.connect()
                failQueued() // sent while disconnected; don't replay stale commands on a new link
                // Fresh link: forget the previous link's values so nothing is checked against stale state.
                mutableState.value = DeviceState(connection = ConnectionState.CONNECTED)
                converse(transport)
            } catch (e: TransportException) {
                failures++
                mutableState.update { it.copy(lastError = e.error) }
            } finally {
                transport?.close()
                mutableState.update { it.copy(connection = ConnectionState.DISCONNECTED) }
                failQueued()
            }
            delay(backoff(failures))
        }
    }

    private fun failQueued() {
        while (true) {
            val request = requests.tryReceive().getOrNull() ?: return
            request.done.complete(DeviceError.NotConnected)
        }
    }

    // Runs until the link drops (reader throws) or a command goes unACKed; always ends by throwing.
    private suspend fun converse(transport: Transport): Unit =
        coroutineScope {
            val codec = PacketCodec()
            val acks = Channel<Int>(Channel.UNLIMITED)
            launch { read(transport, acks) }
            // Close before coroutineScope waits for the reader: a blocking read only ends when the socket closes.
            try {
                talk(transport, codec, acks)
            } finally {
                transport.close()
            }
        }

    private suspend fun talk(
        transport: Transport,
        codec: PacketCodec,
        acks: Channel<Int>,
    ) {
        var seq = 0

        suspend fun exchange(command: Command): Boolean {
            val frame = codec.encode(Packet(PacketType.DATA, seq, command.payload))
            repeat(1 + retries) {
                // Drop late ACKs left from earlier frames so they can't confirm this one.
                while (acks.tryReceive().isSuccess) continue
                transport.send(frame)
                val acked = withTimeoutOrNull(ackTimeout) { while (acks.receive() != 1 - seq) continue }
                if (acked != null) {
                    seq = 1 - seq
                    return true
                }
            }
            return false
        }

        for (command in CONNECT_QUERIES) {
            if (!exchange(command)) throw TransportException(TransportError.DISCONNECTED)
        }
        failures = 0 // only a link that completed the handshake resets the backoff
        for (request in requests) {
            try {
                val acked = exchange(request.command)
                if (acked) confirmed(request.command)
                request.done.complete(if (acked) null else DeviceError.NoAck)
                if (!acked) throw TransportException(TransportError.DISCONNECTED)
            } finally {
                request.done.complete(DeviceError.LinkLost) // no-op unless the link dropped mid-command
            }
        }
    }

    // State follows an ACKed command before send() returns.
    private fun confirmed(command: Command) {
        // The headset only ACKs a noise change; a 69 isn't guaranteed (docs/protocol-ult900n.md).
        if (command is Command.SetNoiseControl) mutableState.update { it.copy(noise = command.state) }
    }

    private suspend fun read(
        transport: Transport,
        acks: Channel<Int>,
    ) {
        val decoder = PacketCodec()
        val encoder = PacketCodec()
        transport.incoming.collect { bytes ->
            for (result in decoder.decode(bytes)) {
                // Corrupt frames get no ACK, so the headset sends them again. A seq other than 0/1 isn't
                // this protocol's framing and has no valid ACK, so it is dropped too.
                val packet = (result as? DecodeResult.Decoded)?.packet?.takeIf { it.seq in 0..1 } ?: continue
                if (packet.type == PacketType.ACK) {
                    acks.send(packet.seq)
                } else {
                    transport.send(encoder.encode(Packet(PacketType.ACK, 1 - packet.seq, ByteArray(0))))
                    apply(Event.parse(packet.payload))
                }
            }
        }
    }

    private fun apply(event: Event) =
        mutableState.update { s ->
            when (event) {
                is Event.ModelName -> s.copy(model = event.name)
                is Event.FirmwareVersion -> s.copy(firmware = event.version)
                is Event.Battery -> s.copy(battery = event.level)
                is Event.NoiseControlChanged -> s.copy(noise = event.state)
                is Event.EqPresets -> s.copy(eqPresetIds = event.ids)
                is Event.EqChanged -> s.copy(eqPresetId = event.presetId, eqValues = event.values)
                else -> s
            }
        }
}
