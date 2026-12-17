package io.github.tanvirnibir.opensound.transport

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

private const val READ_BUFFER_BYTES = 1024

/** The parts of a stream socket [SocketTransport] needs; Android's BluetoothSocket fits it, tests fake it. */
interface StreamSocket : Closeable {
    /** Blocks until connected; throws [IOException] on failure. */
    fun connect()

    /** Valid after [connect]. */
    val inputStream: InputStream

    /** Valid after [connect]. */
    val outputStream: OutputStream
}

/** [Transport] over a blocking [StreamSocket]. Every read and write is passed to [log] as hex. */
class SocketTransport(
    private val socket: StreamSocket,
    private val log: (String) -> Unit = {},
) : Transport {
    @Volatile private var connected = false

    // One write at a time: concurrent sends (command + ACK) must reach the socket whole and in order.
    private val writeLock = Mutex()

    override suspend fun connect() =
        withContext(Dispatchers.IO) {
            try {
                socket.connect()
                connected = true
                log("connected")
            } catch (e: IOException) {
                throw TransportException(TransportError.CONNECT_FAILED, e)
            } catch (e: SecurityException) {
                // BLUETOOTH_CONNECT missing or revoked
                throw TransportException(TransportError.CONNECT_FAILED, e)
            }
        }

    @OptIn(ExperimentalStdlibApi::class)
    override val incoming: Flow<ByteArray> =
        flow {
            if (!connected) throw TransportException(TransportError.NOT_CONNECTED)
            val buffer = ByteArray(READ_BUFFER_BYTES)
            while (true) {
                // Read on IO but emit in the collector's context: with flowOn, a read error cancels the
                // buffer and drops the last chunk read before the link dropped.
                val count =
                    withContext(Dispatchers.IO) {
                        try {
                            socket.inputStream.read(buffer)
                        } catch (e: IOException) {
                            throw TransportException(TransportError.DISCONNECTED, e)
                        }
                    }
                if (count < 0) throw TransportException(TransportError.DISCONNECTED)
                val bytes = buffer.copyOf(count)
                log("in  ${bytes.toHexString()}")
                emit(bytes)
            }
        }

    @OptIn(ExperimentalStdlibApi::class)
    override suspend fun send(bytes: ByteArray) =
        withContext(Dispatchers.IO) {
            if (!connected) throw TransportException(TransportError.NOT_CONNECTED)
            try {
                writeLock.withLock {
                    socket.outputStream.write(bytes)
                    socket.outputStream.flush()
                }
                log("out ${bytes.toHexString()}")
            } catch (e: IOException) {
                throw TransportException(TransportError.DISCONNECTED, e)
            }
        }

    override fun close() {
        connected = false
        try {
            socket.close()
        } catch (e: IOException) {
            log("close failed: ${e.message}")
        }
    }
}
