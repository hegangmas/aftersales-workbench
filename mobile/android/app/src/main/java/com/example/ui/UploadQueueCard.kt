package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.UploadQueueItem
import com.example.data.UploadStatus
import com.example.ui.theme.MonoCodeStyle
import java.util.Locale

@Composable
fun UploadQueueCard(
    items: List<UploadQueueItem>,
    onRetryItem: (UploadQueueItem) -> Unit,
    onRetryAll: () -> Unit,
    onClearCompleted: () -> Unit,
    modifier: Modifier = Modifier,
    alwaysExpanded: Boolean = false,
) {
    val pendingOrFailedCount = items.count { it.status != UploadStatus.SUCCESS }
    val retryableCount = items.count { it.status == UploadStatus.PENDING || it.status == UploadStatus.FAILED }
    val completedCount = items.count { it.status == UploadStatus.SUCCESS }

    var expanded by rememberSaveable { mutableStateOf(pendingOrFailedCount > 0) }

    val badgeBg = if (pendingOrFailedCount == 0) {
        DutySuccessBackground
    } else {
        DutyWarningBackground
    }
    val badgeText = if (pendingOrFailedCount == 0) {
        MaterialTheme.colorScheme.primary
    } else {
        DutyWarningText
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("upload_queue_card"),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .then(if (alwaysExpanded) Modifier else Modifier.clickable { expanded = !expanded })
                    .padding(vertical = 4.dp)
                    .testTag("upload_queue_toggle"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.CloudUpload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = if (alwaysExpanded) "录音记录" else stringResource(R.string.section_upload_queue),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = badgeBg,
                    ) {
                        Text(
                            text = if (pendingOrFailedCount > 0) {
                                stringResource(R.string.queue_summary_pending, pendingOrFailedCount)
                            } else {
                                stringResource(R.string.queue_summary_clear)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeText,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }

                if (!alwaysExpanded) Icon(
                    imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (expanded) "收起上传队列" else "展开上传队列",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = alwaysExpanded || expanded) {
                Column(modifier = Modifier.padding(top = 10.dp)) {
                    if (retryableCount > 0 || completedCount > 0) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (retryableCount > 0) {
                                FilledTonalButton(
                                    onClick = onRetryAll,
                                    shape = RoundedCornerShape(10.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("retry_all_uploads_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Refresh,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "${stringResource(R.string.action_retry_all)} ($retryableCount)",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                            if (completedCount > 0) {
                                TextButton(
                                    onClick = onClearCompleted,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("clear_completed_uploads_button"),
                                ) {
                                    Text(
                                        text = "${stringResource(R.string.action_clear_done)} ($completedCount)",
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    if (items.isEmpty()) {
                        Text(
                            text = stringResource(R.string.queue_empty_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            items.forEachIndexed { index, item ->
                                UploadQueueRow(
                                    item = item,
                                    onRetry = { onRetryItem(item) },
                                )
                                if (index < items.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UploadQueueRow(
    item: UploadQueueItem,
    onRetry: () -> Unit,
) {
    var detailsOpen by remember { mutableStateOf(false) }
    val (statusLabel, statusBg, statusFg) = when (item.status) {
        UploadStatus.PENDING -> Triple(
            stringResource(R.string.upload_status_pending),
            DutyWarningBackground,
            DutyWarningText,
        )
        UploadStatus.UPLOADING -> Triple(
            stringResource(R.string.upload_status_uploading),
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.onSecondaryContainer,
        )
        UploadStatus.SUCCESS -> Triple(
            stringResource(R.string.upload_status_success),
            DutySuccessBackground,
            MaterialTheme.colorScheme.primary,
        )
        UploadStatus.FAILED -> Triple(
            stringResource(R.string.upload_status_failed),
            DutyErrorBackground,
            MaterialTheme.colorScheme.error,
        )
    }

    val callTypeCn = when (item.callType) {
        "incoming" -> "呼入"
        "outgoing" -> "呼出"
        "missed" -> "未接"
        else -> "未知"
    }

    if (detailsOpen) {
        AlertDialog(
            onDismissRequest = { detailsOpen = false },
            title = { Text("录音详情") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(item.fileName)
                    Text("$callTypeCn · ${item.phone.ifBlank { "号码未知" }} · ${item.durationSec} 秒")
                    Text("${formatFileSize(item.fileSizeBytes)} · $statusLabel")
                    if (item.status == UploadStatus.FAILED && item.errorMessage.isNotBlank()) {
                        Text(item.errorMessage, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { detailsOpen = false }) { Text("关闭") } },
        )
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f).clickable { detailsOpen = true },
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = statusBg,
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusFg,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    text = item.fileName,
                    style = MonoCodeStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Text(
                text = "${formatFileSize(item.fileSizeBytes)} · 号码 ${item.phone.ifBlank { "未知" }} · $callTypeCn · ${item.durationSec}秒",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (item.status == UploadStatus.FAILED && item.errorMessage.isNotBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = item.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        if (item.status == UploadStatus.PENDING || item.status == UploadStatus.FAILED) {
            FilledTonalButton(
                onClick = onRetry,
                shape = RoundedCornerShape(10.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("retry_upload_${item.fileName}"),
            ) {
                Text(
                    text = stringResource(R.string.action_retry_single),
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        }
    }
}

private fun formatFileSize(bytes: Long): String {
    return when {
        bytes < 1024L -> "${bytes}B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1fKB", bytes / 1024.0)
        else -> String.format(Locale.US, "%.2fMB", bytes / (1024.0 * 1024.0))
    }
}
