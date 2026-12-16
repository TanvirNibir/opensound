package io.github.tanvirnibir.opensound.protocol

/**
 * One MDR frame between the phone and the headset.
 *
 * [type] and [seq] are the raw header bytes (0–255), so frames of unknown type survive a round trip.
 * Framing source: docs/protocol-ult900n.md#framing.
 */
class Packet(
    val type: Int,
    val seq: Int,
    val payload: ByteArray,
) {
    init {
        require(type in 0..BYTE_MAX && seq in 0..BYTE_MAX) { "type and seq must be 0..255, got $type, $seq" }
    }

    override fun equals(other: Any?): Boolean =
        other is Packet && type == other.type && seq == other.seq && payload.contentEquals(other.payload)

    override fun hashCode(): Int = (type * 31 + seq) * 31 + payload.contentHashCode()

    @OptIn(ExperimentalStdlibApi::class)
    override fun toString(): String =
        "Packet(type=0x${type.toByte().toHexString()}, seq=$seq, payload=${payload.toHexString()})"
}

private const val BYTE_MAX = 0xff

/** Frame types seen in the capture (docs/protocol-ult900n.md#framing). */
object PacketType {
    /** Acknowledges a data frame; empty payload, `seq` = 1 − acknowledged seq. */
    const val ACK = 0x01

    /** Data frame carrying the main command set (battery, noise control, EQ, device info). */
    const val DATA = 0x0c

    /** Data frame carrying the second command set (not needed for MVP). */
    const val DATA_2 = 0x0e
}
