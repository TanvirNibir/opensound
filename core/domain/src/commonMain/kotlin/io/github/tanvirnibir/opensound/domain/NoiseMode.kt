package io.github.tanvirnibir.opensound.domain

import io.github.tanvirnibir.opensound.device.DeviceState
import io.github.tanvirnibir.opensound.protocol.NoiseControl

/** What the user picks; the wire form is [NoiseControl] (docs/protocol-ult900n.md#noise-control-fields). */
sealed interface NoiseMode {
    /** Noise control off. */
    data object Off : NoiseMode

    /** Active noise cancelling. */
    data object Anc : NoiseMode

    /** Ambient sound at [level], within [DeviceProfile.ambientLevels]. */
    data class Ambient(
        val level: Int,
    ) : NoiseMode
}

/** The current noise mode, or null until the headset has reported it. */
val DeviceState.noiseMode: NoiseMode?
    get() =
        noise?.let {
            when {
                !it.enabled -> NoiseMode.Off
                it.ambient -> NoiseMode.Ambient(it.ambientLevel)
                else -> NoiseMode.Anc
            }
        }

/**
 * Wire form of [mode]. Off and ANC keep the [current] ambient mode and level, as Sony Sound Connect
 * does (nc-off.txt sends `01 00 01 01 14`), so switching back restores them.
 */
internal fun NoiseMode.toNoiseControl(current: NoiseControl): NoiseControl =
    when (this) {
        NoiseMode.Off -> current.copy(enabled = false)
        NoiseMode.Anc -> current.copy(enabled = true, ambient = false)
        is NoiseMode.Ambient -> NoiseControl(enabled = true, ambient = true, ambientLevel = level)
    }
