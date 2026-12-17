package io.github.tanvirnibir.opensound.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import io.github.tanvirnibir.opensound.device.DeviceError
import io.github.tanvirnibir.opensound.device.DeviceSession
import io.github.tanvirnibir.opensound.device.DeviceState
import io.github.tanvirnibir.opensound.domain.Headset
import io.github.tanvirnibir.opensound.domain.NoiseMode
import io.github.tanvirnibir.opensound.transport.Transport
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** What the home screen shows. [device] is null until a headset is picked. */
data class HomeUiState(
    val device: DeviceState? = null,
    /** Why the last noise change failed; [HomeIntent.Retry] sends it again. */
    val error: DeviceError? = null,
)

/** What the user can do on the home screen. */
sealed interface HomeIntent {
    /** Remember [address] and connect to it. */
    data class Pick(
        val address: String,
    ) : HomeIntent

    /** Disconnect and forget the headset: back to the picker. */
    data object Forget : HomeIntent

    data class SetNoiseMode(
        val mode: NoiseMode,
    ) : HomeIntent

    /** While the ambient slider moves; the release sends [SetNoiseMode]. */
    data class PreviewAmbient(
        val level: Int,
    ) : HomeIntent

    /** Send the change that failed again. */
    data object Retry : HomeIntent
}

/**
 * Reduces [HomeIntent]s to [HomeUiState]. [savedAddress] is the last picked headset (reconnected on start),
 * [save] remembers a pick (null = forget), [open] makes the link to an address.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    savedAddress: String?,
    private val save: (String?) -> Unit,
    private val open: (address: String) -> Transport,
) : ViewModel() {
    private var session: DeviceSession? = null
    private val headset = MutableStateFlow<Headset?>(null)
    private val error = MutableStateFlow<DeviceError?>(null)
    private var failed: HomeIntent? = null

    // A noise change bound to the headset it was meant for, so a switch of headphones can't redirect it.
    private class NoiseRequest(
        val target: Headset,
        val intent: HomeIntent,
    )

    // Only the newest noise change matters: a slider drag must not queue twenty sends behind a slow ACK.
    private val noiseRequests = Channel<NoiseRequest>(Channel.CONFLATED)

    val state: StateFlow<HomeUiState> =
        headset
            .flatMapLatest { it?.state ?: flowOf(null) }
            .combine(error) { device, error -> HomeUiState(device, error) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    init {
        savedAddress?.let(::connect)
        viewModelScope.launch {
            for (request in noiseRequests) {
                val result =
                    when (val intent = request.intent) {
                        is HomeIntent.SetNoiseMode -> request.target.setNoiseMode(intent.mode)
                        is HomeIntent.PreviewAmbient -> request.target.previewAmbientLevel(intent.level)
                        else -> null
                    }
                if (request.target !== headset.value) continue // the user switched headphones meanwhile
                error.value = result
                failed = request.intent.takeIf { result != null }
            }
        }
    }

    fun onIntent(intent: HomeIntent) {
        when (intent) {
            is HomeIntent.Pick -> {
                save(intent.address)
                connect(intent.address)
            }
            HomeIntent.Forget -> {
                save(null)
                disconnect()
            }
            is HomeIntent.SetNoiseMode, is HomeIntent.PreviewAmbient ->
                headset.value?.let { noiseRequests.trySend(NoiseRequest(it, intent)) }
            HomeIntent.Retry -> failed?.let(::onIntent)
        }
    }

    private fun connect(address: String) {
        disconnect()
        val opened = DeviceSession(viewModelScope) { open(address) }.also { it.start() }
        session = opened
        headset.value = Headset(opened)
    }

    private fun disconnect() {
        session?.close()
        session = null
        headset.value = null
        error.value = null
        failed = null
    }

    override fun onCleared() = disconnect()
}
