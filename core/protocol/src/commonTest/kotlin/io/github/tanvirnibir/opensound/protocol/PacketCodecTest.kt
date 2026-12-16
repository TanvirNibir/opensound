package io.github.tanvirnibir.opensound.protocol

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PacketCodecTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private fun ok(results: List<DecodeResult>) = results.map { assertIs<DecodeResult.Decoded>(it).packet }

    // Battery request from docs/captures/ult900n/battery.txt.
    private val batteryRequest = hex("3e0c01000000022200313c")

    @Test
    fun encodesCapturedFrame() {
        val packet = Packet(PacketType.DATA, seq = 1, payload = hex("2200"))
        assertTrue(batteryRequest.contentEquals(PacketCodec().encode(packet)))
    }

    @Test
    fun decodesCapturedFrame() {
        val packets = ok(PacketCodec().decode(batteryRequest))
        assertEquals(listOf(Packet(PacketType.DATA, 1, hex("2200"))), packets)
    }

    @Test
    fun decodesFrameSplitAcrossReads() {
        val codec = PacketCodec()
        val results = batteryRequest.map { codec.decode(byteArrayOf(it)) }.flatten()
        assertEquals(listOf(Packet(PacketType.DATA, 1, hex("2200"))), ok(results))
    }

    @Test
    fun decodesTwoFramesInOneRead() {
        // ACK + command in one RFCOMM payload, docs/captures/ult900n/connect.txt.
        val packets = ok(PacketCodec().decode(hex("3e010100000000023c3e0c01000000020200113c")))
        assertEquals(
            listOf(Packet(PacketType.ACK, 1, ByteArray(0)), Packet(PacketType.DATA, 1, hex("0200"))),
            packets,
        )
    }

    @Test
    fun reportsBadChecksumAndKeepsDecoding() {
        val bad = batteryRequest.copyOf().also { it[it.size - 2] = 0x00 }
        val results = PacketCodec().decode(bad + batteryRequest)
        assertEquals(DecodeError.BAD_CHECKSUM, assertIs<DecodeResult.Corrupt>(results[0]).error)
        assertIs<DecodeResult.Decoded>(results[1])
    }

    @Test
    fun reportsLengthMismatch() {
        val wrongLength = hex("3e0c01000000032200323c") // says 3 payload bytes, has 2
        val result = PacketCodec().decode(wrongLength).single()
        assertEquals(DecodeError.BAD_LENGTH, assertIs<DecodeResult.Corrupt>(result).error)
    }

    @Test
    fun escapesMarkerBytesInPayload() {
        val packet = Packet(PacketType.DATA, 0, hex("3c3d3e01"))
        val encoded = PacketCodec().encode(packet)
        // Every 0x3c/0x3d/0x3e inside the frame is sent as 0x3d + (byte & 0xef).
        assertTrue(hex("3e0c00000000043d2c3d2d3d2e01c83c").contentEquals(encoded))
        assertEquals(listOf(packet), ok(PacketCodec().decode(encoded)))
    }

    @Test
    fun handlesEscapeSplitAcrossReads() {
        val encoded = PacketCodec().encode(Packet(PacketType.DATA, 0, hex("3c")))
        val split = encoded.indexOf(0x3d.toByte()) + 1
        val codec = PacketCodec()
        val results =
            codec.decode(encoded.copyOfRange(0, split)) + codec.decode(encoded.copyOfRange(split, encoded.size))
        assertEquals(listOf(Packet(PacketType.DATA, 0, hex("3c"))), ok(results))
    }

    @Test
    fun reportsFrameCutOffByNewStartMarker() {
        val results = PacketCodec().decode(hex("3e0c0100") + batteryRequest)
        assertEquals(DecodeError.TRUNCATED, assertIs<DecodeResult.Corrupt>(results[0]).error)
        assertIs<DecodeResult.Decoded>(results[1])
    }

    @Test
    fun dropsOversizedFrameWithoutEndMarker() {
        val codec = PacketCodec()
        val results = codec.decode(byteArrayOf(0x3e) + ByteArray(10_000) { 0x01 }) + codec.decode(batteryRequest)
        assertEquals(DecodeError.TRUNCATED, assertIs<DecodeResult.Corrupt>(results[0]).error)
        assertIs<DecodeResult.Decoded>(results.last())
    }

    @Test
    fun rejectsOutOfRangeHeaderValues() {
        assertFailsWith<IllegalArgumentException> { Packet(0x10c, 0, ByteArray(0)) }
        assertFailsWith<IllegalArgumentException> { Packet(PacketType.DATA, -1, ByteArray(0)) }
    }

    @Test
    fun ignoresBytesOutsideFrames() {
        val packets = ok(PacketCodec().decode(hex("0001") + batteryRequest + hex("ff")))
        assertEquals(1, packets.size)
    }

    @Test
    fun roundTripsRandomPacketsInRandomChunks() {
        val random = Random(seed = 42)
        repeat(1_000) {
            val packet = Packet(random.nextInt(256), random.nextInt(2), random.nextBytes(random.nextInt(0, 300)))
            val encoded = PacketCodec().encode(packet)
            val codec = PacketCodec()
            val cut = random.nextInt(encoded.size + 1)
            val results =
                codec.decode(encoded.copyOfRange(0, cut)) + codec.decode(encoded.copyOfRange(cut, encoded.size))
            assertEquals(listOf(packet), ok(results), "packet $it")
        }
    }
}
