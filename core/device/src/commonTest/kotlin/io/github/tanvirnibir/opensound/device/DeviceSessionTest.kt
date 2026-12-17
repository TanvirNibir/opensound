package io.github.tanvirnibir.opensound.device

import io.github.tanvirnibir.opensound.protocol.Command
import io.github.tanvirnibir.opensound.protocol.NoiseControl
import io.github.tanvirnibir.opensound.protocol.Packet
import io.github.tanvirnibir.opensound.protocol.PacketCodec
import io.github.tanvirnibir.opensound.protocol.PacketType
import io.github.tanvirnibir.opensound.testing.FakeHeadset
import io.github.tanvirnibir.opensound.testing.FakeTransport
import io.github.tanvirnibir.opensound.transport.TransportError
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceSessionTest {
    private val headset = FakeHeadset()
    private val transports = mutableListOf<FakeTransport>()
    private val anc = NoiseControl(enabled = true, ambient = false, ambientLevel = 20)
    private val ambient = NoiseControl(enabled = true, ambient = true, ambientLevel = 20)

    private fun TestScope.connected(): DeviceSession =
        DeviceSession(backgroundScope) { FakeTransport(headset).also { transports += it } }.also {
            it.start()
            runCurrent()
        }

    // Data frames on the link whose payload is exactly this command's (header is 7 bytes, then payload).
    private fun FakeTransport.sentCount(command: Command) =
        sent.count {
            it.size == command.payload.size + 9 &&
                it.copyOfRange(7, it.size - 2).contentEquals(command.payload)
        }

    @Test
    fun connectReadsHeadsetState() =
        runTest {
            val state = connected().state.value
            assertEquals(ConnectionState.CONNECTED, state.connection)
            assertEquals("ULT WEAR", state.model)
            assertEquals("2.1.0", state.firmware)
            assertEquals(90, state.battery)
            assertEquals(headset.noise, state.noise)
            assertEquals(12, state.eqPresetIds.size)
            assertEquals(0x14, state.eqPresetId)
        }

    @Test
    fun ackedCommandSucceedsAndUpdatesState() =
        runTest {
            val session = connected()
            assertTrue(session.send(Command.SetNoiseControl(anc)))
            assertEquals(anc, headset.noise)
            assertEquals(anc, session.state.value.noise, "noise state follows the ACK, no 69 needed")
        }

    @Test
    fun lostFrameIsRetriedAfterOneSecond() =
        runTest {
            val session = connected()
            val start = currentTime
            transports.last().loseSends = 1
            assertTrue(session.send(Command.GetBattery))
            assertEquals(1000, currentTime - start)
            assertEquals(1 + 2, transports.last().sentCount(Command.GetBattery), "connect query + lost + retry")
        }

    @Test
    fun noAckAfterTwoRetriesFailsAndReconnects() =
        runTest {
            val session = connected()
            val start = currentTime
            transports.last().loseSends = 3
            assertFalse(session.send(Command.GetBattery))
            assertEquals(3000, currentTime - start, "1 s timeout × 3 attempts")
            assertEquals(1 + 3, transports.first().sentCount(Command.GetBattery), "connect query + 3 attempts")
            runCurrent()
            assertEquals(ConnectionState.DISCONNECTED, session.state.value.connection)
            advanceTimeBy(1001)
            assertEquals(2, transports.size)
            assertEquals(ConnectionState.CONNECTED, session.state.value.connection)
        }

    @Test
    fun staleAckDoesNotConfirmNextFrameAndRetryKeepsSeq() =
        runTest {
            val session = connected()
            val link = transports.last()
            assertTrue(session.send(Command.GetBattery))
            val ackForA = 1 - link.sent.last { it[1] == PacketType.DATA.toByte() }[2]
            assertTrue(session.send(Command.GetNoiseControl))
            // A duplicate ACK for the first command arrives late; it carries the seq the third one expects.
            link.push(PacketCodec().encode(Packet(PacketType.ACK, ackForA, ByteArray(0))))
            runCurrent()
            link.loseSends = 1
            val start = currentTime
            val pending = async { session.send(Command.GetEq) }
            runCurrent()
            // An ACK with the wrong seq arrives while waiting; it must not confirm the frame either.
            link.push(PacketCodec().encode(Packet(PacketType.ACK, 1 - ackForA, ByteArray(0))))
            assertTrue(pending.await())
            assertEquals(1000, currentTime - start, "confirmed by the retry's ACK, not a stale or wrong one")
            val frames = link.sent.filter { it.copyOfRange(7, it.size - 2).contentEquals(Command.GetEq.payload) }
            assertEquals(frames[frames.size - 2][2], frames.last()[2], "a retry resends the same seq")
        }

    @Test
    fun closeShutsTheLinkAndStopsReconnecting() =
        runTest {
            val session = connected()
            session.close()
            runCurrent()
            assertTrue(transports.single().closed)
            assertEquals(ConnectionState.DISCONNECTED, session.state.value.connection)
            advanceTimeBy(60_000)
            assertEquals(1, transports.size)
        }

    @Test
    fun notificationWhileWaitingForAck() =
        runTest {
            val session = connected()
            headset.noise = ambient
            transports.last().loseSends = 1
            val pending = async { session.send(Command.GetBattery) }
            runCurrent()
            transports.last().push(headset.pressNcButton())
            runCurrent()
            assertEquals(anc, session.state.value.noise, "button notification applied mid-wait")
            assertTrue(pending.await())
        }

    @Test
    fun disconnectMidCommandFailsItAndReconnects() =
        runTest {
            val session = connected()
            transports.last().loseSends = 1
            val pending = async { session.send(Command.GetBattery) }
            runCurrent()
            transports.last().drop()
            assertFalse(pending.await())
            assertEquals(ConnectionState.DISCONNECTED, session.state.value.connection)
            assertEquals(TransportError.DISCONNECTED, session.state.value.lastError)
            assertFalse(session.send(Command.GetBattery), "fails fast while disconnected")
            advanceTimeBy(1001)
            assertEquals(ConnectionState.CONNECTED, session.state.value.connection)
            assertTrue(session.send(Command.GetBattery))
        }

    @Test
    fun twentyFastToggles() =
        runTest {
            val session = connected()
            val results =
                (1..20)
                    .map { i -> async { session.send(Command.SetNoiseControl(if (i % 2 == 0) anc else ambient)) } }
                    .awaitAll()
            assertTrue(results.all { it })
            assertEquals(anc, headset.noise)
            assertEquals(anc, session.state.value.noise)
        }
}
