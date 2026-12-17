package io.github.tanvirnibir.opensound.transport

import kotlinx.coroutines.flow.Flow

/** A byte link to one headset. Knows nothing about packets; see core/protocol for framing. */
interface Transport {
    /** Opens the link. Throws [TransportException] with [TransportError.CONNECT_FAILED] on failure. */
    suspend fun connect()

    /**
     * Bytes as they arrive, one chunk per read. Collect once. Ends by throwing [TransportException]
     * with [TransportError.DISCONNECTED] when the link drops or [close] is called.
     */
    val incoming: Flow<ByteArray>

    /** Writes [bytes]. Throws [TransportException] if not connected or the link drops. */
    suspend fun send(bytes: ByteArray)

    /** Closes the link; safe to call more than once. */
    fun close()
}

/** Why a transport operation failed. */
enum class TransportError {
    /** The link couldn't be opened (headset off, out of range, channel busy, permission missing). */
    CONNECT_FAILED,

    /** [Transport.send] or [Transport.incoming] used before [Transport.connect] succeeded. */
    NOT_CONNECTED,

    /** The open link dropped or was closed. */
    DISCONNECTED,
}

/** A failed transport operation; [error] says why, [cause] holds the platform exception if any. */
class TransportException(
    val error: TransportError,
    cause: Throwable? = null,
) : Exception(error.name, cause)
