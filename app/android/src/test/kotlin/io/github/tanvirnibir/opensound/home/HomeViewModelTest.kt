package io.github.tanvirnibir.opensound.home

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.tanvirnibir.opensound.device.ConnectionState
import io.github.tanvirnibir.opensound.domain.NoiseMode
import io.github.tanvirnibir.opensound.domain.noiseMode
import io.github.tanvirnibir.opensound.protocol.NoiseControl
import io.github.tanvirnibir.opensound.testing.FakeHeadset
import io.github.tanvirnibir.opensound.testing.FakeTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds

private const val CONNECT_FRAMES = 20

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val fake = FakeHeadset()
    private val links = mutableListOf<Pair<String, FakeTransport>>()
    private val saved = mutableListOf<String?>()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val store = ViewModelStore()

    private fun viewModel(savedAddress: String? = null): HomeViewModel {
        val factory =
            viewModelFactory {
                initializer {
                    HomeViewModel(savedAddress, { saved += it }) { address ->
                        FakeTransport(fake).also { links += address to it }
                    }
                }
            }
        return ViewModelProvider.create(store, factory)[HomeViewModel::class]
    }

    // runTest ends by running the scheduler until idle; a live session never is, so clear the ViewModel first.
    private fun vmTest(body: suspend TestScope.() -> Unit) =
        runTest {
            try {
                body()
            } finally {
                store.clear()
            }
        }

    @Test
    fun firstRunPicksAndRemembersADevice() =
        vmTest {
            val vm = viewModel()
            runCurrent()
            assertNull(vm.state.value.device, "nothing picked: the picker shows")

            vm.onIntent(HomeIntent.Pick("AA"))
            runCurrent()
            assertEquals(listOf<String?>("AA"), saved)
            assertEquals("AA", links.single().first)
            val device = vm.state.value.device!!
            assertEquals(ConnectionState.CONNECTED, device.connection)
            assertEquals("ULT WEAR", device.model)
            assertEquals(90, device.battery)
        }

    @Test
    fun savedDeviceReconnectsOnStart() =
        vmTest {
            val vm = viewModel(savedAddress = "BB")
            runCurrent()
            assertEquals("BB", links.single().first)
            assertEquals(
                ConnectionState.CONNECTED,
                vm.state.value.device
                    ?.connection,
            )
            assertTrue(saved.isEmpty(), "nothing new to save")
        }

    @Test
    fun physicalNcButtonUpdatesTheState() =
        vmTest {
            val vm = viewModel("AA")
            runCurrent()
            assertEquals(
                NoiseMode.Ambient(20),
                vm.state.value.device
                    ?.noiseMode,
            )

            links.single().second.push(fake.pressNcButton())
            runCurrent()
            assertEquals(
                NoiseMode.Anc,
                vm.state.value.device
                    ?.noiseMode,
            )
        }

    @Test
    fun noiseModeReachesTheHeadset() =
        vmTest {
            val vm = viewModel("AA")
            runCurrent()
            vm.onIntent(HomeIntent.SetNoiseMode(NoiseMode.Off))
            runCurrent()
            assertEquals(NoiseControl(enabled = false, ambient = true, ambientLevel = 20), fake.noise)
            assertEquals(
                NoiseMode.Off,
                vm.state.value.device
                    ?.noiseMode,
            )
            assertNull(vm.state.value.error)
        }

    @Test
    fun sliderDragSendsOnlyTheNewestLevel() =
        vmTest {
            val vm = viewModel("AA")
            runCurrent()
            val before =
                links
                    .single()
                    .second.sent.size
            (19 downTo 5).forEach { vm.onIntent(HomeIntent.PreviewAmbient(it)) } // a fast drag, faster than the ACKs
            vm.onIntent(HomeIntent.SetNoiseMode(NoiseMode.Ambient(5)))
            advanceTimeBy(1.seconds) // well inside the ACK timeout: no retries
            runCurrent()
            assertEquals(NoiseControl(enabled = true, ambient = true, ambientLevel = 5), fake.noise)
            assertEquals(
                NoiseMode.Ambient(5),
                vm.state.value.device
                    ?.noiseMode,
            )
            assertTrue(
                links
                    .single()
                    .second.sent.size - before < 5,
                "stale slider levels were dropped",
            )
        }

    @Test
    fun noAckShowsAnError() =
        vmTest {
            val vm = viewModel("AA")
            runCurrent()
            fake.responding = false
            vm.onIntent(HomeIntent.SetNoiseMode(NoiseMode.Anc))
            advanceTimeBy(5.seconds) // 1 s ACK timeout × 3 tries; not idle: the session keeps reconnecting
            runCurrent()
            assertTrue(vm.state.value.error != null, "error shown")

            fake.responding = true
            advanceTimeBy(35.seconds) // longest reconnect backoff is 30 s
            runCurrent()
            assertEquals(
                ConnectionState.CONNECTED,
                vm.state.value.device
                    ?.connection,
            )
            vm.onIntent(HomeIntent.Retry)
            runCurrent()
            assertNull(vm.state.value.error, "retry succeeded")
            assertEquals(
                NoiseMode.Anc,
                vm.state.value.device
                    ?.noiseMode,
            )
        }

    @Test
    fun aChangeQueuedForOldHeadphonesNeverReachesNewOnes() =
        vmTest {
            val vm = viewModel("AA")
            runCurrent()
            vm.onIntent(HomeIntent.SetNoiseMode(NoiseMode.Off))
            vm.onIntent(HomeIntent.Pick("BB")) // before the worker picks the change up
            runCurrent()
            val (address, link) = links.last()
            assertEquals("BB", address)
            assertEquals(NoiseControl(enabled = true, ambient = true, ambientLevel = 20), fake.noise, "not turned off")
            assertTrue(link.sent.size <= CONNECT_FRAMES, "only the connect queries went to BB")
            assertNull(vm.state.value.error)
        }

    @Test
    fun forgetDisconnectsAndReturnsToThePicker() =
        vmTest {
            val vm = viewModel("AA")
            runCurrent()
            vm.onIntent(HomeIntent.Forget)
            runCurrent()
            assertNull(vm.state.value.device)
            assertEquals(listOf<String?>(null), saved)
            assertTrue(links.single().second.closed)
        }
}
