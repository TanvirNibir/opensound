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
    val error: DeviceError? = null,
)

/**
 * Home screen state and actions. [savedAddress] is the last picked headset (reconnected on start),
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

    // Only the newest noise change matters: a slider drag must not queue twenty sends behind a slow ACK.
    private val noiseRequests = Channel<suspend Headset.() -> DeviceError?>(Channel.CONFLATED)

    val state: StateFlow<HomeUiState> =
        headset
            .flatMapLatest { it?.state ?: flowOf(null) }
            .combine(error) { device, error -> HomeUiState(device, error) }
            .stateIn(viewModelScope, SharingStarted.Eagerly, HomeUiState())

    init {
        savedAddress?.let(::connect)
        viewModelScope.launch {
            for (request in noiseRequests) headset.value?.let { error.value = it.request() }
        }
    }

    /** Remembers [address] and connects to it. */
    fun pick(address: String) {
        save(address)
        connect(address)
    }

    /** Disconnects and forgets the headset: back to the picker. */
    fun forget() {
        save(null)
        disconnect()
    }

    fun setNoiseMode(mode: NoiseMode) {
        noiseRequests.trySend { setNoiseMode(mode) }
    }

    /** While the ambient slider moves; finish with [setNoiseMode]. */
    fun previewAmbientLevel(level: Int) {
        noiseRequests.trySend { previewAmbientLevel(level) }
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
    }

    override fun onCleared() = disconnect()
}
