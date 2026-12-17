package io.github.tanvirnibir.opensound.testing

import io.github.tanvirnibir.opensound.transport.Transport
import io.github.tanvirnibir.opensound.transport.TransportError
import io.github.tanvirnibir.opensound.transport.TransportException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext

/**
 * [Transport] wired to a [FakeHeadset]: whatever the app sends is answered by [headset].
 * [push] injects unrequested headset bytes; [drop] simulates the link going down.
 */
class FakeTransport(
    val headset: FakeHeadset = FakeHeadset(),
    private val failConnect: Boolean = false,
) : Transport {
    private val fromHeadset = Channel<ByteArray>(Channel.UNLIMITED)
    private var connected = false

    /** True after [close] or [drop]. */
    var closed = false
        private set

    /** Every chunk the app has sent, in order. */
    val sent = mutableListOf<ByteArray>()

    /** The next this-many sends are lost on the way (no ACK, no reply), to test retries. */
    var loseSends = 0

    override suspend fun connect() {
        if (failConnect) throw TransportException(TransportError.CONNECT_FAILED)
        connected = true
    }

    override val incoming: Flow<ByteArray> =
        flow {
            while (true) {
                // Like a blocking socket read: cancellation doesn't stop it, only close() or drop() does.
                val bytes = withContext(NonCancellable) { fromHeadset.receiveCatching().getOrNull() } ?: break
                emit(bytes)
            }
            throw TransportException(TransportError.DISCONNECTED)
        }

    override suspend fun send(bytes: ByteArray) {
        if (!connected) throw TransportException(TransportError.NOT_CONNECTED)
        sent += bytes
        if (loseSends > 0) {
            loseSends--
            return
        }
        push(headset.receive(bytes))
    }

    /** Delivers [bytes] from the headset to the app, e.g. `push(headset.pressNcButton())`. */
    fun push(bytes: ByteArray) {
        if (bytes.isNotEmpty()) fromHeadset.trySend(bytes)
    }

    /** The link drops: [incoming] ends with DISCONNECTED and sends fail. */
    fun drop() {
        connected = false
        closed = true
        fromHeadset.close()
    }

    override fun close() = drop()
}
