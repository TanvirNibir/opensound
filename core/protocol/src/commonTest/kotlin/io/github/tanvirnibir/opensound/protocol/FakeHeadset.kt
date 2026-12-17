package io.github.tanvirnibir.opensound.protocol

/**
 * Answers commands like the WH-ULT900N in docs/captures/ult900n/: ACKs every data frame
 * (seq = 1 − received seq), replies with captured payload layouts, and notifies changes.
 * Set [responding] = false to simulate a headset that stops answering (timeouts).
 */
class FakeHeadset {
    var battery = 90
    var noise = NoiseControl(enabled = true, ambient = true, ambientLevel = 20)
    var eqPresetId = 0x14
    var eqValues = listOf(0x0a, 0x10, 0x0e, 0x0c, 0x0d, 0x09)
    var responding = true

    private val decoder = PacketCodec()
    private val encoder = PacketCodec()
    private var seq = 0

    /** Feeds bytes from the app; returns everything the headset sends back. */
    fun receive(bytes: ByteArray): ByteArray {
        if (!responding) return ByteArray(0)
        var out = ByteArray(0)
        val dataPackets =
            decoder
                .decode(bytes)
                .mapNotNull { (it as? DecodeResult.Decoded)?.packet }
                .filter { it.type != PacketType.ACK }
        for (packet in dataPackets) {
            out += encoder.encode(Packet(PacketType.ACK, 1 - packet.seq, ByteArray(0)))
            reply(packet.payload)?.let { out += send(it) }
        }
        return out
    }

    /** The physical NC button: switches to ANC and notifies, as in nc-button.txt. */
    fun pressNcButton(): ByteArray {
        noise = noise.copy(enabled = true, ambient = false)
        return send(noisePayload(0x69))
    }

    private fun reply(p: ByteArray): ByteArray? {
        val id = p[0].toInt() and 0xff
        return when (id) {
            0x00 -> hex("0100030020020000")
            0x04 ->
                when (p[1].toInt()) {
                    0x01 -> info(0x01, "ULT WEAR")
                    0x02 -> info(0x02, "2.1.0")
                    else -> null
                }
            0x22 -> bytes(0x23, 0x00, battery, 0x00)
            0x50 -> hex("510306150a0c000010001100120013001400150016001700a000a100a200")
            0x56 -> eqPayload(0x57)
            0x5a -> hex("5b03061000010101900103e80109c401189c013e80")
            0x66 -> noisePayload(0x67)
            0x68 -> setNoise(p)
            0x58 -> setEq(p)
            else -> null
        }
    }

    private fun setNoise(p: ByteArray): ByteArray? {
        val final = p[2].toInt() == 1
        noise = NoiseControl(p[3].toInt() == 1, p[4].toInt() == 1, p[6].toInt())
        return if (final) noisePayload(0x69) else null
    }

    private fun setEq(p: ByteArray): ByteArray {
        if (p.size > 5) eqValues = p.drop(5).map { it.toInt() and 0xff } else eqPresetId = p[2].toInt() and 0xff
        return eqPayload(0x59)
    }

    private fun send(payload: ByteArray): ByteArray {
        val sent = seq
        seq = 1 - seq
        return encoder.encode(Packet(PacketType.DATA, sent, payload))
    }

    private fun noisePayload(id: Int) =
        bytes(id, 0x17, 1, if (noise.enabled) 1 else 0, if (noise.ambient) 1 else 0, 1, noise.ambientLevel)

    private fun eqPayload(id: Int) =
        bytes(id, 0x03, eqPresetId, 0x02, eqValues.size) + eqValues.map { it.toByte() }.toByteArray()

    private fun info(
        kind: Int,
        text: String,
    ) = bytes(0x05, kind, text.length) + text.encodeToByteArray()

    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
