package io.github.tanvirnibir.opensound.testing

import io.github.tanvirnibir.opensound.protocol.Command
import io.github.tanvirnibir.opensound.protocol.DecodeResult
import io.github.tanvirnibir.opensound.protocol.Event
import io.github.tanvirnibir.opensound.protocol.NoiseControl
import io.github.tanvirnibir.opensound.protocol.Packet
import io.github.tanvirnibir.opensound.protocol.PacketCodec
import io.github.tanvirnibir.opensound.protocol.PacketType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** A scripted session against [FakeHeadset], the same order Sony Sound Connect uses (connect.txt). */
class FakeHeadsetConversationTest {
    private val headset = FakeHeadset()
    private val encoder = PacketCodec()
    private val decoder = PacketCodec()
    private var seq = 0
    private val acks = mutableListOf<Int>()

    private fun send(command: Command): List<Event> {
        val sentSeq = seq
        seq = 1 - seq
        return events(headset.receive(encoder.encode(Packet(PacketType.DATA, sentSeq, command.payload))))
            .also { assertEquals(listOf(1 - sentSeq), acks.toList(), "one ACK for seq $sentSeq") }
    }

    private fun events(bytes: ByteArray): List<Event> {
        acks.clear()
        return decoder.decode(bytes).map { (it as DecodeResult.Decoded).packet }.mapNotNull { packet ->
            if (packet.type == PacketType.ACK) {
                acks += packet.seq
                null
            } else {
                Event.parse(packet.payload)
            }
        }
    }

    @Test
    fun connectReadAndControl() {
        assertEquals(listOf(Event.InitDone), send(Command.Init))
        assertEquals(listOf(Event.ModelName("ULT WEAR")), send(Command.GetModelName))
        assertEquals(listOf(Event.FirmwareVersion("2.1.0")), send(Command.GetFirmwareVersion))
        assertEquals(listOf(Event.Battery(90)), send(Command.GetBattery))
        assertEquals(12, (send(Command.GetEqPresets).single() as Event.EqPresets).ids.size)
        assertEquals(listOf(Event.EqBands(listOf(400, 1000, 2500, 6300, 16000))), send(Command.GetEqBands))

        // Noise control: the headset only ACKs (a 69 isn't guaranteed, see ambient-level.txt).
        val anc = NoiseControl(enabled = true, ambient = false, ambientLevel = 20)
        assertEquals(emptyList(), send(Command.SetNoiseControl(anc)))
        assertEquals(emptyList(), send(Command.SetNoiseControl(NoiseControl(true, true, 7), final = false)))
        assertEquals(emptyList(), send(Command.SetNoiseControl(NoiseControl(true, true, 7))))
        assertEquals(
            listOf(Event.NoiseControlChanged(NoiseControl(true, true, 7), final = true)),
            send(Command.GetNoiseControl),
        )

        // EQ: each 59 carries the selected preset's own values; custom values land on a0 (eq-custom.txt).
        assertEquals(listOf(Event.EqChanged(0x15, listOf(10, 10, 10, 12, 16, 20))), send(Command.SetEqPreset(0x15)))
        val custom = listOf(10, 10, 10, 19, 10, 10)
        assertEquals(listOf(Event.EqChanged(0xa0, custom)), send(Command.SetCustomEq(custom)))
    }

    @Test
    fun physicalButtonSendsUnrequestedNotification() {
        assertEquals(
            listOf(Event.NoiseControlChanged(NoiseControl(true, false, 20), final = true)),
            events(headset.pressNcButton()),
        )
    }

    @Test
    fun silentHeadsetSendsNothing() {
        headset.responding = false
        assertTrue(headset.receive(encoder.encode(Packet(PacketType.DATA, 0, Command.GetBattery.payload))).isEmpty())
    }
}
