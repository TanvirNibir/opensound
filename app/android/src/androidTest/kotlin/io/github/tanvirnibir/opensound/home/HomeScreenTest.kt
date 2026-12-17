package io.github.tanvirnibir.opensound.home

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.tanvirnibir.opensound.device.ConnectionState
import io.github.tanvirnibir.opensound.device.DeviceError
import io.github.tanvirnibir.opensound.device.DeviceState
import io.github.tanvirnibir.opensound.domain.NoiseMode
import io.github.tanvirnibir.opensound.protocol.NoiseControl
import io.github.tanvirnibir.opensound.transport.TransportError
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HomeScreenTest {
    @get:Rule
    val compose = createComposeRule()

    // What FakeHeadset reports after the connect queries.
    private val connected =
        DeviceState(
            connection = ConnectionState.CONNECTED,
            model = "ULT WEAR",
            battery = 84,
            noise = NoiseControl(enabled = true, ambient = false, ambientLevel = 20),
        )

    @Test
    fun pickerAsksForPermissionFirst() {
        var allowed = false
        compose.setContent { DevicePicker(granted = false, paired = emptyList(), onAllow = { allowed = true }) {} }
        compose.onNodeWithText("Allow nearby devices").performClick()
        assertEquals(true, allowed)
    }

    @Test
    fun pickerListsPairedDevices() {
        var picked: String? = null
        compose.setContent {
            DevicePicker(granted = true, paired = listOf("WH-ULT900N" to "AA:BB"), onAllow = {}) { picked = it }
        }
        compose.onNodeWithText("WH-ULT900N").performClick()
        assertEquals("AA:BB", picked)
    }

    @Test
    fun connectedShowsHeaderBatteryAndMode() {
        var sent: HomeIntent? = null
        compose.setContent { HomeScreen(HomeUiState(connected)) { sent = it } }
        compose.onNodeWithText("ULT WEAR").assertExists()
        compose.onNodeWithText("Battery 84%").assertExists()
        compose.onNodeWithText("Noise cancel").assertIsSelected()
        compose.onNodeWithText("Off").performClick()
        assertEquals(HomeIntent.SetNoiseMode(NoiseMode.Off), sent)
    }

    @Test
    fun ambientSliderIsLabelledForTalkBack() {
        val ambient = connected.copy(noise = NoiseControl(enabled = true, ambient = true, ambientLevel = 7))
        compose.setContent { HomeScreen(HomeUiState(ambient)) {} }
        compose
            .onNodeWithContentDescription("Ambient sound level")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "7 of 20"))
    }

    @Test
    fun lostLinkAndFailedCommandAreShown() {
        val lost = DeviceState(connection = ConnectionState.DISCONNECTED, lastError = TransportError.CONNECT_FAILED)
        var sent: HomeIntent? = null
        compose.setContent { HomeScreen(HomeUiState(lost, DeviceError.NoAck)) { sent = it } }
        compose.onNodeWithText("Can't reach your headphones. Retrying…").assertExists()
        compose.onNodeWithText("Your headphones didn't answer.").assertExists()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(HomeIntent.Retry, sent)
        compose.onNodeWithText("Noise cancel").assertDoesNotExist()
    }
}
