package com.example.ui

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Icon
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhoneInTalk
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.statusBarsPadding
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
fun CallBridgeScreen(callbackEntry: Long = 0L, viewModel: CallBridgeViewModel = viewModel()) {
    MaterialTheme(colorScheme = DutyPalette) {
        CallBridgeDutyScreen(viewModel, callbackEntry)
    }
}

private enum class PhonePage { DUTY, CALLS, SETTINGS, DIAGNOSTICS, LOGS }

@Composable
private fun CallBridgeDutyScreen(
    viewModel: CallBridgeViewModel,
    callbackEntry: Long,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var page by rememberSaveable { mutableStateOf(PhonePage.DUTY) }
    var settingsParent by rememberSaveable { mutableStateOf(PhonePage.DUTY) }
    var handledEntry by rememberSaveable { androidx.compose.runtime.mutableLongStateOf(0L) }
    val stateHolder = rememberSaveableStateHolder()
    val dialTask by DialTaskStore.pending.collectAsStateWithLifecycle()
    var dialMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var confirmEndDuty by rememberSaveable { mutableStateOf(false) }
    var confirmScan by rememberSaveable { mutableStateOf(false) }
    var recentDial by rememberSaveable { mutableStateOf<String?>(null) }
    var secondsLeft by remember { mutableIntStateOf(0) }
    LaunchedEffect(callbackEntry) {
        if (callbackEntry <= handledEntry) return@LaunchedEffect
        handledEntry = callbackEntry
        page = PhonePage.DUTY
        if (dialTask == null) {
            dialMessage = "回拨任务已过期，请从工作台重新发起"
        }
    }

    fun back() {
        page = when (page) {
            PhonePage.SETTINGS -> settingsParent
            PhonePage.DIAGNOSTICS -> PhonePage.SETTINGS
            PhonePage.LOGS -> PhonePage.DIAGNOSTICS
            else -> PhonePage.DUTY
        }
    }
    BackHandler(enabled = page != PhonePage.DUTY, onBack = ::back)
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

    if (confirmEndDuty) {
        AlertDialog(
            onDismissRequest = { confirmEndDuty = false },
            title = { Text("结束值班？") },
            text = { Text("结束后，这台手机将暂停接收工作台的回拨任务。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmEndDuty = false
                    if (uiState.runtime.isServiceRunning) viewModel.toggleService()
                }) { Text("结束值班") }
            },
            dismissButton = { TextButton(onClick = { confirmEndDuty = false }) { Text("继续值班") } },
        )
    }

    if (confirmScan) {
        AlertDialog(
            onDismissRequest = { confirmScan = false },
            title = { Text("扫描并上传录音") },
            text = { Text("App 将扫描设置中的录音目录。请先确认目录里只有要上传的工作录音。") },
            confirmButton = { TextButton(onClick = {
                confirmScan = false
                viewModel.scanAndUploadPending()
            }) { Text("开始扫描") } },
            dismissButton = { TextButton(onClick = { confirmScan = false }) { Text("取消") } },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp).heightIn(min = 54.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (page != PhonePage.DUTY && page != PhonePage.CALLS) {
                        TextButton(onClick = ::back) { Text("返回") }
                    }
                    Text(
                        when (page) {
                            PhonePage.DUTY -> "值班"
                            PhonePage.CALLS -> "通话"
                            PhonePage.SETTINGS -> "设置"
                            PhonePage.DIAGNOSTICS -> "连接诊断"
                            PhonePage.LOGS -> "运行日志"
                        },
                        modifier = Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    if (page == PhonePage.DUTY || page == PhonePage.CALLS) {
                        TextButton(onClick = {
                            settingsParent = page
                            page = PhonePage.SETTINGS
                        }) { Text("设置") }
                    }
                }
            }
        },
        bottomBar = {
            if (page == PhonePage.DUTY || page == PhonePage.CALLS) {
                Column {
                    if (page == PhonePage.DUTY && uiState.runtime.isServiceRunning) {
                        Surface(color = MaterialTheme.colorScheme.background) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = { confirmEndDuty = true },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("service_toggle_button"),
                                ) { Text("结束值班", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        NavigationBarItem(
                            selected = page == PhonePage.DUTY,
                            onClick = { page = PhonePage.DUTY },
                            icon = { Icon(Icons.Outlined.Badge, contentDescription = null) },
                            label = { Text(if (dialTask == null) "值班" else "值班 · 待回拨") },
                        )
                        NavigationBarItem(
                            selected = page == PhonePage.CALLS,
                            onClick = { page = PhonePage.CALLS },
                            icon = { Icon(Icons.Outlined.PhoneInTalk, contentDescription = null) },
                            label = { Text("通话") },
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            stateHolder.SaveableStateProvider(page.name) {
                val scroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                        .then(if (page == PhonePage.LOGS) Modifier else Modifier.verticalScroll(scroll))
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    val runtime = uiState.runtime
                    val connected = runtime.connectionStatus == ConnectionStatus.CONNECTED
                    val colors = MaterialTheme.colorScheme
                    when (page) {
                        PhonePage.DUTY -> {
                            DutyCard(prominent = connected) {
                                val (statusTitle, statusMessage, statusColor) = when {
                                    !runtime.isServiceRunning -> Triple("未值班", "开始值班后可接收工作台的回拨任务", colors.onSurface)
                                    connected -> Triple("值班中 · 已连接", "可以接收工作台的回拨任务", colors.primary)
                                    runtime.connectionStatus == ConnectionStatus.RECONNECTING ->
                                        Triple("正在重连", "正在尝试恢复工作台连接", DutyWarningText)
                                    else -> Triple("工作台已断开", "暂时无法接收新的回拨任务", colors.error)
                                }
                                Text(
                                    statusTitle,
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = statusColor,
                                )
                                Text(statusMessage, color = colors.onSurfaceVariant)
                                if (runtime.isServiceRunning) {
                                    runtime.networkType?.let {
                                        Text("手机网络 · $it", style = MaterialTheme.typography.bodySmall)
                                    }
                                    val heartbeat = runtime.lastHeartbeatTimeMs
                                    if (connected && heartbeat != null) {
                                        val time = remember(heartbeat) { SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(heartbeat)) }
                                        Text("最近发送心跳 · $time", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                            if (!runtime.isServiceRunning) {
                                DutyCard {
                                    Text("开始值班", style = MaterialTheme.typography.titleMedium)
                                    Text("确认手机已完成工作台配置。")
                                    Button(
                                        onClick = viewModel::toggleService,
                                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("service_toggle_button"),
                                    ) { Text("开始值班") }
                                }
                            } else if (connected && dialTask == null) {
                                DutyCard {
                                    Text("当前回拨", style = MaterialTheme.typography.titleMedium)
                                    Text("暂无待确认任务", style = MaterialTheme.typography.titleLarge)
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
                            val pendingCount = uiState.uploadQueue.count { it.status == UploadStatus.PENDING || it.status == UploadStatus.UPLOADING }
                            val failedCount = uiState.uploadQueue.count { it.status == UploadStatus.FAILED }
                            DutyCard {
                                Text("录音回传", style = MaterialTheme.typography.titleMedium)
                                when {
                                    failedCount > 0 -> Text(
                                        "$failedCount 条上传失败" + if (pendingCount > 0) " · $pendingCount 条待处理" else "",
                                        color = colors.error,
                                    )
                                    pendingCount > 0 -> Text("$pendingCount 条待处理")
                                    else -> Text("暂无待上传或失败的录音", color = colors.onSurfaceVariant)
                                }
                                TextButton(onClick = { page = PhonePage.CALLS }) { Text("查看通话和录音") }
                            }

                        }
                        PhonePage.CALLS -> {
                            recentDial?.let {
                                DutyCard {
                                    Text("最近发起回拨", style = MaterialTheme.typography.titleMedium)
                                    Text(it)
                                    Text("通话结果 · 待确认", color = colors.onSurfaceVariant)
                                }
                            }
                            UploadQueueCard(
                                items = uiState.uploadQueue,
                                onRetryItem = viewModel::retryUploadItem,
                                onRetryAll = viewModel::retryAllPendingUploads,
                                onClearCompleted = viewModel::clearCompletedUploads,
                                alwaysExpanded = true,
                            )
                            OutlinedButton(
                                onClick = { confirmScan = true },
                                enabled = !uiState.isScanning,
                                modifier = Modifier.fillMaxWidth().testTag("scan_upload_button"),
                            ) { Text(if (uiState.isScanning) "正在扫描…" else "扫描并上传待传") }
                        }
                        PhonePage.SETTINGS -> {
                            ConfigurationCard(
                                config = uiState.config,
                                isServiceRunning = uiState.runtime.isServiceRunning,
                                isTestingConnection = uiState.isTestingConnection,
                                healthCheckResult = uiState.healthCheckResult,
                                onDeviceIdChange = viewModel::updateDeviceId,
                                onServerHostChange = viewModel::updateServerHost,
                                onApiKeyChange = viewModel::updateApiKey,
                                onRecordingDirChange = viewModel::updateRecordingDir,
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

                            OutlinedButton(
                                onClick = { page = PhonePage.DIAGNOSTICS },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("连接诊断与高级设置") }
                        }
                        PhonePage.DIAGNOSTICS -> {
                            ServiceStatusCard(runtime = runtime, deviceId = uiState.config.deviceId)
                            AdvancedPhoneSettings(
                                config = uiState.config,
                                onScanDelayChange = viewModel::updatePostCallScanDelaySec,
                                onHeartbeatIntervalChange = viewModel::updateHeartbeatIntervalSec,
                                onAutoStartBootChange = viewModel::updateAutoStartOnBoot,
                            )
                            OutlinedButton(
                                onClick = { page = PhonePage.LOGS },
                                modifier = Modifier.fillMaxWidth(),
                            ) { Text("查看运行日志") }
                        }
                        PhonePage.LOGS -> {
                            LiveLogConsoleCard(
                                logs = uiState.logs,
                                onClearLogs = viewModel::clearLogs,
                            )
                        }
                    }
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
