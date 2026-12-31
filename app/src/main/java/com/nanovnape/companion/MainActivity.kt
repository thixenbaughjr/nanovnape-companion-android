package com.nanovnape.companion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nanovnape.companion.serial.ConnectionState

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    var state by remember { mutableStateOf(ConnectionState.NOT_CONNECTED) }
                    var zoomLabel by remember { mutableStateOf("Fit") }

                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("NanoVNApe Companion — ${state.name}")
                        Text("Upstream: NanoVNApe Companion V0.7 by TheSmokinApe")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { state = ConnectionState.OPENING }) { Text("Connect") }
                            Button(onClick = { state = ConnectionState.NOT_CONNECTED }) { Text("Disconnect") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("1×", "1.5×", "2×", "Fit").forEach { mode ->
                                Button(onClick = { zoomLabel = mode }) { Text(mode) }
                            }
                        }
                        Text("Viewport zoom: $zoomLabel")
                    }
                }
            }
        }
    }
}
