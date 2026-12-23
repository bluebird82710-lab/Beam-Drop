package com.example.ui.screens

import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ads.AdPlacement
import com.example.transfer.TransferProtocol
import com.example.ui.IncomingOfferPrompt
import com.example.ui.components.E2eeShieldBadge
import com.example.ui.components.SponsoredBannerCard
import com.example.ui.theme.LocalBeamDropColors
import com.example.util.FileCategorizer

@Composable
fun ReceiveScreen(
    deviceName: String,
    localIp: String,
    pairingPin: String,
    fingerprint: String,
    qrBitmap: Bitmap?,
    isReceiverActive: Boolean,
    receiverStatus: String,
    incomingPrompt: IncomingOfferPrompt?,
    onToggleReceiver: () -> Unit,
    onRefreshQr: () -> Unit,
    onOpenQrScanner: () -> Unit,
    onRespondOffer: (Boolean) -> Unit,
    onAdClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBeamDropColors.current
    val statusDotColor by animateColorAsState(
        targetValue = if (isReceiverActive) semantic.verified else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "receiver_dot"
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Live Receiver Status Card
            item(key = "receiver_status") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (isReceiverActive) semantic.verified.copy(alpha = 0.5f) else semantic.subtleBorder
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isReceiverActive) semantic.verifiedContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(statusDotColor)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (isReceiverActive) "Ready to Receive" else "Receiver Standby",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = receiverStatus,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onToggleReceiver,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("toggle_receive_button"),
                                colors = if (isReceiverActive) {
                                    ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.errorContainer,
                                        contentColor = MaterialTheme.colorScheme.error
                                    )
                                } else {
                                    ButtonDefaults.buttonColors()
                                },
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Icon(
                                    imageVector = if (isReceiverActive) Icons.Rounded.Stop else Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isReceiverActive) "Stop Listening" else "Start Receiving")
                            }
                            OutlinedButton(
                                onClick = onOpenQrScanner,
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("receive_scan_qr_button"),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Icon(Icons.Outlined.QrCodeScanner, contentDescription = "Scan peer QR", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            // 2. Monetization Ad Placement #3 — Receive Section Open
            item(key = "receive_ad") {
                SponsoredBannerCard(
                    placement = AdPlacement.RECEIVE_OPEN,
                    onActionClick = onAdClick
                )
            }

            // 3. Zero-Config QR Pairing Card
            item(key = "qr_card") {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_pairing_card"),
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, semantic.subtleBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            E2eeShieldBadge(text = "ZERO-CONFIG QR")
                            IconButton(
                                onClick = onRefreshQr,
                                modifier = Modifier.testTag("refresh_qr_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Refresh QR code"
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = deviceName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Scan from another BeamDrop device to pair & transfer automatically",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )

                        Spacer(modifier = Modifier.height(18.dp))

                        // Crisp white frame for reliable high-contrast scanning in both light & dark modes
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = Color.White,
                            shadowElevation = 4.dp
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(236.dp)
                                    .padding(12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (qrBitmap != null) {
                                    Image(
                                        bitmap = qrBitmap.asImageBitmap(),
                                        contentDescription = stringResource(id = R.string.cd_pairing_qr),
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    CircularProgressIndicator()
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            InfoChipBox(
                                label = "LOCAL IP:PORT",
                                value = "$localIp:${TransferProtocol.DEFAULT_PORT}",
                                modifier = Modifier.weight(1.35f)
                            )
                            InfoChipBox(
                                label = "PAIR PIN",
                                value = pairingPin,
                                modifier = Modifier.weight(0.75f)
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Security,
                                    contentDescription = null,
                                    tint = semantic.verified,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "ECDH Key: $fingerprint",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // 4. Visual security explainer banner
            item(key = "security_banner") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(120.dp)
                        .clip(MaterialTheme.shapes.large)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_qr_shield),
                        contentDescription = stringResource(id = R.string.cd_qr_shield),
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xB80B1016))
                            .padding(16.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    tint = Color(0xFF2EE59D),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Auto-Sorted & Verified",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color.White
                                )
                            }
                            Text(
                                text = "Every chunk is decrypted with AES-256-GCM, SHA-256 verified, and sorted straight into Photos, Videos, Audio, Docs, Apps, or Archives.",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFFC9D6E4)
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (incomingPrompt != null) {
        AlertDialog(
            onDismissRequest = { onRespondOffer(false) },
            icon = {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = semantic.verified
                )
            },
            title = { Text("Incoming Encrypted File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${incomingPrompt.peerName} wants to send:",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = incomingPrompt.fileName,
                                style = MaterialTheme.typography.titleSmall
                            )
                            Text(
                                text = FileCategorizer.formatBytes(incomingPrompt.sizeBytes),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Text(
                        text = "SAS Verification Code: ${incomingPrompt.sasCode}",
                        style = MaterialTheme.typography.labelLarge,
                        color = semantic.verified
                    )
                    Text(
                        text = "Fingerprint: ${incomingPrompt.fingerprint}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = { onRespondOffer(true) },
                    modifier = Modifier.testTag("accept_incoming_button")
                ) {
                    Text("Accept")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { onRespondOffer(false) },
                    modifier = Modifier.testTag("decline_incoming_button")
                ) {
                    Text("Decline")
                }
            }
        )
    }
}

@Composable
private fun InfoChipBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1
            )
        }
    }
}
