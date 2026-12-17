package io.github.tanvirnibir.opensound.protocol

// Byte values: docs/protocol-ult900n.md#commands, each seen in docs/captures/ult900n/.
private const val CMD_INIT = 0x00
private const val CMD_GET_INFO = 0x04
private const val INFO_MODEL = 0x01
private const val INFO_FIRMWARE = 0x02
private const val CMD_GET_BATTERY = 0x22
private const val BATTERY_SINGLE = 0x00
private const val CMD_GET_EQ_PRESETS = 0x50
private const val CMD_GET_EQ = 0x56
private const val CMD_SET_EQ = 0x58
private const val CMD_GET_EQ_BANDS = 0x5a
private const val CMD_GET_NOISE = 0x66
private const val CMD_SET_NOISE = 0x68
private const val EQ_CUSTOM_ID = 0x00 // `58 03 00 …` as captured when setting custom values
private const val NOISE_CONTROL = 0x17 // inquired type following 66/68/69
private const val EQ = 0x03 // inquired type following 50/56/58/5a
private const val NOISE_D_BYTE = 0x01 // always 01 in the capture (open question 4)
private const val EQ_PRESET_TAIL = 0x02 // byte 3 of `58 03 id 02 …` as captured (open)
private const val EQ_PRESET_LIST_ARG = 0x01 // `50 03 01` as captured

/** Noise control state as the headset encodes it (docs/protocol-ult900n.md#noise-control-fields). */
data class NoiseControl(
    /** Noise control on (ANC or ambient) or off. */
    val enabled: Boolean,
    /** `true` = ambient sound, `false` = ANC. Kept while [enabled] is false. */
    val ambient: Boolean,
    /** Ambient level 1–20. Kept while ambient is not active. */
    val ambientLevel: Int,
)

/** A command the app sends; [payload] is the data of a [PacketType.DATA] frame. */
sealed interface Command {
    /** Payload bytes, first byte = command id. */
    val payload: ByteArray

    /** Connection handshake, sent first (`00 00`). */
    data object Init : Command {
        override val payload get() = bytes(CMD_INIT, 0x00)
    }

    /** Model name (`04 01`). */
    data object GetModelName : Command {
        override val payload get() = bytes(CMD_GET_INFO, INFO_MODEL)
    }

    /** Firmware version (`04 02`). */
    data object GetFirmwareVersion : Command {
        override val payload get() = bytes(CMD_GET_INFO, INFO_FIRMWARE)
    }

    /** Battery level (`22 00`). */
    data object GetBattery : Command {
        override val payload get() = bytes(CMD_GET_BATTERY, BATTERY_SINGLE)
    }

    /** Current noise control (`66 17`). */
    data object GetNoiseControl : Command {
        override val payload get() = bytes(CMD_GET_NOISE, NOISE_CONTROL)
    }

    /** Set noise control (`68 17 a b c d lvl`). [final] = false while the user is still dragging a slider. */
    data class SetNoiseControl(
        val state: NoiseControl,
        val final: Boolean = true,
    ) : Command {
        override val payload
            get() =
                bytes(
                    CMD_SET_NOISE,
                    NOISE_CONTROL,
                    flag(final),
                    flag(state.enabled),
                    flag(state.ambient),
                    NOISE_D_BYTE,
                    state.ambientLevel,
                )
    }

    /** EQ preset ids the headset supports (`50 03 01`). */
    data object GetEqPresets : Command {
        override val payload get() = bytes(CMD_GET_EQ_PRESETS, EQ, EQ_PRESET_LIST_ARG)
    }

    /** Current EQ preset and values (`56 03`). */
    data object GetEq : Command {
        override val payload get() = bytes(CMD_GET_EQ, EQ)
    }

    /** EQ band frequencies (`5a 03`). */
    data object GetEqBands : Command {
        override val payload get() = bytes(CMD_GET_EQ_BANDS, EQ)
    }

    /** Select an EQ preset by id, one of [Event.EqPresets.ids] (`58 03 id 02 00`). */
    data class SetEqPreset(
        val presetId: Int,
    ) : Command {
        override val payload get() = bytes(CMD_SET_EQ, EQ, presetId, EQ_PRESET_TAIL, 0x00)
    }

    /** Set custom EQ values, raw as on the wire (`0x0a` = 0) (`58 03 00 02 06 v0…v5`). */
    data class SetCustomEq(
        val values: List<Int>,
    ) : Command {
        override val payload get() =
            bytes(CMD_SET_EQ, EQ, EQ_CUSTOM_ID, EQ_PRESET_TAIL, values.size) +
                values.map { it.toByte() }.toByteArray()
    }
}

private fun flag(value: Boolean) = if (value) 1 else 0

private fun bytes(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
