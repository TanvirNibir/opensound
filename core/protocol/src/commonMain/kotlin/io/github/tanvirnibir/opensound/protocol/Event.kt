package io.github.tanvirnibir.opensound.protocol

// Byte offsets: docs/protocol-ult900n.md#commands, each seen in docs/captures/ult900n/.
private const val BYTE_MASK = 0xff
private const val INIT_REPLY = 0x01
private const val INFO_REPLY = 0x05
private const val INFO_MODEL = 0x01
private const val INFO_FIRMWARE = 0x02
private const val BATTERY_REPLY = 0x23
private const val NOISE_REPLY = 0x67
private const val NOISE_NOTIFY = 0x69
private const val EQ_PRESETS_REPLY = 0x51
private const val EQ_REPLY = 0x57
private const val EQ_NOTIFY = 0x59
private const val EQ_BANDS_REPLY = 0x5b
private const val NOISE_SIZE = 7 // 67/69 17 a b c d lvl
private const val EQ_COUNT_AT = 4 // 57/59 03 id x count v…
private const val EQ_PRESET_COUNT_AT = 5 // 51 03 06 15 0a count (id 00)…
private const val EQ_BANDS_FIRST = 6 // 5b 03 06 10 00 01, then (01 freqHi freqLo)×5
private const val ENTRY_PAIR = 2
private const val ENTRY_TRIPLE = 3
private const val STRING_LEN_AT = 2 // 05 kind len text
private const val BATTERY_LEVEL_AT = 2 // 23 00 level x
private const val MAX_PERCENT = 100
private const val NOISE_FINAL_AT = 2 // 67/69 17 a b c d lvl
private const val NOISE_ENABLED_AT = 3
private const val NOISE_AMBIENT_AT = 4
private const val NOISE_LEVEL_AT = 6
private const val EQ_PRESET_ID_AT = 2

/** Something the headset sent, parsed from the payload of a [PacketType.DATA] frame. */
sealed interface Event {
    /** Reply to [Command.Init]; its fields are still open. */
    data object InitDone : Event

    /** Reply to [Command.GetModelName]. */
    data class ModelName(
        val name: String,
    ) : Event

    /** Reply to [Command.GetFirmwareVersion]. */
    data class FirmwareVersion(
        val version: String,
    ) : Event

    /** Battery percentage, reply to [Command.GetBattery]. The trailing byte is still open. */
    data class Battery(
        val level: Int,
    ) : Event

    /** Noise control, as a reply (`67`) or a notification (`69`, also after the physical button). */
    data class NoiseControlChanged(
        val state: NoiseControl,
        val final: Boolean,
    ) : Event

    /** Preset ids the headset supports, reply to [Command.GetEqPresets]. */
    data class EqPresets(
        val ids: List<Int>,
    ) : Event

    /** Active preset and its raw values (`0x0a` = 0), as a reply (`57`) or a notification (`59`). */
    data class EqChanged(
        val presetId: Int,
        val values: List<Int>,
    ) : Event

    /** EQ band centre frequencies in Hz, reply to [Command.GetEqBands]. */
    data class EqBands(
        val frequenciesHz: List<Int>,
    ) : Event

    /** A command id this app doesn't use yet. */
    class Unknown(
        val payload: ByteArray,
    ) : Event

    /** A known command id whose payload is too short or inconsistent. */
    class Malformed(
        val payload: ByteArray,
    ) : Event

    companion object {
        /** Parses a data frame payload. Never throws. */
        fun parse(payload: ByteArray): Event {
            val p = payload.map { it.toInt() and BYTE_MASK }
            return when (p.firstOrNull()) {
                INIT_REPLY -> InitDone
                INFO_REPLY -> parseInfo(p, payload)
                BATTERY_REPLY ->
                    p.getOrNull(BATTERY_LEVEL_AT)?.takeIf { it in 0..MAX_PERCENT }?.let { Battery(it) }
                        ?: Malformed(payload)
                NOISE_REPLY, NOISE_NOTIFY -> parseNoise(p, payload)
                EQ_PRESETS_REPLY -> parsePresets(p, payload)
                EQ_REPLY, EQ_NOTIFY -> parseEq(p, payload)
                EQ_BANDS_REPLY -> parseBands(p, payload)
                else -> Unknown(payload)
            }
        }

        private fun parseInfo(
            p: List<Int>,
            payload: ByteArray,
        ): Event {
            val kind = p.getOrNull(1)
            // Other kinds aren't strings: connect.txt has `05 03 11 01`.
            if (kind != INFO_MODEL && kind != INFO_FIRMWARE) return Unknown(payload)
            val len = p.getOrNull(STRING_LEN_AT) ?: return Malformed(payload)
            if (p.size != STRING_LEN_AT + 1 + len) return Malformed(payload)
            val text = payload.copyOfRange(STRING_LEN_AT + 1, payload.size).decodeToString()
            return if (kind == INFO_MODEL) ModelName(text) else FirmwareVersion(text)
        }

        private fun parseNoise(
            p: List<Int>,
            payload: ByteArray,
        ): Event {
            if (p.size != NOISE_SIZE) return Malformed(payload)
            val state = NoiseControl(p[NOISE_ENABLED_AT] == 1, p[NOISE_AMBIENT_AT] == 1, p[NOISE_LEVEL_AT])
            return NoiseControlChanged(state, final = p[NOISE_FINAL_AT] == 1)
        }

        private fun parsePresets(
            p: List<Int>,
            payload: ByteArray,
        ): Event {
            val count = p.getOrNull(EQ_PRESET_COUNT_AT) ?: return Malformed(payload)
            val first = EQ_PRESET_COUNT_AT + 1
            if (p.size != first + count * ENTRY_PAIR) return Malformed(payload)
            return EqPresets((0 until count).map { p[first + it * ENTRY_PAIR] })
        }

        private fun parseEq(
            p: List<Int>,
            payload: ByteArray,
        ): Event {
            val count = p.getOrNull(EQ_COUNT_AT) ?: return Malformed(payload)
            if (p.size != EQ_COUNT_AT + 1 + count) return Malformed(payload)
            return EqChanged(presetId = p[EQ_PRESET_ID_AT], values = p.subList(EQ_COUNT_AT + 1, p.size))
        }

        private fun parseBands(
            p: List<Int>,
            payload: ByteArray,
        ): Event {
            if (p.size <= EQ_BANDS_FIRST || (p.size - EQ_BANDS_FIRST) % ENTRY_TRIPLE != 0) return Malformed(payload)
            val freqs =
                (EQ_BANDS_FIRST until p.size step ENTRY_TRIPLE).map { (p[it + 1] shl Byte.SIZE_BITS) or p[it + 2] }
            return EqBands(freqs)
        }
    }
}
