package com.nanovnape.companion

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nanovnape.companion.export.SafTouchstoneExporter
import com.nanovnape.companion.serial.AndroidUsbSerialPortProvider
import com.nanovnape.companion.serial.UsbPermissionCoordinator
import com.nanovnape.companion.ui.MirrorViewport
import com.nanovnape.companion.ui.NanoVnaSessionController
import com.nanovnape.companion.ui.ZoomMode

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    val provider = remember { AndroidUsbSerialPortProvider(applicationContext) }
                    val controller = remember { NanoVnaSessionController(applicationContext, provider) }
                    val permissionCoordinator = remember {
                        UsbPermissionCoordinator(
                            context = applicationContext,
                            onPermissionResult = controller::onUsbPermissionResult,
                            onDeviceDetached = { controller.onUsbDetached() }
                        )
                    }

                    val exportS1pLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.CreateDocument("text/plain")
                    ) { uri ->
                        if (uri != null) {
                            val sweep = controller.latestSweepData
                            if (sweep == null) {
                                Toast.makeText(applicationContext, "No live sweep captured yet", Toast.LENGTH_SHORT).show()
                            } else {
                                controller.exportPendingTouchstone(uri, sweep).onFailure {
                                    Toast.makeText(
                                        applicationContext,
                                        it.message ?: "S1P export failed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }

                    val exportS2pLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.CreateDocument("text/plain")
                    ) { uri ->
                        if (uri != null) {
                            val sweep = controller.latestSweepData
                            if (sweep == null) {
                                Toast.makeText(applicationContext, "No live sweep captured yet", Toast.LENGTH_SHORT).show()
                            } else {
                                controller.exportPendingTouchstone(uri, sweep).onFailure {
                                    Toast.makeText(
                                        applicationContext,
                                        it.message ?: "S2P export failed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }

                    DisposableEffect(permissionCoordinator) {
                        permissionCoordinator.register()
                        controller.refreshDevices(includeAllPorts = false)
                        onDispose {
                            controller.disconnect()
                            permissionCoordinator.unregister()
                        }
                    }

                    val uiState by controller.uiState.collectAsState()

                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("${uiState.connectionState.name} — ${uiState.statusMessage}")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { controller.connectSelected() }) { Text("Connect") }
                            OutlinedButton(onClick = { controller.disconnect() }) { Text("Disconnect") }
                            OutlinedButton(onClick = {
                                controller.exportPng().onFailure {
                                    Toast.makeText(
                                        applicationContext,
                                        it.message ?: "Export failed",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }) { Text("PNG") }
                            OutlinedButton(onClick = {
                                controller.beginTouchstoneExport(twoPort = false)
                                exportS1pLauncher.launch(
                                    SafTouchstoneExporter.suggestedFileName(twoPort = false)
                                )
                            }) { Text("S1P") }
                            OutlinedButton(onClick = {
                                controller.beginTouchstoneExport(twoPort = true)
                                exportS2pLauncher.launch(
                                    SafTouchstoneExporter.suggestedFileName(twoPort = true)
                                )
                            }) { Text("S2P") }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("Live")
                                Switch(
                                    checked = uiState.liveRefresh,
                                    onCheckedChange = controller::toggleLiveRefresh
                                )
                                Text("Touch")
                                Switch(
                                    checked = uiState.touchEnabled,
                                    onCheckedChange = controller::setTouchEnabled
                                )
                            }
                            Text("(${uiState.hoverX}, ${uiState.hoverY})")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ZoomMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = uiState.zoomMode == mode,
                                    onClick = { controller.setZoomMode(mode) },
                                    label = { Text(mode.label) }
                                )
                            }
                        }
                        MirrorViewport(
                            bitmap = controller.framebufferBitmap,
                            zoomMode = uiState.zoomMode,
                            touchEnabled = uiState.touchEnabled,
                            onPress = controller::onTouchPress,
                            onDrag = controller::onTouchDrag,
                            onRelease = controller::onTouchRelease,
                            onHoverCoord = controller::updateHover,
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                        LazyColumn(modifier = Modifier.height(96.dp).fillMaxWidth()) {
                            items(uiState.logs.takeLast(25)) { line ->
                                Text(line, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}