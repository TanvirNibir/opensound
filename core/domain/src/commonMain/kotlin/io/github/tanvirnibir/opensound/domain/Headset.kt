package io.github.tanvirnibir.opensound.domain

import io.github.tanvirnibir.opensound.device.ConnectionState
import io.github.tanvirnibir.opensound.device.DeviceError
import io.github.tanvirnibir.opensound.device.DeviceSession
import io.github.tanvirnibir.opensound.device.DeviceState
import io.github.tanvirnibir.opensound.protocol.Command
import io.github.tanvirnibir.opensound.protocol.NoiseControl
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What the app can do with a headset. Commands are checked against the model's [DeviceProfile]:
 * a value the profile doesn't allow is a programming error (the UI only offers what it supports).
 */
class Headset(
    private val session: DeviceSession,
) {
    /** The headset as last reported; see [noiseMode] and [profile] for the domain view. */
    val state: StateFlow<DeviceState> get() = session.state

    // One noise change at a time, so each is built from the state its predecessor's ACK left behind.
    private val noiseLock = Mutex()

    /** Switches noise mode. Returns null once the headset ACKs it, else why it failed. */
    suspend fun setNoiseMode(mode: NoiseMode): DeviceError? = noiseLock.withLock { sendNoiseMode(mode) }

    private suspend fun sendNoiseMode(mode: NoiseMode): DeviceError? {
        val current = state.value
        val profile = current.profile ?: return current.noProfileError()
        if (mode is NoiseMode.Ambient) require(mode.level in profile.ambientLevels) { "ambient level ${mode.level}" }
        if (mode == NoiseMode.Anc) require(profile.hasAnc) { "${profile.model} has no ANC" }
        val noise = current.noise ?: return DeviceError.NotReady // never invent noise bytes
        return session.send(Command.SetNoiseControl(mode.toNoiseControl(noise)))
    }

    /**
     * Ambient level while the user drags the slider: sent as non-final (`a = 00`), like Sony Sound Connect.
     * Finish with [setNoiseMode] so the headset stores the level.
     */
    suspend fun previewAmbientLevel(level: Int): DeviceError? = noiseLock.withLock { sendPreview(level) }

    private suspend fun sendPreview(level: Int): DeviceError? {
        val profile = state.value.profile ?: return state.value.noProfileError()
        require(level in profile.ambientLevels) { "ambient level $level" }
        return session.send(Command.SetNoiseControl(NoiseControl(true, true, level), final = false))
    }

    /** Selects EQ preset [id], one the headset listed in [DeviceState.eqPresetIds]. */
    suspend fun setEqPreset(id: Int): DeviceError? {
        val current = state.value
        if (current.profile == null) return current.noProfileError()
        if (current.eqPresetIds.isEmpty()) return DeviceError.NotReady
        require(id in current.eqPresetIds) { "preset $id not offered by the headset" }
        return session.send(Command.SetEqPreset(id))
    }

    /** Sets a custom EQ curve; the headset stores it as preset `a0` (eq-custom.txt). */
    suspend fun setCustomEq(values: List<Int>): DeviceError? {
        val profile = state.value.profile ?: return state.value.noProfileError()
        val curve = values.toList() // snapshot: the payload is built later, from the queue
        require(curve.size == profile.eqValueCount && curve.all { it in profile.eqValueRange }) { "EQ $curve" }
        return session.send(Command.SetCustomEq(curve))
    }

    private fun DeviceState.noProfileError() =
        when {
            connection != ConnectionState.CONNECTED -> DeviceError.NotConnected
            model == null -> DeviceError.NotReady // connect queries still running
            else -> DeviceError.UnsupportedModel
        }
}
