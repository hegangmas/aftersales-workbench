package com.example.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import com.example.data.ConnectionStatus
import com.example.data.DialTaskStore
import com.example.service.CallBridgeService
import kotlinx.coroutines.delay
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.testTag
import com.example.data.UploadStatus
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.permissions.PermissionChecker

internal val DutySuccessBackground = Color(0xFFE7F4EF)
internal val DutyWarningBackground = Color(0xFFFFF5E5)
internal val DutyWarningText = Color(0xFF854700)
internal val DutyErrorBackground = Color(0xFFFBEEF0)

private val DutyPalette = lightColorScheme(
    primary = Color(0xFF076557),
    onPrimary = Color.White,
    secondary = Color(0xFF076557),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEAF5F1),
    onSecondaryContainer = Color(0xFF173C35),
    background = Color(0xFFF4F8F8),
    onBackground = Color(0xFF142D39),
    surface = Color.White,
    surfaceVariant = Color(0xFFEBF0F2),
    surfaceContainer = Color(0xFFF0F5F5),
    surfaceContainerLow = Color(0xFFF4F8F8),
    surfaceContainerHigh = Color(0xFFEAF1F2),
    errorContainer = DutyErrorBackground,
    onErrorContainer = Color(0xFF912E37),
    onSurface = Color(0xFF142D39),
    onSurfaceVariant = Color(0xFF536A76),
    outline = Color(0xFF789397),
    outlineVariant = Color(0xFFDBE6E8),
    error = Color(0xFF912E37),
)

@Composable
fun CallBridgeScreen(viewModel: CallBridgeViewModel = viewModel()) {
    MaterialTheme(colorScheme = DutyPalette) {
        CallBridgeDutyScreen(viewModel)
    }
}

