package io.github.tanvirnibir.opensound.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Every expected byte string below is a payload copied from docs/captures/ult900n/<file>. */
class CommandEventTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun assertPayload(
        expectedHex: String,
        command: Command,
    ) = assertEquals(
        expectedHex,
        command.payload.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') },
    )

    @Test
    fun encodesCommandsAsCaptured() {
        assertPayload("0000", Command.Init) // connect
        assertPayload("0401", Command.GetModelName) // connect
        assertPayload("0402", Command.GetFirmwareVersion) // connect
        assertPayload("2200", Command.GetBattery) // battery
        assertPayload("6617", Command.GetNoiseControl) // read-state
        assertPayload("500301", Command.GetEqPresets) // eq-preset-list
        assertPayload("5603", Command.GetEq) // read-state
        assertPayload("5a03", Command.GetEqBands) // read-state
        assertPayload("5803140200", Command.SetEqPreset(0x14)) // eq-presets
        assertPayload("58030002060a0a0a080a0a", Command.SetCustomEq(listOf(10, 10, 10, 8, 10, 10))) // eq-custom
    }

    @Test
    fun encodesNoiseControlAsCaptured() {
        val anc = NoiseControl(enabled = true, ambient = false, ambientLevel = 20)
        assertPayload("68170101000114", Command.SetNoiseControl(anc)) // anc-on
        assertPayload("68170101010114", Command.SetNoiseControl(anc.copy(ambient = true))) // ambient-on
        assertPayload(
            "68170001010105",
            Command.SetNoiseControl(NoiseControl(true, true, 5), final = false),
        ) // ambient-level, while dragging
        assertPayload("68170100010114", Command.SetNoiseControl(NoiseControl(false, true, 20))) // nc-off
    }

    @Test
    fun parsesRepliesAsCaptured() {
        assertEquals(Event.InitDone, Event.parse(hex("0100030020020000"))) // connect
        assertEquals(Event.ModelName("ULT WEAR"), Event.parse(hex("050108554c542057454152"))) // connect
        assertEquals(Event.FirmwareVersion("2.1.0"), Event.parse(hex("050205322e312e30"))) // connect
        assertEquals(Event.Battery(90), Event.parse(hex("23005a00"))) // battery
        assertEquals(
            Event.NoiseControlChanged(NoiseControl(true, true, 20), final = true),
            Event.parse(hex("67170101010114")),
        ) // read-state
        assertEquals(
            Event.EqPresets(listOf(0x00, 0x10, 0x11, 0x12, 0x13, 0x14, 0x15, 0x16, 0x17, 0xa0, 0xa1, 0xa2)),
            Event.parse(hex("510306150a0c000010001100120013001400150016001700a000a100a200")),
        ) // eq-preset-list
        assertEquals(
            Event.EqChanged(0x13, listOf(1, 7, 9, 7, 5, 2)),
            Event.parse(hex("5703130206010709070502")),
        ) // read-state
        assertEquals(
            Event.EqBands(listOf(400, 1000, 2500, 6300, 16000)),
            Event.parse(hex("5b03061000010101900103e80109c401189c013e80")),
        ) // read-state
    }

    @Test
    fun parsesNotificationsAsCaptured() {
        assertEquals(
            Event.NoiseControlChanged(NoiseControl(true, false, 20), final = true),
            Event.parse(hex("69170101000114")),
        ) // nc-button
        assertEquals(
            Event.EqChanged(0x14, listOf(0x0a, 0x10, 0x0e, 0x0c, 0x0d, 0x09)),
            Event.parse(hex("59031402060a100e0c0d09")),
        ) // eq-presets
    }

    @Test
    fun reportsMalformedAndUnknownPayloads() {
        assertIs<Event.Malformed>(Event.parse(hex("23"))) // battery reply without level
        assertIs<Event.Malformed>(Event.parse(hex("23006500"))) // battery above 100 %
        assertIs<Event.Malformed>(Event.parse(hex("691701"))) // short noise notification
        assertIs<Event.Malformed>(Event.parse(hex("05010955"))) // string length past the end
        assertIs<Event.Malformed>(Event.parse(hex("5703130206"))) // EQ value count past the end
        assertIs<Event.Unknown>(Event.parse(hex("c9010c")))
        assertIs<Event.Unknown>(Event.parse(hex("05031101"))) // connect: non-string info kind
        assertIs<Event.Unknown>(Event.parse(ByteArray(0)))
    }
}
