package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.HealthCheckResult
import com.example.data.BridgeRuntimeState
import com.example.data.CallBridgeConfig
import com.example.data.LogCategory
import com.example.data.LogEntry
import com.example.permissions.PermissionChecklistState
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.MonoLogStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ServiceStatusCard(
    runtime: BridgeRuntimeState,
    deviceId: String,
) {
    val colors = MaterialTheme.colorScheme
    val heartbeat = remember(runtime.lastHeartbeatTimeMs) {
        runtime.lastHeartbeatTimeMs?.let { SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(it)) }
            ?: "尚未发送"
    }
    SectionCard(modifier = Modifier.testTag("service_status_card")) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("连接诊断", style = MaterialTheme.typography.titleMedium)
            Text("设备编号 · $deviceId", color = colors.onSurfaceVariant)
            runtime.networkType?.let { Text("当前网络 · $it", color = colors.onSurfaceVariant) }
            Text("最近发送心跳 · $heartbeat", color = colors.onSurfaceVariant)
            Text("累计重连 · ${runtime.totalReconnectCount} 次", color = colors.onSurfaceVariant)
            runtime.lastDisconnectReason?.let { Text("最近断线 · $it", color = DutyWarningText) }
        }
    }
}

@Composable
fun ConfigurationCard(
    config: CallBridgeConfig,
    isServiceRunning: Boolean,
    isTestingConnection: Boolean,
    healthCheckResult: HealthCheckResult?,
    onDeviceIdChange: (String) -> Unit,
    onServerHostChange: (String) -> Unit,
    onRecordingDirChange: (String) -> Unit,
    onScanDelayChange: (Int) -> Unit,
    onHeartbeatIntervalChange: (Int) -> Unit,
    onAutoStartBootChange: (Boolean) -> Unit,
    onTestConnection: () -> Unit,
    onReconnect: () -> Unit,
    onResetDefaults: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SectionCard(
        modifier = modifier.testTag("configuration_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Text(
                    text = stringResource(R.string.section_configuration),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = DutySuccessBackground,
                ) {
                    Text(
                        text = stringResource(R.string.badge_auto_saved),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isServiceRunning) {
                    IconButton(
                        onClick = onReconnect,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reconnect_ws_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.cd_reconnect_ws),
                            tint = MaterialTheme.colorScheme.secondary,
                        )
                    }
                }
                IconButton(
                    onClick = onResetDefaults,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reset_config_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.RestartAlt,
                        contentDescription = stringResource(R.string.cd_reset_defaults),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ConfigTextField(
                value = config.serverHost,
                onValueChange = onServerHostChange,
                label = stringResource(R.string.label_server_host),
                placeholder = stringResource(R.string.placeholder_server_host),
                leadingIcon = Icons.Outlined.Dns,
                testTag = "input_server_host",
                keyboardType = KeyboardType.Uri,
            )

            // Live derived endpoint preview + Test Connection button
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = stringResource(
                            R.string.derived_endpoints_preview,
                            config.buildWebSocketUrl().ifBlank { "-" },
                            config.buildUploadUrl().ifBlank { "-" },
                        ),
                        style = MonoLogStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalButton(
                    onClick = onTestConnection,
                    enabled = !isTestingConnection,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("test_connection_button"),
                ) {
                    if (isTestingConnection) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Outlined.NetworkCheck,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isTestingConnection) {
                            stringResource(R.string.action_testing_connection)
                        } else {
                            stringResource(R.string.action_test_connection)
                        },
                        style = MaterialTheme.typography.labelMedium,
                    )
                }

                if (isServiceRunning) {
                    OutlinedButton(
                        onClick = onReconnect,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("apply_reconnect_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.action_apply_reconnect),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = healthCheckResult != null) {
                healthCheckResult?.let { res ->
                    val bannerBg = if (res.success) {
                        DutySuccessBackground
                    } else {
                        DutyErrorBackground
                    }
                    val bannerFg = if (res.success) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = bannerBg,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("health_check_result_banner"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (res.success) Icons.Outlined.CheckCircle else Icons.Outlined.ErrorOutline,
                                contentDescription = null,
                                tint = bannerFg,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = res.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = bannerFg,
                            )
                        }
                    }
                }
            }

            ConfigTextField(
                value = config.deviceId,
                onValueChange = onDeviceIdChange,
                label = stringResource(R.string.label_device_id),
                leadingIcon = Icons.Outlined.Badge,
                testTag = "input_device_id",
                keyboardType = KeyboardType.Ascii,
            )

            ConfigTextField(
                value = config.recordingDir,
                onValueChange = onRecordingDirChange,
                label = stringResource(R.string.label_recording_dir),
                leadingIcon = Icons.Outlined.FolderOpen,
                testTag = "input_recording_dir",
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Post-Call Scan Delay Slider (1-10s)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.label_scan_delay_sec, config.postCallScanDelaySec),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.hint_scan_delay_sec),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Slider(
                    value = config.postCallScanDelaySec.toFloat(),
                    onValueChange = { onScanDelayChange(it.roundToInt()) },
                    valueRange = CallBridgeConfig.MIN_SCAN_DELAY_SEC.toFloat()..CallBridgeConfig.MAX_SCAN_DELAY_SEC.toFloat(),
                    steps = CallBridgeConfig.MAX_SCAN_DELAY_SEC - CallBridgeConfig.MIN_SCAN_DELAY_SEC - 1,
                    modifier = Modifier.testTag("slider_scan_delay"),
                )
            }

            // Heartbeat Interval Stepper (5-120s, default 20s)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.label_heartbeat_sec),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "默认 20 秒，附带电量与待传状态",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilledTonalIconButton(
                        onClick = { onHeartbeatIntervalChange(config.heartbeatIntervalSec - 5) },
                        enabled = config.heartbeatIntervalSec > CallBridgeConfig.MIN_HEARTBEAT_SEC,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("heartbeat_minus_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Remove,
                            contentDescription = "减少心跳间隔",
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                    ) {
                        Text(
                            text = "${config.heartbeatIntervalSec}s",
                            style = MonoCodeStyle.copy(
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    FilledTonalIconButton(
                        onClick = { onHeartbeatIntervalChange(config.heartbeatIntervalSec + 5) },
                        enabled = config.heartbeatIntervalSec < CallBridgeConfig.MAX_HEARTBEAT_SEC,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("heartbeat_plus_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = "增加心跳间隔",
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Auto-start on boot switch
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.label_auto_start_boot),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (android.os.Build.VERSION.SDK_INT >= 35) {
                            "此 Android 版本需要开机后手动打开 App 开始值班"
                        } else {
                            stringResource(R.string.desc_auto_start_boot)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    enabled = android.os.Build.VERSION.SDK_INT < 35,
                    checked = android.os.Build.VERSION.SDK_INT < 35 && config.autoStartOnBoot,
                    onCheckedChange = onAutoStartBootChange,
                    modifier = Modifier.testTag("switch_auto_start_boot"),
                )
            }
        }
    }
}

