package io.github.tanvirnibir.opensound

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import io.github.tanvirnibir.opensound.debug.DebugScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // shortcut: the debug screen is the whole app until the real home screen (Step 6).
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { DebugScreen() } } }
    }
}
