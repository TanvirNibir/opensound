package io.github.tanvirnibir.opensound.domain

import io.github.tanvirnibir.opensound.device.DeviceState

/** What a model supports. The UI shows only these features. */
data class DeviceProfile(
    /** Model name the headset reports (`05 01`). */
    val model: String,
    /** Whether the model has active noise cancelling. */
    val hasAnc: Boolean,
    /** Ambient sound levels the headset accepts (`lvl` byte of `68`/`69`). */
    val ambientLevels: IntRange,
    /** EQ values per curve (`59` count byte); which one is Clear Bass is still open (protocol doc). */
    val eqValueCount: Int,
    /** Wire range of one EQ value; the middle is 0 dB. */
    val eqValueRange: IntRange,
    /** Whether the model has head tracking (spatial audio); none of the supported models do yet. */
    val hasHeadTracking: Boolean,
) {
    companion object {
        /** WH-ULT900N, fw 2.1.0: all values from docs/protocol-ult900n.md and docs/captures/ult900n/. */
        val ULT900N =
            DeviceProfile(
                model = "ULT WEAR",
                hasAnc = true,
                ambientLevels = 1..20,
                eqValueCount = 6,
                eqValueRange = 0..20, // 0x0a = 0; presets use 0x00 (Relaxed) to 0x14 (a2)
                hasHeadTracking = false,
            )

        private val ALL = listOf(ULT900N)

        /** The profile for [model], or null for a model we don't support yet. */
        fun forModel(model: String?): DeviceProfile? = ALL.firstOrNull { it.model == model }
    }
}

/** Profile of the connected model, or null until the model is known or if it's unsupported. */
val DeviceState.profile: DeviceProfile? get() = DeviceProfile.forModel(model)