@Composable
private fun ConfigTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    leadingIcon: ImageVector,
    testTag: String,
    keyboardType: KeyboardType,
    placeholder: String? = null,
    imeAction: ImeAction = ImeAction.Next,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(text = label, style = MaterialTheme.typography.bodySmall) },
        placeholder = placeholder?.let { hint ->
            { Text(text = hint, style = MonoCodeStyle) }
        },
        leadingIcon = {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp),
            )
        },
        textStyle = MonoCodeStyle.copy(color = MaterialTheme.colorScheme.onSurface),
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboardType,
            imeAction = imeAction,
            autoCorrectEnabled = false,
        ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
    )
}

@Composable
fun PermissionChecklistCard(
    permissions: PermissionChecklistState,
    onRequestPhonePermissions: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestAllFilesAccess: () -> Unit,
    onRequestBatteryOptimization: () -> Unit,
    onOpenAppInfoSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val summaryBg = if (permissions.allReady) {
        DutySuccessBackground
    } else {
        DutyWarningBackground
    }
    val summaryText = if (permissions.allReady) {
        MaterialTheme.colorScheme.primary
    } else {
        DutyWarningText
    }

    SectionCard(
        modifier = modifier.testTag("permission_checklist_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.section_permissions),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = summaryBg,
            ) {
                Text(
                    text = stringResource(
                        R.string.perm_ready_summary,
                        permissions.grantedCount,
                        permissions.totalCount,
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = summaryText,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        PermissionChecklistRow(
            icon = Icons.Outlined.PhoneInTalk,
            title = stringResource(R.string.perm_phone_title),
            description = stringResource(R.string.perm_phone_desc),
            granted = permissions.phoneAndCallLogGranted,
            actionLabel = stringResource(R.string.action_grant),
            testTag = "perm_phone_action",
            onAction = onRequestPhonePermissions,
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        PermissionChecklistRow(
            icon = Icons.Outlined.NotificationsActive,
            title = stringResource(R.string.perm_notifications_title),
            description = stringResource(R.string.perm_notifications_desc),
            granted = permissions.notificationsGranted,
            actionLabel = stringResource(R.string.action_grant),
            testTag = "perm_notifications_action",
            onAction = onRequestNotificationPermission,
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        PermissionChecklistRow(
            icon = Icons.Outlined.Storage,
            title = stringResource(R.string.perm_all_files_title),
            description = stringResource(R.string.perm_all_files_desc),
            granted = permissions.allFilesAccessGranted,
            actionLabel = stringResource(R.string.action_configure),
            testTag = "perm_all_files_action",
            onAction = onRequestAllFilesAccess,
        )

        HorizontalDivider(
            modifier = Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant,
        )

        PermissionChecklistRow(
            icon = Icons.Outlined.BatteryChargingFull,
            title = stringResource(R.string.perm_battery_title),
            description = stringResource(R.string.perm_battery_desc),
            granted = permissions.batteryOptimizationIgnored,
            actionLabel = stringResource(R.string.action_configure),
            testTag = "perm_battery_action",
            onAction = onRequestBatteryOptimization,
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Xiaomi HyperOS Keep-Alive Guide + Deep-Link to App Details
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = DutyWarningBackground,
            border = BorderStroke(
                1.dp,
                DutyWarningText.copy(alpha = 0.22f),
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("hyperos_keepalive_card"),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = DutyWarningText,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = stringResource(R.string.hyperos_tip_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = DutyWarningText,
                    )
                }
                Text(
                    text = stringResource(R.string.hyperos_tip_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                FilledTonalButton(
                    onClick = onOpenAppInfoSettings,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("open_app_info_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_open_app_info),
                        style = MaterialTheme.typography.labelMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionChecklistRow(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit,
) {
    val badgeBg = if (granted) {
        DutySuccessBackground
    } else {
        DutyErrorBackground
    }
    val badgeText = if (granted) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.size(40.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = badgeBg,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Icon(
                            imageVector = if (granted) Icons.Outlined.CheckCircle else Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = badgeText,
                            modifier = Modifier.size(11.dp),
                        )
                        Text(
                            text = if (granted) {
                                stringResource(R.string.badge_granted)
                            } else {
                                stringResource(R.string.badge_missing)
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = badgeText,
                        )
                    }
                }
            }
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (!granted) {
            FilledTonalButton(
                onClick = onAction,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag(testTag),
            ) {
                Text(
                    text = actionLabel,
                    style = MaterialTheme.typography.labelMedium,
                )
            }
        } else {
            Icon(
                imageVector = Icons.Outlined.CheckCircle,
                contentDescription = stringResource(R.string.badge_granted),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(24.dp)
                    .testTag("${testTag}_granted"),
            )
        }
    }
}

@Composable
fun LiveLogConsoleCard(
    logs: List<LogEntry>,
    isScanning: Boolean,
    onScanAndUpload: () -> Unit,
    onClearLogs: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()

    LaunchedEffect(logs.size) {
        if (logs.isNotEmpty()) {
            listState.animateScrollToItem(logs.lastIndex)
        }
    }

    SectionCard(
        modifier = modifier.testTag("live_log_card"),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Terminal,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = stringResource(R.string.section_live_logs),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            Text(
                text = stringResource(R.string.label_log_count, logs.size),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(
                onClick = onScanAndUpload,
                enabled = !isScanning,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .weight(1.35f)
                    .heightIn(min = 48.dp)
                    .testTag("scan_upload_button"),
            ) {
                if (isScanning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary,
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isScanning) {
                        stringResource(R.string.action_scanning)
                    } else {
                        stringResource(R.string.action_scan_upload)
                    },
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            OutlinedButton(
                onClick = onClearLogs,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(0.75f)
                    .heightIn(min = 48.dp)
                    .testTag("clear_logs_button"),
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteSweep,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.action_clear_logs),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.background),
        ) {
            if (logs.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Terminal,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.empty_logs_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = stringResource(R.string.empty_logs_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("event_log_list"),
                    verticalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    items(items = logs, key = { it.id }) { entry ->
                        LogLineRow(entry = entry)
                    }
                }
            }
        }
    }
}

@Composable
private fun LogLineRow(entry: LogEntry) {
    val tagColor = when (entry.category) {
        LogCategory.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
        LogCategory.WS -> MaterialTheme.colorScheme.primary
        LogCategory.CALL -> MaterialTheme.colorScheme.primary
        LogCategory.UPLOAD -> MaterialTheme.colorScheme.primary
        LogCategory.WARN -> DutyWarningText
        LogCategory.ERROR -> MaterialTheme.colorScheme.error
    }

    val colors = MaterialTheme.colorScheme
    val lineText = buildAnnotatedString {
        withStyle(SpanStyle(color = colors.onSurfaceVariant)) {
            append(entry.timestamp)
            append(" ")
        }
        withStyle(SpanStyle(color = tagColor, fontWeight = FontWeight.SemiBold)) {
            append("[${entry.category.tag}]")
            append(" ")
        }
        withStyle(SpanStyle(color = colors.onSurface)) {
            append(entry.message)
        }
    }

    Text(
        text = lineText,
        style = MonoLogStyle,
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}
