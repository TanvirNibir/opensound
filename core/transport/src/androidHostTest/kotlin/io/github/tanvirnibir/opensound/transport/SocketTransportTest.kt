package io.github.tanvirnibir.opensound.transport

import kotlinx.coroutines.runBlocking
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class SocketTransportTest {
    private class FakeSocket(
        override val inputStream: InputStream = ByteArrayInputStream(ByteArray(0)),
        private val failConnect: Boolean = false,
    ) : StreamSocket {
        override val outputStream = ByteArrayOutputStream()
        var closed = false

        override fun connect() {
            if (failConnect) throw IOException("read failed, socket might closed or timeout")
        }

        override fun close() {
            closed = true
        }
    }

    // Battery request frame from docs/captures/ult900n/battery.txt.
    @OptIn(ExperimentalStdlibApi::class)
    private val battery = "3e0c01000000022200313c".hexToByteArray()

    @Test
    fun connectFailureIsTyped() {
        val transport = SocketTransport(FakeSocket(failConnect = true))
        val e = assertFailsWith<TransportException> { runBlocking { transport.connect() } }
        assertEquals(TransportError.CONNECT_FAILED, e.error)
    }

    @Test
    fun sendBeforeConnectIsTyped() {
        val e = assertFailsWith<TransportException> { runBlocking { SocketTransport(FakeSocket()).send(battery) } }
        assertEquals(TransportError.NOT_CONNECTED, e.error)
    }

    @Test
    fun sendWritesBytesAndLogsHex() {
        val socket = FakeSocket()
        val log = mutableListOf<String>()
        val transport = SocketTransport(socket) { log += it }
        runBlocking {
            transport.connect()
            transport.send(battery)
        }
        assertContentEquals(battery, socket.outputStream.toByteArray())
        assertTrue("out 3e0c01000000022200313c" in log, log.toString())
    }

    @Test
    fun incomingEmitsReadsThenReportsDisconnect() {
        val transport = SocketTransport(FakeSocket(ByteArrayInputStream(battery)))
        runBlocking { transport.connect() }
        val chunks = mutableListOf<ByteArray>()
        val e = assertFailsWith<TransportException> { runBlocking { transport.incoming.collect { chunks += it } } }
        assertEquals(TransportError.DISCONNECTED, e.error)
        assertContentEquals(battery, chunks.single())
    }

    @Test
    fun closeClosesSocketAndBlocksSend() {
        val socket = FakeSocket()
        val transport = SocketTransport(socket)
        runBlocking { transport.connect() }
        transport.close()
        assertTrue(socket.closed)
        val e = assertFailsWith<TransportException> { runBlocking { transport.send(battery) } }
        assertEquals(TransportError.NOT_CONNECTED, e.error)
    }
}
