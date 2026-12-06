package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Airplay
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.CastConnected
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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

@Composable
fun CastDeviceModalSheet(
    viewModel: KuroViewModel,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val devices by viewModel.castManager.devices.collectAsStateWithLifecycle()
    val isScanning by viewModel.castManager.isScanning.collectAsStateWithLifecycle()
    val activeDevice by viewModel.castManager.activeCastDevice.collectAsStateWithLifecycle()
    val statusMsg by viewModel.castManager.castStatusMessage.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.startCastScan()
    }

    KuroBottomSheet(
        visible = true,
        onDismiss = {
            viewModel.castManager.stopScan()
            onDismiss()
        },
        title = "Cast & Low-Latency Relay"
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Chromecast • DLNA / UPnP • AirPlay • VPS JWT",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (isScanning) {
                    KuroLottieAccent(visual = KuroLottieVisual.SCAN_RADAR, size = 32.dp, tint = scheme.primary)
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
                KuroSurfaceCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = scheme.primaryContainer.copy(alpha = 0.45f),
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
                                tint = scheme.primary
                            )
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text(activeDevice!!.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    activeDevice!!.protocol.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = scheme.primary
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.castManager.disconnectCast() },
                            shape = RoundedCornerShape(14.dp)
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
                    color = scheme.primary
                )
            }

            if (devices.isEmpty() && !isScanning) {
                KuroEmptyState(
                    title = "No Cast Receivers Found",
                    body = "Make sure your TV or receiver is on the same Wi-Fi network, or configure a VPS Cast Relay URL in Kuro Studio.",
                    lottie = KuroLottieVisual.SCAN_RADAR,
                    fallbackIcon = Icons.Rounded.Cast
                )
            } else {
                devices.forEach { dev: CastDevice ->
                    val icon = when (dev.protocol) {
                        CastProtocol.CHROMECAST -> Icons.Rounded.Cast
                        CastProtocol.DLNA -> Icons.Rounded.Tv
                        CastProtocol.AIRPLAY -> Icons.Rounded.Airplay
                        CastProtocol.VPS_RELAY -> Icons.Rounded.CloudQueue
                    }
                    KuroSurfaceCard(
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = scheme.surfaceContainerLow,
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
                                Icon(icon, contentDescription = null, tint = scheme.primary)
                                Spacer(Modifier.width(12.dp))
                                Column {
                                    Text(dev.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = dev.subtitle.ifBlank { dev.protocol.label },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                            }
                            KuroBadge(dev.protocol.label)
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
