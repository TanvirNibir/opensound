package io.github.tanvirnibir.opensound.protocol

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Every frame captured from Sony Sound Connect decodes and re-encodes to the exact same bytes. */
class CaptureFixturesTest {
    private val fixtures =
        File(System.getProperty("opensound.captures"), "ult900n")
            .listFiles { f -> f.extension == "txt" }
            .orEmpty()
            .sorted()

    @Test
    fun fixturesExist() {
        assertTrue(fixtures.size >= 10, "found ${fixtures.size} fixture files in ${fixtures.firstOrNull()?.parent}")
    }

    @Test
    fun everyCapturedFrameRoundTrips() {
        var frames = 0
        for (file in fixtures) {
            val streams = mutableMapOf<String, Pair<PacketCodec, MutableList<Byte>>>()
            val reencoded = mutableMapOf<String, MutableList<Byte>>()
            file.readLines().filter { it.isNotBlank() && !it.startsWith("#") }.forEach { line ->
                val (direction, hex) = line.split(" ")
                val bytes = hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
                val (codec, wire) = streams.getOrPut(direction) { PacketCodec() to mutableListOf() }
                wire += bytes.toList()
                codec.decode(bytes).forEach { result ->
                    val packet = assertIs<DecodeResult.Decoded>(result, "${file.name}: $line").packet
                    reencoded.getOrPut(direction) { mutableListOf() } += PacketCodec().encode(packet).toList()
                    frames++
                }
            }
            streams.forEach { (direction, stream) ->
                assertEquals(stream.second, reencoded[direction], "${file.name} $direction bytes differ")
            }
        }
        assertTrue(frames > 0)
    }
}
