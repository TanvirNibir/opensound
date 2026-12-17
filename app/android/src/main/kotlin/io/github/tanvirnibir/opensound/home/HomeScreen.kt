package io.github.tanvirnibir.opensound.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.tanvirnibir.opensound.device.ConnectionState
import io.github.tanvirnibir.opensound.device.DeviceError
import io.github.tanvirnibir.opensound.device.DeviceState
import io.github.tanvirnibir.opensound.domain.NoiseMode
import io.github.tanvirnibir.opensound.domain.noiseMode
import io.github.tanvirnibir.opensound.domain.profile
import kotlin.math.roundToInt

private val screen = Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp)

/** First run: ask for the Bluetooth permission, then pick one of the [paired] (name, address) devices. */
@Composable
fun DevicePicker(
    granted: Boolean,
    paired: List<Pair<String, String>>,
    onAllow: () -> Unit,
    onPick: (address: String) -> Unit,
) {
    Column(screen.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Choose your headphones", style = MaterialTheme.typography.headlineSmall)
        when {
            !granted -> Button(onClick = onAllow) { Text("Allow nearby devices") }
            paired.isEmpty() -> Text("No paired devices. Pair your headphones in Bluetooth settings first.")
            else ->
                paired.forEach { (name, address) ->
                    OutlinedButton(onClick = { onPick(address) }, Modifier.fillMaxWidth()) { Text(name) }
                }
        }
    }
}

/** The picked headset: header, battery, connection status, noise control. */
@Composable
fun HomeScreen(
    ui: HomeUiState,
    onIntent: (HomeIntent) -> Unit,
) {
    val device = ui.device ?: return
    Column(screen, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(device.model ?: "Headphones", style = MaterialTheme.typography.headlineSmall)
        device.battery?.let { Text("Battery $it%") }
        val status = status(device)
        if (status != null) {
            Text(status)
        } else {
            NoiseControls(device, onIntent)
        }
        ui.error?.let {
            Text(it.message(), color = MaterialTheme.colorScheme.error)
            Button(onClick = { onIntent(HomeIntent.Retry) }) { Text("Retry") }
        }
        TextButton(onClick = { onIntent(HomeIntent.Forget) }) { Text("Change headphones") }
    }
}

@Composable
private fun NoiseControls(
    device: DeviceState,
    onIntent: (HomeIntent) -> Unit,
) {
    val profile = device.profile ?: return
    val mode = device.noiseMode
    val ambientLevel = (mode as? NoiseMode.Ambient)?.level ?: device.noise?.ambientLevel ?: profile.ambientLevels.last
    val choices =
        buildList {
            if (profile.hasAnc) add("Noise cancel" to NoiseMode.Anc)
            add("Ambient" to NoiseMode.Ambient(ambientLevel))
            add("Off" to NoiseMode.Off)
        }
    // developer.android.com/reference/kotlin/androidx/compose/material3/package-summary#SingleChoiceSegmentedButtonRow
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        choices.forEachIndexed { i, (label, choice) ->
            SegmentedButton(
                selected = mode != null && mode::class == choice::class,
                onClick = { onIntent(HomeIntent.SetNoiseMode(choice)) },
                shape = SegmentedButtonDefaults.itemShape(i, choices.size),
            ) { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
    if (mode !is NoiseMode.Ambient) return
    var dragged by remember { mutableStateOf<Int?>(null) }
    val levels = profile.ambientLevels
    // SliderState overload: the value/onValueChange one is deprecated in material3 1.5 (javap of 1.5.0 SliderKt).
    val slider =
        remember(levels) {
            SliderState(
                ambientLevel.toFloat(),
                levels.last - levels.first - 1,
                levels.first.toFloat()..levels.last.toFloat(),
            )
        }
    // Follow level changes from elsewhere (e.g. Sony's app), unless the user is dragging.
    LaunchedEffect(ambientLevel) { if (dragged == null) slider.value = ambientLevel.toFloat() }
    val shown = dragged ?: ambientLevel
    Text("Ambient sound level $shown")
    Slider(
        state = slider,
        onValueChange = {
            slider.value = it
            val level = it.roundToInt()
            if (level != dragged) onIntent(HomeIntent.PreviewAmbient(level))
            dragged = level
        },
        onValueChangeFinished = {
            dragged?.let { onIntent(HomeIntent.SetNoiseMode(NoiseMode.Ambient(it))) }
            dragged = null
        },
        modifier =
            Modifier.semantics {
                contentDescription = "Ambient sound level"
                stateDescription = "$shown of ${levels.last}"
            },
    )
}

/** Why the controls aren't shown, or null when they can be. */
internal fun status(device: DeviceState): String? =
    when {
        device.connection == ConnectionState.DISCONNECTED && device.lastError != null ->
            "Can't reach your headphones. Retrying…"
        device.connection != ConnectionState.CONNECTED || device.model == null -> "Connecting…"
        device.profile == null -> "${device.model} isn't supported yet."
        device.noise == null -> "Connecting…"
        else -> null
    }

private fun DeviceError.message() =
    when (this) {
        DeviceError.NotConnected -> "Not connected."
        DeviceError.NoAck -> "Your headphones didn't answer."
        DeviceError.LinkLost -> "Connection lost."
        DeviceError.NotReady -> "Still connecting."
        DeviceError.UnsupportedModel -> "This model isn't supported yet."
    }
