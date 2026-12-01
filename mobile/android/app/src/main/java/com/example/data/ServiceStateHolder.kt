package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class ConnectionStatus {
    DISCONNECTED,
    RECONNECTING,
    CONNECTED,
}

data class BridgeRuntimeState(
    val isServiceRunning: Boolean = false,
    val connectionStatus: ConnectionStatus = ConnectionStatus.DISCONNECTED,
    val activeCallState: String = "IDLE",
    val reconnectAttempt: Int = 0,
    val totalReconnectCount: Int = 0,
    val networkType: String? = null,
    val lastDisconnectReason: String? = null,
    val lastHeartbeatTimeMs: Long? = null,
    val uploadedTotal: Int = 0,
    val pendingUploads: Int = 0,
    val batteryLevel: Int = -1,
    val isCharging: Boolean = false,
)

object ServiceStateHolder {
    private val _state = MutableStateFlow(BridgeRuntimeState())
    val state: StateFlow<BridgeRuntimeState> = _state.asStateFlow()

    fun updateServiceRunning(running: Boolean) {
        _state.update {
            it.copy(
                isServiceRunning = running,
                networkType = if (running) it.networkType else null,
                connectionStatus = if (running) it.connectionStatus else ConnectionStatus.DISCONNECTED,
                reconnectAttempt = if (running) it.reconnectAttempt else 0,
            )
        }
    }

    fun updateConnectionStatus(status: ConnectionStatus, attempt: Int = 0) {
        _state.update {
            it.copy(
                connectionStatus = status,
                reconnectAttempt = attempt,
            )
        }
    }

    fun incrementTotalReconnectCount() {
        _state.update { it.copy(totalReconnectCount = it.totalReconnectCount + 1) }
    }

    fun updateNetworkType(networkType: String) {
        _state.update { it.copy(networkType = networkType) }
    }

    fun updateLastDisconnectReason(reason: String) {
        _state.update { it.copy(lastDisconnectReason = reason) }
    }

    fun updateLastHeartbeat(timestampMs: Long) {
        _state.update { it.copy(lastHeartbeatTimeMs = timestampMs) }
    }

    fun updateCallState(callState: String) {
        _state.update { it.copy(activeCallState = callState) }
    }

    fun updateUploadedTotal(total: Int) {
        _state.update { it.copy(uploadedTotal = total) }
    }

    fun updatePendingUploads(count: Int) {
        _state.update { it.copy(pendingUploads = count.coerceAtLeast(0)) }
    }

    fun updateBattery(level: Int, isCharging: Boolean) {
        _state.update {
            it.copy(
                batteryLevel = level,
                isCharging = isCharging,
            )
        }
    }
}
