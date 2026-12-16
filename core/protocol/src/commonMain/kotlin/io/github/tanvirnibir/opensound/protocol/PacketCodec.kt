package io.github.tanvirnibir.opensound.protocol

// All byte values below: docs/protocol-ult900n.md#framing (verified on 656 captured frames).
private const val START: Byte = 0x3e
private const val END: Byte = 0x3c
private const val ESCAPE: Byte = 0x3d
private const val ESCAPE_MASK = 0x10
private const val LENGTH_START = 2 // header: type, seq, then the length field
private const val LENGTH_BYTES = 4 // big-endian
private const val HEADER_SIZE = LENGTH_START + LENGTH_BYTES
private const val BITS_PER_BYTE = 8

// Largest captured frame is 247 bytes between markers; a buffer past this means a lost end marker.
private const val MAX_FRAME_BYTES = 4096
private const val BYTE_MASK = 0xff

/** Why a received frame was rejected. */
enum class DecodeError {
    /** Checksum byte doesn't match the sum of the header and payload. */
    BAD_CHECKSUM,

    /** Length field doesn't match the bytes between the markers, or the frame is too short. */
    BAD_LENGTH,

    /** Escape byte not followed by a valid escaped byte. */
    BAD_ESCAPE,

    /** A new start marker, or more than the maximum frame size, arrived before the end marker. */
    TRUNCATED,
}

/** Result of decoding one frame. */
sealed interface DecodeResult {
    /** A valid frame. */
    data class Decoded(
        val packet: Packet,
    ) : DecodeResult

    /** A complete but invalid frame; [raw] holds the bytes between the markers as received. */
    class Corrupt(
        val error: DecodeError,
        val raw: ByteArray,
    ) : DecodeResult
}

/**
 * Encodes packets and decodes a byte stream into packets.
 *
 * Decoding is stateful: feed bytes in the order they arrive, from one direction only. Bytes outside
 * a frame (before a start marker) are dropped; a frame split across reads is buffered until its end marker.
 */
class PacketCodec {
    private val buffer = mutableListOf<Byte>()
    private var inFrame = false

    /** Returns the wire bytes for [packet], including markers, checksum and escaping. */
    fun encode(packet: Packet): ByteArray {
        val size = packet.payload.size
        val length = ByteArray(LENGTH_BYTES) { i -> (size ushr (BITS_PER_BYTE * (LENGTH_BYTES - 1 - i))).toByte() }
        val body = byteArrayOf(packet.type.toByte(), packet.seq.toByte()) + length + packet.payload
        val out = mutableListOf(START)
        for (b in body + checksum(body)) {
            if (b == START || b == END || b == ESCAPE) {
                out += ESCAPE
                out += (b.toInt() and ESCAPE_MASK.inv()).toByte()
            } else {
                out += b
            }
        }
        out += END
        return out.toByteArray()
    }

    /** Feeds received [bytes] and returns every frame completed by them, in order. */
    fun decode(bytes: ByteArray): List<DecodeResult> {
        val results = mutableListOf<DecodeResult>()
        for (b in bytes) {
            when {
                b == START -> {
                    if (inFrame) results += DecodeResult.Corrupt(DecodeError.TRUNCATED, buffer.toByteArray())
                    buffer.clear()
                    inFrame = true
                }
                !inFrame -> Unit
                b == END -> {
                    results += parse(buffer.toByteArray())
                    buffer.clear()
                    inFrame = false
                }
                buffer.size == MAX_FRAME_BYTES -> {
                    results += DecodeResult.Corrupt(DecodeError.TRUNCATED, buffer.toByteArray())
                    buffer.clear()
                    inFrame = false
                }
                else -> buffer += b
            }
        }
        return results
    }

    private fun parse(raw: ByteArray): DecodeResult {
        val body = unescape(raw) ?: return DecodeResult.Corrupt(DecodeError.BAD_ESCAPE, raw)
        if (body.size < HEADER_SIZE + 1) return DecodeResult.Corrupt(DecodeError.BAD_LENGTH, raw)
        val length =
            (LENGTH_START until HEADER_SIZE).fold(0) { acc, i ->
                (acc shl BITS_PER_BYTE) or
                    (body[i].toInt() and BYTE_MASK)
            }
        if (length != body.size - HEADER_SIZE - 1) return DecodeResult.Corrupt(DecodeError.BAD_LENGTH, raw)
        val content = body.copyOfRange(0, body.size - 1)
        if (checksum(content) != body.last()) return DecodeResult.Corrupt(DecodeError.BAD_CHECKSUM, raw)
        val packet =
            Packet(
                type = body[0].toInt() and BYTE_MASK,
                seq = body[1].toInt() and BYTE_MASK,
                payload = body.copyOfRange(HEADER_SIZE, body.size - 1),
            )
        return DecodeResult.Decoded(packet)
    }

    private fun unescape(raw: ByteArray): ByteArray? {
        val out = ArrayList<Byte>(raw.size)
        var i = 0
        while (i < raw.size) {
            if (raw[i] == ESCAPE) {
                val next = raw.getOrNull(i + 1) ?: return null
                val value = (next.toInt() or ESCAPE_MASK).toByte()
                if (value != START && value != END && value != ESCAPE) return null
                out += value
                i += 2
            } else {
                out += raw[i++]
            }
        }
        return out.toByteArray()
    }

    private fun checksum(bytes: ByteArray): Byte = bytes.sumOf { it.toInt() and BYTE_MASK }.toByte()
}