@Composable
private fun CallBridgeDutyScreen(
    viewModel: CallBridgeViewModel,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val dialTask by DialTaskStore.pending.collectAsStateWithLifecycle()
    var dialMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var recentDial by rememberSaveable { mutableStateOf<String?>(null) }
    var secondsLeft by remember { mutableIntStateOf(0) }
    val latestRecording = remember(uiState.uploadQueue) {
        uiState.uploadQueue.maxByOrNull { it.callTimestamp }
    }
    LaunchedEffect(dialTask) {
        val task = dialTask ?: return@LaunchedEffect
        dialMessage = null
        while (true) {
            val remaining = DialTaskStore.remainingMs(task)
            secondsLeft = ((remaining + 999) / 1000).toInt()
            if (remaining == 0L) break
            delay(minOf(remaining, 250L))
        }
        if (DialTaskStore.resolve(task)) dialMessage = "回拨任务已过期，请从工作台重新发起"
    }
    var phoneRequestAttempts by remember { mutableIntStateOf(0) }
    var notifRequestAttempts by remember { mutableIntStateOf(0) }

    // Refresh live permission badges & battery status every time the user returns to app
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.refreshPermissionsAndTelemetry()
    }

    val phonePermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { results ->
        viewModel.refreshPermissionsAndTelemetry()
        val grantedAll = results.values.all { it }
        if (grantedAll) {
            viewModel.logPermissionEvent("已授予「电话与通话记录」全部权限")
        } else {
            viewModel.logPermissionEvent("部分「电话/通话记录」权限未授予，再次点击「去授权」可跳转系统应用详情")
        }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        viewModel.refreshPermissionsAndTelemetry()
        if (granted) {
            viewModel.logPermissionEvent("已授予「通知」权限")
        } else {
            viewModel.logPermissionEvent("「通知」权限未授予，再次点击可跳转系统通知设置")
        }
    }

    fun launchSafely(intent: Intent, description: String) {
        try {
            context.startActivity(intent)
        } catch (t: Throwable) {
            viewModel.logPermissionEvent("无法打开$description：${t.message}")
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 720.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                val runtime = uiState.runtime
                val connected = runtime.connectionStatus == ConnectionStatus.CONNECTED
                val dutyStatus = when {
                    !runtime.isServiceRunning -> "未值班"
                    connected -> "值班中 · 已连接"
                    runtime.connectionStatus == ConnectionStatus.RECONNECTING -> "正在重连"
                    else -> "工作台已断开"
                }
                val colors = MaterialTheme.colorScheme
                DutyCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            color = colors.primary,
                            contentColor = colors.onPrimary,
                            shape = RoundedCornerShape(11.dp),
                        ) {
                            Box(Modifier.size(38.dp), contentAlignment = Alignment.Center) {
                                Text("C", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text("CallBridge", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("售后电话助手", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        }
                        OutlinedButton(
                            onClick = { showSettings = !showSettings },
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, colors.outlineVariant),
                            colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.background),
                        ) { Text(if (showSettings) "收起设置" else "设置") }
                    }
                }
                DutyCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val (badgeBackground, badgeInk) = when {
                            connected -> DutySuccessBackground to colors.primary
                            !runtime.isServiceRunning -> Color(0xFFEBF0F2) to colors.onSurfaceVariant
                            runtime.connectionStatus == ConnectionStatus.RECONNECTING ->
                                DutyWarningBackground to DutyWarningText
                            else -> DutyErrorBackground to colors.error
                        }
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = badgeBackground,
                            contentColor = badgeInk,
                        ) {
                            Text("●  $dutyStatus", Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                        }
                        runtime.networkType?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }
                if (!runtime.isServiceRunning) {
                    DutyCard {
                        Text("开始值班", style = MaterialTheme.typography.titleMedium)
                        Text("值班期间可接收电脑工作台下发的回拨任务。")
                        Button(
                            onClick = viewModel::toggleService,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("service_toggle_button"),
                        ) { Text("开始值班") }
                    }
                } else if (connected && dialTask == null && recentDial == null) {
                    DutyCard {
                        Text("等待回拨任务", style = MaterialTheme.typography.titleMedium)
                        Text("在电脑工作台打开工单并发起回拨。")
                    }
                }

                dialTask?.let { task ->
                    DutyCard(prominent = true) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("待回拨", style = MaterialTheme.typography.titleMedium)
                            Text("剩余 ${secondsLeft.coerceAtLeast(1)} 秒", color = colors.onSecondaryContainer)
                        }
                        val displayPhone = if (task.phone.length == 11 && task.phone.all(Char::isDigit)) {
                            task.phone.take(3) + " " + task.phone.substring(3, 7) + " " + task.phone.takeLast(4)
                        } else task.phone
                        Text(displayPhone, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = colors.secondary, contentColor = colors.onSecondary),
                                onClick = {
                                    if (DialTaskStore.remainingMs(task) == 0L) {
                                        DialTaskStore.resolve(task)
                                        dialMessage = "回拨任务已过期，请从工作台重新发起"
                                    } else if (ContextCompat.checkSelfPermission(
                                            context, Manifest.permission.CALL_PHONE,
                                        ) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        dialMessage = "请先在权限检查中允许拨打电话"
                                    } else if (uiState.runtime.activeCallState != "IDLE") {
                                        dialMessage = "手机正在处理其他来电或通话"
                                    } else if (DialTaskStore.resolve(task)) {
                                        val launched = try {
                                            context.startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", task.phone, null)))
                                            true
                                        } catch (_: ActivityNotFoundException) {
                                            false
                                        } catch (_: SecurityException) {
                                            false
                                        }
                                        dialMessage = if (launched) null else "无法打开系统电话，请检查权限或 SIM 卡"
                                        if (launched) recentDial = task.phone
                                        CallBridgeService.reportDialResult(context, task.id, task.phone, launched)
                                    }
                                },
                            ) { Text("确认拨号") }
                            OutlinedButton(onClick = {
                                if (DialTaskStore.resolve(task)) dialMessage = "已忽略回拨任务"
                            }) { Text("忽略") }
                        }
                    }
                }
                dialMessage?.let { message -> DutyCard { Text(message) } }

                if (!uiState.permissions.notificationsGranted) {
                    DutyCard {
                        Text("锁屏提醒未开启", style = MaterialTheme.typography.titleMedium)
                        Text("开启通知后，锁屏时可以看到回拨提醒。")
                        OutlinedButton(onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && notifRequestAttempts++ == 0) {
                                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                launchSafely(PermissionChecker.createNotificationSettingsIntent(context), "通知设置")
                            }
                        }) { Text("开启通知") }
                    }
                }
                if (runtime.isServiceRunning && !connected) {
                    DutyCard {
                        Text("暂时无法接收新回拨", style = MaterialTheme.typography.titleMedium)
                        Text("请检查手机网络和工作台连接。")
                        OutlinedButton(onClick = viewModel::reconnectService) { Text("重新连接") }
                    }
                }
                if (recentDial != null || latestRecording != null) {
                    DutyCard {
                        Text("最近电话与录音", style = MaterialTheme.typography.titleMedium)
                        recentDial?.let {
                            Text("已交给系统电话 · $it")
                            Text("通话结果 · 待确认", color = colors.onSurfaceVariant)
                        }
                        latestRecording?.let { record ->
                            val uploadText = when (record.status) {
                                UploadStatus.PENDING -> "待上传"
                                UploadStatus.UPLOADING -> "正在上传"
                                UploadStatus.SUCCESS -> "已上传"
                                UploadStatus.FAILED -> "上传失败"
                            }
                            Text("最近录音 · ${record.phone.ifBlank { record.fileName }}")
                            Text("上传状态 · $uploadText", color = if (record.status == UploadStatus.FAILED) colors.error else colors.onSurfaceVariant)
                            if (record.status == UploadStatus.FAILED) {
                                OutlinedButton(onClick = { viewModel.retryUploadItem(record) }) { Text("重试上传") }
                            }
                        }
                    }
                }

                // 3. 可折叠「待上传 / 失败队列」
                UploadQueueCard(
                    items = uiState.uploadQueue,
                    onRetryItem = viewModel::retryUploadItem,
                    onRetryAll = viewModel::retryAllPendingUploads,
                    onClearCompleted = viewModel::clearCompletedUploads,
                )

                if (runtime.isServiceRunning) {
                    TextButton(
                        onClick = viewModel::toggleService,
                        modifier = Modifier.align(Alignment.End).testTag("service_toggle_button"),
                    ) { Text("结束值班", color = colors.onSurfaceVariant) }
                }

                if (showSettings) {
                    ServiceStatusCard(
                        runtime = runtime,
                        deviceId = uiState.config.deviceId,
                    )
                    ConfigurationCard(
                        config = uiState.config,
                        isServiceRunning = uiState.runtime.isServiceRunning,
                        isTestingConnection = uiState.isTestingConnection,
                        healthCheckResult = uiState.healthCheckResult,
                        onDeviceIdChange = viewModel::updateDeviceId,
                        onServerHostChange = viewModel::updateServerHost,
                        onRecordingDirChange = viewModel::updateRecordingDir,
                        onScanDelayChange = viewModel::updatePostCallScanDelaySec,
                        onHeartbeatIntervalChange = viewModel::updateHeartbeatIntervalSec,
                        onAutoStartBootChange = viewModel::updateAutoStartOnBoot,
                        onTestConnection = viewModel::testConnection,
                        onReconnect = viewModel::reconnectService,
                        onResetDefaults = viewModel::resetConfigDefaults,
                    )

                    // 4. 权限与小米 HyperOS 保活检查清单
                    PermissionChecklistCard(
                        permissions = uiState.permissions,
                        onRequestPhonePermissions = {
                            phoneRequestAttempts++
                            if (phoneRequestAttempts <= 1) {
                                phonePermissionsLauncher.launch(PermissionChecker.PHONE_AND_CALL_LOG_PERMISSIONS)
                            } else {
                                launchSafely(
                                    PermissionChecker.createAppDetailsSettingsIntent(context),
                                    "应用详情设置",
                                )
                            }
                        },
                        onRequestNotificationPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notifRequestAttempts++
                                if (notifRequestAttempts <= 1) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    launchSafely(
                                        PermissionChecker.createNotificationSettingsIntent(context),
                                        "通知设置",
                                    )
                                }
                            } else {
                                launchSafely(
                                    PermissionChecker.createNotificationSettingsIntent(context),
                                    "通知设置",
                                )
                            }
                        },
                        onRequestAllFilesAccess = {
                            launchSafely(
                                PermissionChecker.createAllFilesAccessIntent(context),
                                "所有文件访问权限设置",
                            )
                        },
                        onRequestBatteryOptimization = {
                            launchSafely(
                                PermissionChecker.createIgnoreBatteryOptimizationsIntent(context),
                                "电池优化设置",
                            )
                        },
                        onOpenAppInfoSettings = {
                            launchSafely(
                                PermissionChecker.createAppDetailsSettingsIntent(context),
                                "应用信息页面",
                            )
                        },
                    )

                    // 5. 实时排错日志与手动扫描控制
                    LiveLogConsoleCard(
                        logs = uiState.logs,
                        isScanning = uiState.isScanning,
                        onScanAndUpload = viewModel::scanAndUploadPending,
                        onClearLogs = viewModel::clearLogs,
                    )
                }
            }
        }
    }
}


@Composable
private fun DutyCard(
    prominent: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, if (prominent) Color(0xFFCCE5DD) else colors.outlineVariant),
        colors = CardDefaults.outlinedCardColors(
            containerColor = if (prominent) colors.secondaryContainer else colors.surface,
            contentColor = if (prominent) colors.onSecondaryContainer else colors.onSurface,
        ),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
            content = content,
        )
    }
}
