package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.LaptopWindows
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.transfer.ConnectedPcClient
import com.example.transfer.DirectRelayInfo
import com.example.transfer.LiveSpeedTestSample
import com.example.transfer.SpeedTestRecord
import com.example.transfer.WebSharedFile
import com.example.ui.components.E2eeShieldBadge
import com.example.ui.components.accentColor
import com.example.ui.components.icon
import com.example.ui.theme.LocalBeamDropColors
import com.example.util.FileCategorizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PcShareScreen(
    isRunning: Boolean,
    portalUrl: String,
    statusMessage: String,
    connectedPcs: List<ConnectedPcClient>,
    activeRelays: List<DirectRelayInfo>,
    liveSpeedTest: LiveSpeedTestSample?,
    speedHistory: List<SpeedTestRecord>,
    qrBitmap: Bitmap?,
    sharedFiles: List<WebSharedFile>,
    onToggleServer: () -> Unit,
    onRegenerateLink: () -> Unit,
    onCancelRelay: (String) -> Unit,
    onClearSpeedHistory: () -> Unit,
    onStageUris: (List<Uri>) -> Unit,
    onRemoveStaged: (String) -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = LocalBeamDropColors.current
    val dotColor by animateColorAsState(
        targetValue = if (isRunning) semantic.verified else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "pc_dot"
    )

    val pickFilesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) onStageUris(uris)
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Server control card
            item(key = "pc_header") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(
                        1.dp,
                        if (isRunning) semantic.verified.copy(alpha = 0.5f) else semantic.subtleBorder
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (isRunning) semantic.verifiedContainer
                                        else MaterialTheme.colorScheme.primaryContainer
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.LaptopWindows,
                                    contentDescription = "Windows PC Web Share",
                                    tint = if (isRunning) semantic.verified else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                    Text(
                                        text = if (isRunning) "Multi-PC Hub Active" else "PC ↔ PC & Phone Hub",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = statusMessage,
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
                                onClick = onToggleServer,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(50.dp)
                                    .testTag("toggle_pc_server_button"),
                                colors = if (isRunning) {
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
                                    imageVector = if (isRunning) Icons.Rounded.Stop else Icons.Rounded.PowerSettingsNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isRunning) "Stop PC Hub" else "Start PC Hub")
                            }
                            OutlinedButton(
                                onClick = { pickFilesLauncher.launch(arrayOf("*/*")) },
                                modifier = Modifier
                                    .height(50.dp)
                                    .testTag("pc_add_files_button"),
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Add Files")
                            }
                        }

                        if (connectedPcs.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("connected_pcs_section"),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Connected Windows PCs (${connectedPcs.size})",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = semantic.verified
                                )
                                connectedPcs.forEach { pc ->
                                    Surface(
                                        color = semantic.verifiedContainer,
                                        shape = MaterialTheme.shapes.small,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.LaptopWindows,
                                                contentDescription = null,
                                                tint = semantic.onVerifiedContainer,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = pc.name,
                                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                                    color = semantic.onVerifiedContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                val speedSuffix = if (pc.lastDownloadMbps != null || pc.lastUploadMbps != null) {
                                                    val dl = pc.lastDownloadMbps?.let { "↓${"%.0f".format(it)}" }.orEmpty()
                                                    val ul = pc.lastUploadMbps?.let { "↑${"%.0f".format(it)}" }.orEmpty()
                                                    " • $dl $ul Mbps".trimEnd()
                                                } else ""
                                                Text(
                                                    text = "${pc.ip}$speedSuffix",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = semantic.onVerifiedContainer.copy(alpha = 0.85f),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            Text(
                                                text = "↑ ${pc.uploadsCount}  ↓ ${pc.downloadsCount}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                                color = semantic.onVerifiedContainer
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (isRunning) {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                shape = MaterialTheme.shapes.small,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Waiting for Windows PCs to open the link below…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2. URL & QR card (when running)
            if (isRunning && portalUrl.isNotBlank()) {
                item(key = "pc_url_card") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pc_url_card"),
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                E2eeShieldBadge(text = "TOKEN-LOCKED LAN URL")
                                IconButton(
                                    onClick = onRegenerateLink,
                                    modifier = Modifier.testTag("regenerate_pc_link_button")
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = "Regenerate link")
                                }
                            }

                            Text(
                                text = "Open this exact URL in Chrome, Edge, or Firefox on PC #1, PC #2, or any Windows laptop on the same Wi-Fi/hotspot. No software install needed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = portalUrl,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                            cm?.setPrimaryClip(ClipData.newPlainText("BeamDrop PC URL", portalUrl))
                                            onShowMessage("Copied PC share link to clipboard")
                                        },
                                        modifier = Modifier.testTag("copy_pc_url_button")
                                    ) {
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy URL")
                                    }
                                }
                            }

                            if (qrBitmap != null) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = Color.White,
                                    shadowElevation = 2.dp
                                ) {
                                    Box(modifier = Modifier.size(168.dp).padding(10.dp)) {
                                        Image(
                                            bitmap = qrBitmap.asImageBitmap(),
                                            contentDescription = "QR code for laptop browser URL",
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Direct 100 GB+ Zero-Storage PC-to-PC Relays
            if (isRunning || activeRelays.isNotEmpty()) {
                item(key = "pc_direct_relays") {
                    DirectRelaysPanel(
                        relays = activeRelays,
                        onCancelRelay = onCancelRelay
                    )
                }
            }

            // 4. Live Local Wi-Fi Speed Test card
            item(key = "pc_speed_test") {
                SpeedTestPanel(
                    isRunning = isRunning,
                    liveSample = liveSpeedTest,
                    history = speedHistory,
                    onClearHistory = onClearSpeedHistory
                )
            }

            // 4. How to connect steps (always helpful & clear)
            item(key = "pc_steps") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, semantic.subtleBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Lock,
                                contentDescription = null,
                                tint = semantic.verified,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "PC-to-PC & Phone File Sharing",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                        }
                        Text(
                            text = "1. Connect your phone and both Windows PCs to the same Wi-Fi (or turn on Phone Hotspot).\n" +
                                "2. Tap Start PC Hub and open the SAME URL on PC #1 and PC #2 — each PC can set its own nickname.\n" +
                                "3. For 100 GB+ files (up to 1 TB), click Send 100 GB+ File on PC #1 and Download Stream on PC #2 — it streams through phone RAM with zero phone storage used and auto-resume.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 4. Shared files list available to the PC
            item(key = "shared_header") {
                Text(
                    text = "Shared Across PCs & Phone (${sharedFiles.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (sharedFiles.isEmpty()) {
                item(key = "shared_empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer
                    ) {
                        Text(
                            text = "Tap Add Files above, queue items in Transfer, or drop files from any connected Windows PC to share them with every other PC.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
            } else {
                items(sharedFiles, key = { it.id }) { item ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        border = BorderStroke(1.dp, semantic.subtleBorder)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(item.category.accentColor().copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = item.category.icon(),
                                    contentDescription = item.category.label,
                                    tint = item.category.accentColor(),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${FileCategorizer.formatBytes(item.sizeBytes)} • ${item.category.label} • ${item.sourceLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (item.sourceLabel == "Queued") {
                                IconButton(onClick = { onRemoveStaged(item.id) }) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "Remove ${item.name}",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun DirectRelaysPanel(
    relays: List<DirectRelayInfo>,
    onCancelRelay: (String) -> Unit
) {
    val semantic = LocalBeamDropColors.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("direct_relays_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (relays.any { it.state == "STREAMING" }) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            else semantic.subtleBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(semantic.verifiedContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.SwapHoriz,
                        contentDescription = "Direct 100 GB+ PC-to-PC Relay",
                        tint = semantic.verified,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Direct 100 GB+ Relays",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Zero phone storage • 8–16 MB RAM stream pipe (up to 1 TB)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (relays.isEmpty()) {
                Text(
                    text = "Click Send 100 GB+ File in PC #1's browser, then click Download Stream on PC #2. Data streams live through RAM with auto-resume.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                relays.forEach { r ->
                    val progress = if (r.totalBytes > 0L) {
                        (r.bytesRelayed.toDouble() / r.totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
                    } else 0f
                    val isStreaming = r.state == "STREAMING"
                    val isActive = r.state == "WAITING" || isStreaming || r.state == "PAUSED"
                    val speedMbps = (r.speedBytesPerSec * 8.0) / 1_000_000.0
                    val accent = when (r.state) {
                        "COMPLETED" -> semantic.verified
                        "CANCELLED", "FAILED" -> MaterialTheme.colorScheme.error
                        "PAUSED" -> semantic.warning
                        else -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = r.fileName,
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (isActive) {
                                    TextButton(
                                        onClick = { onCancelRelay(r.id) },
                                        modifier = Modifier.testTag("cancel_relay_button")
                                    ) {
                                        Text("Cancel", color = MaterialTheme.colorScheme.error)
                                    }
                                } else {
                                    Text(
                                        text = r.state,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = accent
                                    )
                                }
                            }
                            LinearProgressIndicator(
                                progress = { progress },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape),
                                color = accent,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                strokeCap = StrokeCap.Round
                            )
                            Text(
                                text = "${FileCategorizer.formatBytes(r.bytesRelayed)} / ${FileCategorizer.formatBytes(r.totalBytes)} (${"%.1f".format(progress * 100f)}%)" +
                                    " • ${r.senderName}${r.receiverName?.let { " → $it" } ?: ""}" +
                                    if (isStreaming && speedMbps > 0.1) " • ${"%.1f".format(speedMbps)} Mbps" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedTestPanel(
    isRunning: Boolean,
    liveSample: LiveSpeedTestSample?,
    history: List<SpeedTestRecord>,
    onClearHistory: () -> Unit
) {
    val semantic = LocalBeamDropColors.current
    val latest = history.firstOrNull()
    val timeFormat = remember { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("wifi_speed_test_card"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (liveSample?.active == true) MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            else semantic.subtleBorder
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Speed,
                            contentDescription = "Local Wi-Fi Speed Test",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = "Wi-Fi Speed Test",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Real-time Phone ↔ Windows PC throughput",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (history.isNotEmpty()) {
                    TextButton(
                        onClick = onClearHistory,
                        modifier = Modifier.testTag("clear_speed_history_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Clear")
                    }
                }
            }

            if (liveSample != null) {
                val isDownload = liveSample.direction == "DOWNLOAD"
                val accent = if (isDownload) MaterialTheme.colorScheme.primary else semantic.verified
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (liveSample.active) {
                                    "${if (isDownload) "Testing Phone → " else "Testing "}${liveSample.peerName}${if (isDownload) "" else " → Phone"}"
                                } else {
                                    "Last stream (${liveSample.peerName}) • ${if (isDownload) "Download" else "Upload"}"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = accent,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = "${"%.1f".format(liveSample.currentMbps)} Mbps",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = accent
                            )
                        }
                        LinearProgressIndicator(
                            progress = { liveSample.progressFraction.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(CircleShape),
                            color = accent,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                            strokeCap = StrokeCap.Round
                        )
                        Text(
                            text = "${"%.1f".format(liveSample.currentMbps / 8.0)} MB/s • ${FileCategorizer.formatBytes(liveSample.bytesTransferred)} / ${FileCategorizer.formatBytes(liveSample.totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpeedMetricTile(
                    label = "PING",
                    value = latest?.let { "${"%.1f".format(it.pingMs)}" } ?: "—",
                    unit = "ms",
                    accent = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.weight(1f)
                )
                SpeedMetricTile(
                    label = "DOWN",
                    value = latest?.let { "${"%.1f".format(it.downloadMbps)}" } ?: "—",
                    unit = latest?.let { "Mbps • ${"%.1f".format(it.downloadMbps / 8.0)} MB/s" } ?: "Mbps",
                    accent = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                SpeedMetricTile(
                    label = "UP",
                    value = latest?.let { "${"%.1f".format(it.uploadMbps)}" } ?: "—",
                    unit = latest?.let { "Mbps • ${"%.1f".format(it.uploadMbps / 8.0)} MB/s" } ?: "Mbps",
                    accent = semantic.verified,
                    modifier = Modifier.weight(1f)
                )
            }

            if (history.isEmpty()) {
                Text(
                    text = if (isRunning) {
                        "Open the PC Hub link on a Windows PC and click Run Speed Test to measure live Wi-Fi throughput."
                    } else {
                        "Start PC Hub, open the URL on a Windows PC, and run the speed test to benchmark local Wi-Fi transfer speeds."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    history.take(5).forEach { rec ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rec.peerName} (${rec.peerIp})",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${FileCategorizer.formatBytes(rec.payloadBytes)} • ${timeFormat.format(Date(rec.timestampMs))}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "↓${"%.1f".format(rec.downloadMbps)}  ↑${"%.1f".format(rec.uploadMbps)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = semantic.verified
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedMetricTile(
    label: String,
    value: String,
    unit: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = accent,
                maxLines = 1
            )
            Text(
                text = unit,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
