package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AdsClick
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.LaptopWindows
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalBeamDropColors

/**
 * First-launch onboarding & on-demand guide clearly explaining how BeamDrop's
 * zero-cloud Wi-Fi Direct / LAN transfers, QR pairing, E2EE encryption, resume support,
 * permissions, and ad placements work.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HowItWorksSheet(
    isFirstRun: Boolean,
    onDone: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val semantic = LocalBeamDropColors.current

    ModalBottomSheet(
        onDismissRequest = onDone,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.WifiTethering,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Column {
                    Text(
                        text = if (isFirstRun) "Welcome to BeamDrop" else "How BeamDrop Works",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Direct, private local file sharing — zero cloud",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            GuideStepCard(
                step = "1",
                icon = Icons.Outlined.QrCode2,
                accent = MaterialTheme.colorScheme.primary,
                title = "Pair with Zero Configuration",
                body = "On the receiving phone, open Receive and tap Start Receiving. Scan its QR code from the sender's Transfer tab (or pick a nearby peer via Wi-Fi Direct / local LAN radar). No accounts, cables, or internet upload required."
            )

            GuideStepCard(
                step = "2",
                icon = Icons.Outlined.Lock,
                accent = semantic.verified,
                title = "End-to-End Encrypted Transfer",
                body = "Devices exchange ephemeral ECDH (P-256) keys, derive a unique session key via HKDF-SHA256, and encrypt every chunk with AES-256-GCM and a per-chunk nonce. Optional 6-digit SAS verification stops interception, and SHA-256 checks every finished file."
            )

            GuideStepCard(
                step = "3",
                icon = Icons.Outlined.Sync,
                accent = semantic.warning,
                title = "Batch, Background & Resume Support",
                body = "Queue multiple files, media items, or installed app APKs via drag-and-drop or Android's pickers. A foreground service keeps transfers alive with the screen off, and interrupted transfers resume from the last verified chunk stored in a .part file."
            )

            GuideStepCard(
                step = "4",
                icon = Icons.Outlined.FolderCopy,
                accent = MaterialTheme.colorScheme.secondary,
                title = "Auto-Sorted Local Vault",
                body = "Completed files are sanitized against unsafe paths and automatically organized into Photos, Videos, Audio, Documents, Apps & APKs, and Archives & Other inside the Vault tab. Open or share them safely via FileProvider."
            )

            GuideStepCard(
                step = "5",
                icon = Icons.Outlined.LaptopWindows,
                accent = MaterialTheme.colorScheme.primary,
                title = "Share Between Phone & Windows PCs (100 GB+)",
                body = "Open PC Web and tap Start PC Hub to share a token-locked URL with one or more Windows PCs (zero install). Stream files 100 GB+ (up to 1 TB) directly between PCs through phone RAM with zero phone storage used, auto-resume interrupted chunks, exchange quick text/links, and run a live Wi-Fi speed test."
            )

            HorizontalDivider(color = semantic.subtleBorder)

            // Permissions & privacy transparency
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, semantic.subtleBorder)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.VerifiedUser,
                            contentDescription = null,
                            tint = semantic.verified,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Privacy & Permissions",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                        )
                    }
                    Text(
                        text = "• Nearby Wi-Fi / Location (≤ Android 12): Discover nearby peers over Wi-Fi Direct.\n• Camera (optional): Scan pairing QR codes.\n• Notifications: Show live background transfer progress.\n• Zero broad storage permissions: Uses Android Photo Picker & Document Picker.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Ad disclosure
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AdsClick,
                        contentDescription = null,
                        tint = semantic.warning,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Ad Disclosure: BeamDrop stays free using Google AdMob placements on the Transfer tab, Receive tab, and after selecting an app to share. Transferred files never leave your local network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Button(
                onClick = onDone,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("how_it_works_done_button"),
                shape = MaterialTheme.shapes.medium
            ) {
                Text(if (isFirstRun) "Get Started" else "Got It")
            }
        }
    }
}

@Composable
private fun GuideStepCard(
    step: String,
    icon: ImageVector,
    accent: Color,
    title: String,
    body: String
) {
    val semantic = LocalBeamDropColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, semantic.subtleBorder)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = accent.copy(alpha = 0.18f),
                        shape = RoundedCornerShape(4.dp)
                    ) {
                        Text(
                            text = "STEP $step",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = accent,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(2.dp))
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = body,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
