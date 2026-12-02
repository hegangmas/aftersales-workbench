package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.DeviceTelemetry
import com.example.core.HealthCheckResult
import com.example.core.HealthChecker
import com.example.core.RecordingScanner
import com.example.data.BridgeRuntimeState
import com.example.data.CallBridgeConfig
import com.example.data.CallBridgePrefs
import com.example.data.EventLogStore
import com.example.data.LogEntry
import com.example.data.ServiceStateHolder
import com.example.data.UploadQueueItem
import com.example.data.UploadQueueStore
import com.example.permissions.PermissionChecker
import com.example.permissions.PermissionChecklistState
import com.example.service.CallBridgeService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class CallBridgeUiState(
    val config: CallBridgeConfig = CallBridgeConfig(),
    val runtime: BridgeRuntimeState = BridgeRuntimeState(),
    val permissions: PermissionChecklistState = PermissionChecklistState(),
    val uploadQueue: List<UploadQueueItem> = emptyList(),
    val logs: List<LogEntry> = emptyList(),
    val isScanning: Boolean = false,
    val isTestingConnection: Boolean = false,
    val healthCheckResult: HealthCheckResult? = null,
)

private data class TransientActionState(
    val isScanning: Boolean = false,
    val isTestingConnection: Boolean = false,
    val healthCheckResult: HealthCheckResult? = null,
)

class CallBridgeViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val _permissions = MutableStateFlow(PermissionChecker.checkAll(appContext))
    private val _actions = MutableStateFlow(TransientActionState())

    init {
        CallBridgePrefs.init(appContext)
        DeviceTelemetry.readBattery(appContext)
    }

    val uiState: StateFlow<CallBridgeUiState> = combine(
        CallBridgePrefs.configFlow,
        ServiceStateHolder.state,
        _permissions,
        UploadQueueStore.items,
        combine(EventLogStore.logs, _actions) { logs, actions -> logs to actions },
    ) { config, runtime, permissions, queue, (logs, actions) ->
        CallBridgeUiState(
            config = config,
            runtime = runtime,
            permissions = permissions,
            uploadQueue = queue,
            logs = logs,
            isScanning = actions.isScanning,
            isTestingConnection = actions.isTestingConnection,
            healthCheckResult = actions.healthCheckResult,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = CallBridgeUiState(
            config = CallBridgePrefs.loadConfig(appContext),
            runtime = ServiceStateHolder.state.value,
            permissions = _permissions.value,
            uploadQueue = UploadQueueStore.items.value,
            logs = EventLogStore.logs.value,
        ),
    )

    fun refreshPermissionsAndTelemetry() {
        _permissions.value = PermissionChecker.checkAll(appContext)
        DeviceTelemetry.readBattery(appContext)
    }

    fun updateDeviceId(value: String) {
        val updated = CallBridgePrefs.configFlow.value.copy(deviceId = value)
        CallBridgePrefs.saveConfig(appContext, updated)
    }

    fun updateServerHost(value: String) {
        val updated = CallBridgePrefs.configFlow.value.copy(serverHost = value)
        CallBridgePrefs.saveConfig(appContext, updated)
        if (_actions.value.healthCheckResult != null) {
            _actions.value = _actions.value.copy(healthCheckResult = null)
        }
    }

    fun updateApiKey(value: String) {
        val updated = CallBridgePrefs.configFlow.value.copy(apiKey = value)
        CallBridgePrefs.saveConfig(appContext, updated)
    }

    fun updateRecordingDir(value: String) {
        val updated = CallBridgePrefs.configFlow.value.copy(recordingDir = value)
        CallBridgePrefs.saveConfig(appContext, updated)
    }

    fun updatePostCallScanDelaySec(seconds: Int) {
        val clamped = seconds.coerceIn(
            CallBridgeConfig.MIN_SCAN_DELAY_SEC,
            CallBridgeConfig.MAX_SCAN_DELAY_SEC,
        )
        val updated = CallBridgePrefs.configFlow.value.copy(postCallScanDelaySec = clamped)
        CallBridgePrefs.saveConfig(appContext, updated)
    }

    fun updateHeartbeatIntervalSec(seconds: Int) {
        val clamped = seconds.coerceIn(
            CallBridgeConfig.MIN_HEARTBEAT_SEC,
            CallBridgeConfig.MAX_HEARTBEAT_SEC,
        )
        val updated = CallBridgePrefs.configFlow.value.copy(heartbeatIntervalSec = clamped)
        CallBridgePrefs.saveConfig(appContext, updated)
    }

    fun updateAutoStartOnBoot(enabled: Boolean) {
        val updated = CallBridgePrefs.configFlow.value.copy(autoStartOnBoot = enabled)
        CallBridgePrefs.saveConfig(appContext, updated)
        EventLogStore.info(if (enabled) "已开启「开机自动启动服务」" else "已关闭「开机自动启动服务」")
    }

    fun resetConfigDefaults() {
        CallBridgePrefs.resetDefaults(appContext)
        _actions.value = _actions.value.copy(healthCheckResult = null)
        EventLogStore.info("已恢复默认局域网工作台与 HyperOS 配置")
    }

    fun testConnection() {
        if (_actions.value.isTestingConnection) return
        viewModelScope.launch {
            _actions.value = _actions.value.copy(isTestingConnection = true)
            try {
                val result = HealthChecker.testConnection(CallBridgePrefs.configFlow.value)
                _actions.value = _actions.value.copy(healthCheckResult = result)
            } finally {
                _actions.value = _actions.value.copy(isTestingConnection = false)
            }
        }
    }

    fun toggleService() {
        if (ServiceStateHolder.state.value.isServiceRunning) {
            CallBridgeService.stop(appContext)
        } else {
            CallBridgeService.start(appContext)
        }
    }

    fun reconnectService() {
        if (ServiceStateHolder.state.value.isServiceRunning) {
            CallBridgeService.reconnect(appContext)
        }
    }

    fun scanAndUploadPending() {
        if (_actions.value.isScanning) return
        viewModelScope.launch {
            _actions.value = _actions.value.copy(isScanning = true)
            try {
                EventLogStore.info("开始手动扫描系统录音目录…")
                RecordingScanner.scanAndEnqueue(
                    context = appContext,
                    delayBeforeScanMs = 0L,
                    recentWindowMs = null,
                    triggerSource = "手动扫描",
                    verboseEmptyLog = true,
                )
            } finally {
                _actions.value = _actions.value.copy(isScanning = false)
            }
        }
    }

    fun retryUploadItem(item: UploadQueueItem) {
        RecordingScanner.retryItem(appContext, item)
    }

    fun retryAllPendingUploads() {
        val count = RecordingScanner.retryAllPending(appContext, reason = "手动全部重试")
        if (count == 0) {
            EventLogStore.info("当前没有待重试的录音任务")
        }
    }

    fun clearCompletedUploads() {
        UploadQueueStore.clearCompleted(appContext)
        EventLogStore.info("已清理队列中已上传成功的记录")
    }

    fun clearLogs() {
        EventLogStore.clear()
    }

    fun logPermissionEvent(message: String) {
        EventLogStore.info(message)
    }
}
