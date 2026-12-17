package io.github.tanvirnibir.opensound.domain

import io.github.tanvirnibir.opensound.device.DeviceError
import io.github.tanvirnibir.opensound.device.DeviceSession
import io.github.tanvirnibir.opensound.protocol.NoiseControl
import io.github.tanvirnibir.opensound.testing.FakeHeadset
import io.github.tanvirnibir.opensound.testing.FakeTransport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class HeadsetTest {
    private val fake = FakeHeadset()
    private val links = mutableListOf<FakeTransport>()

    private fun TestScope.headset(): Headset {
        val session = DeviceSession(backgroundScope) { FakeTransport(fake).also { links += it } }
        session.start()
        runCurrent()
        return Headset(session)
    }

    @Test
    fun noiseModesMapToWireAndBack() =
        runTest {
            val headset = headset()
            fake.noise = NoiseControl(enabled = true, ambient = true, ambientLevel = 7)
            assertNull(headset.setNoiseMode(NoiseMode.Ambient(7))) // sync state with the fake

            assertNull(headset.setNoiseMode(NoiseMode.Off))
            assertEquals(
                NoiseControl(enabled = false, ambient = true, ambientLevel = 7),
                fake.noise,
                "nc-off keeps mode+level",
            )
            assertEquals(NoiseMode.Off, headset.state.value.noiseMode)

            assertNull(headset.setNoiseMode(NoiseMode.Anc))
            assertEquals(NoiseControl(enabled = true, ambient = false, ambientLevel = 7), fake.noise)
            assertEquals(NoiseMode.Anc, headset.state.value.noiseMode)

            assertNull(headset.setNoiseMode(NoiseMode.Ambient(20)))
            assertEquals(
                NoiseControl(enabled = true, ambient = true, ambientLevel = 20),
                fake.noise,
                "level on the wire",
            )
            assertEquals(NoiseMode.Ambient(20), headset.state.value.noiseMode)
        }

    @Test
    fun modeIsReadOnConnectAndFromTheButton() =
        runTest {
            fake.noise = NoiseControl(enabled = false, ambient = true, ambientLevel = 3)
            val headset = headset()
            assertEquals(NoiseMode.Off, headset.state.value.noiseMode)
            links.last().push(fake.pressNcButton())
            runCurrent()
            assertEquals(NoiseMode.Anc, headset.state.value.noiseMode)
        }

    @Test
    fun profileComesFromModel() =
        runTest {
            assertEquals(DeviceProfile.ULT900N, headset().state.value.profile)
            assertNull(DeviceProfile.forModel("WH-1000XM5"))
        }

    @Test
    fun valuesOutsideTheProfileAreRejected() =
        runTest {
            val headset = headset()
            assertFailsWith<IllegalArgumentException> { headset.setNoiseMode(NoiseMode.Ambient(21)) }
            assertFailsWith<IllegalArgumentException> { headset.previewAmbientLevel(0) }
            assertFailsWith<IllegalArgumentException> { headset.setEqPreset(0x42) }
            assertFailsWith<IllegalArgumentException> { headset.setCustomEq(List(5) { 10 }) }
            assertFailsWith<IllegalArgumentException> { headset.setCustomEq(List(6) { 21 }) }
        }

    @Test
    fun eqPresetAndCustomReachTheHeadset() =
        runTest {
            val headset = headset()
            assertNull(headset.setEqPreset(0x15))
            assertEquals(0x15, fake.eqPresetId)
            assertNull(headset.previewAmbientLevel(5))
            val preview = byteArrayOf(0x68, 0x17, 0x00, 0x01, 0x01, 0x01, 0x05) // a = 00: not final
            assertTrue(links.last().sent.any { it.size > 9 && it.copyOfRange(7, it.size - 2).contentEquals(preview) })
            val custom = listOf(10, 12, 8, 10, 20, 0)
            assertNull(headset.setCustomEq(custom))
            assertEquals(custom, fake.eqValues[0xa0])
            runCurrent()
            assertEquals(custom, headset.state.value.eqValues, "59 reply updates state")
        }

    @Test
    fun unknownModelIsUnsupportedNotDisconnected() =
        runTest {
            val other = FakeHeadset().apply { model = "WH-1000XM5" }
            val session = DeviceSession(backgroundScope) { FakeTransport(other) }
            session.start()
            runCurrent()
            assertEquals(DeviceError.UnsupportedModel, Headset(session).setNoiseMode(NoiseMode.Anc))
        }

    @Test
    fun notConnectedBeforeStart() =
        runTest {
            val headset = Headset(DeviceSession(backgroundScope) { FakeTransport(fake) })
            assertEquals(DeviceError.NotConnected, headset.setNoiseMode(NoiseMode.Anc))
        }
}
