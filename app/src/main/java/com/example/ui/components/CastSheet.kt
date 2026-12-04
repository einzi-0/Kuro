package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Airplay
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CastDevice
import com.example.data.model.CastProtocol
import com.example.viewmodel.KuroViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastDeviceModalSheet(
    viewModel: KuroViewModel,
    onDismiss: () -> Unit
) {
    val devices by viewModel.castManager.devices.collectAsStateWithLifecycle()
    val isScanning by viewModel.castManager.isScanning.collectAsStateWithLifecycle()
    val activeDevice by viewModel.castManager.activeCastDevice.collectAsStateWithLifecycle()
    val statusMsg by viewModel.castManager.castStatusMessage.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.startCastScan()
    }

    ModalBottomSheet(
        onDismissRequest = {
            viewModel.castManager.stopScan()
            onDismiss()
        },
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Cast & Low-Latency Relay", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Chromecast • DLNA / UPnP • AirPlay • VPS JWT",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isScanning) {
                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                } else {
                    IconButton(
                        onClick = { viewModel.startCastScan() },
                        modifier = Modifier.testTag("cast_rescan_button")
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Rescan devices")
                    }
                }
            }

            if (activeDevice != null) {
                GlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    borderColor = MaterialTheme.colorScheme.secondary,
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.CastConnected,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(activeDevice!!.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    activeDevice!!.protocol.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.castManager.disconnectCast() },
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text("Stop")
                        }
                    }
                }
            }

            if (statusMsg != null) {
                Text(
                    text = statusMsg!!,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (devices.isEmpty() && !isScanning) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "No Chromecast, DLNA, or AirPlay devices detected on this Wi-Fi network yet. You can also configure a VPS Cast Relay URL in Settings for JWT-authenticated low-latency casting.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                devices.forEach { dev: CastDevice ->
                    val icon = when (dev.protocol) {
                        CastProtocol.CHROMECAST -> Icons.Rounded.Cast
                        CastProtocol.DLNA -> Icons.Rounded.Tv
                        CastProtocol.AIRPLAY -> Icons.Rounded.Airplay
                        CastProtocol.VPS_RELAY -> Icons.Rounded.CloudQueue
                    }
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(14.dp),
                        onClick = { viewModel.castCurrentMediaTo(dev) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(dev.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = dev.subtitle.ifBlank { dev.protocol.label },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            GlassTagPill(dev.protocol.label)
                        }
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
        }
    }
}
