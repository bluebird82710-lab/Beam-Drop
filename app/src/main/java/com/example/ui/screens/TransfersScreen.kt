package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.TransferRecordEntity
import com.example.ui.components.StatusPill
import com.example.ui.components.accentColor
import com.example.ui.components.icon
import com.example.ui.theme.LocalBeamDropColors
import com.example.util.FileCategory
import com.example.util.FileCategorizer

private enum class TransferFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    RESUMABLE("Paused / Retry"),
    DONE("Verified")
}

@Composable
fun TransfersScreen(
    transfers: List<TransferRecordEntity>,
    onPause: (TransferRecordEntity) -> Unit,
    onResume: (TransferRecordEntity) -> Unit,
    onCancel: (TransferRecordEntity) -> Unit,
    onDelete: (TransferRecordEntity) -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = LocalBeamDropColors.current
    var filter by remember { mutableStateOf(TransferFilter.ALL) }

    val activeCount = remember(transfers) { transfers.count { it.status == "TRANSFERRING" || it.status == "QUEUED" } }
    val resumableCount = remember(transfers) { transfers.count { it.status == "PAUSED" || it.status == "FAILED" } }
    val completedCount = remember(transfers) { transfers.count { it.status == "COMPLETED" } }
    val totalMovedBytes = remember(transfers) { transfers.sumOf { it.transferredBytes } }

    val filtered = remember(transfers, filter) {
        when (filter) {
            TransferFilter.ALL -> transfers
            TransferFilter.ACTIVE -> transfers.filter { it.status == "TRANSFERRING" || it.status == "QUEUED" }
            TransferFilter.RESUMABLE -> transfers.filter { it.status == "PAUSED" || it.status == "FAILED" }
            TransferFilter.DONE -> transfers.filter { it.status == "COMPLETED" }
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Session summary KPI strip
            item(key = "stats") {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, semantic.subtleBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        StatCell(label = "ACTIVE", value = "$activeCount", color = MaterialTheme.colorScheme.primary)
                        StatCell(label = "RESUMABLE", value = "$resumableCount", color = semantic.warning)
                        StatCell(label = "VERIFIED", value = "$completedCount", color = semantic.verified)
                        StatCell(label = "DATA MOVED", value = FileCategorizer.formatBytes(totalMovedBytes), color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            // Filter chips + Clear Completed
            item(key = "filters") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TransferFilter.entries.forEach { tab ->
                            FilterChip(
                                selected = filter == tab,
                                onClick = { filter = tab },
                                label = { Text(tab.label, maxLines = 1) },
                                modifier = Modifier.testTag("transfer_filter_${tab.name.lowercase()}")
                            )
                        }
                    }
                }
                if (completedCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = onClearCompleted,
                            modifier = Modifier.testTag("clear_completed_button")
                        ) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Clear Verified")
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "empty") {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, semantic.subtleBorder)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 42.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SwapVert,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(48.dp)
                            )
                            Text(
                                text = "No transfers in this view",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Background transfers run smoothly with pause & resume support whenever you start beaming.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { record ->
                    TransferProgressCard(
                        record = record,
                        onPause = { onPause(record) },
                        onResume = { onResume(record) },
                        onCancel = { onCancel(record) },
                        onDelete = { onDelete(record) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, color: androidx.compose.ui.graphics.Color) {
    Column {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = color
        )
    }
}

@Composable
private fun TransferProgressCard(
    record: TransferRecordEntity,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = LocalBeamDropColors.current
    val category = remember(record.categoryId) { FileCategory.fromId(record.categoryId) }
    val progress = if (record.totalBytes > 0L) {
        (record.transferredBytes.toFloat() / record.totalBytes.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val percent = (progress * 100f).toInt()
    val isSending = record.direction == "SEND"

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("transfer_card_${record.id}"),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, semantic.subtleBorder)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(category.accentColor().copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = category.icon(),
                        contentDescription = category.label,
                        tint = category.accentColor(),
                        modifier = Modifier.size(22.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = if (isSending) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward,
                            contentDescription = record.direction,
                            tint = if (isSending) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = record.fileName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "${record.peerName} • ${category.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                StatusPill(status = record.status)
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(7.dp)
                    .clip(CircleShape),
                color = when (record.status) {
                    "COMPLETED" -> semantic.verified
                    "PAUSED" -> semantic.warning
                    "FAILED" -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                },
                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${FileCategorizer.formatBytes(record.transferredBytes)} / ${FileCategorizer.formatBytes(record.totalBytes)} ($percent%)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val rightMeta = when (record.status) {
                    "TRANSFERRING" -> "${FileCategorizer.formatSpeed(record.speedBytesPerSec)} • ${
                        FileCategorizer.formatEta(record.totalBytes - record.transferredBytes, record.speedBytesPerSec)
                    }"
                    "COMPLETED" -> "SHA-256 Verified"
                    "PAUSED" -> "Ready to resume"
                    else -> FileCategorizer.formatRelativeTime(record.updatedAt)
                }
                Text(
                    text = rightMeta,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (record.status == "COMPLETED") semantic.verified else MaterialTheme.colorScheme.primary
                )
            }

            if (!record.errorMessage.isNullOrBlank()) {
                Text(
                    text = record.errorMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = if (record.status == "COMPLETED") Icons.Rounded.VerifiedUser else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = semantic.verified,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (record.peerFingerprint.isNotBlank()) "E2EE ${record.peerFingerprint}" else "AES-256-GCM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (record.status) {
                        "TRANSFERRING", "QUEUED" -> {
                            IconButton(
                                onClick = onPause,
                                modifier = Modifier.testTag("pause_transfer_${record.id}")
                            ) {
                                Icon(Icons.Outlined.Pause, contentDescription = "Pause transfer")
                            }
                            IconButton(
                                onClick = onCancel,
                                modifier = Modifier.testTag("cancel_transfer_${record.id}")
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Cancel transfer")
                            }
                        }

                        "PAUSED", "FAILED" -> {
                            TextButton(
                                onClick = onResume,
                                modifier = Modifier.testTag("resume_transfer_${record.id}")
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Resume")
                            }
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_transfer_${record.id}")
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove record")
                            }
                        }

                        else -> {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("delete_transfer_${record.id}")
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove record")
                            }
                        }
                    }
                }
            }
        }
    }
}
