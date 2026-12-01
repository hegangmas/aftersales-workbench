package com.example.data

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

data class CallBridgeConfig(
    val deviceId: String = DEFAULT_DEVICE_ID,
    val serverHost: String = DEFAULT_SERVER_HOST,
    val recordingDir: String = DEFAULT_RECORDING_DIR,
    val postCallScanDelaySec: Int = DEFAULT_POST_CALL_SCAN_DELAY_SEC,
    val heartbeatIntervalSec: Int = DEFAULT_HEARTBEAT_INTERVAL_SEC,
    val autoStartOnBoot: Boolean = DEFAULT_AUTO_START_ON_BOOT,
) {
    /**
     * Normalizes user-entered server address (e.g. "192.168.1.100:8000" or pasted "http://192.168.1.100:8000/")
     * into a clean host[:port] authority string.
     */
    fun normalizedHost(): String {
        return serverHost.trim()
            .removePrefix("ws://")
            .removePrefix("wss://")
            .removePrefix("http://")
            .removePrefix("https://")
            .substringBefore("/")
            .trimEnd('/')
    }

    fun buildWebSocketUrl(): String {
        val host = normalizedHost()
        if (host.isBlank()) return ""
        val safeDeviceId = deviceId.trim().ifBlank { DEFAULT_DEVICE_ID }
        val encodedId = URLEncoder.encode(safeDeviceId, StandardCharsets.UTF_8.name())
        return "ws://$host/ws?deviceId=$encodedId"
    }

    fun buildUploadUrl(): String {
        val host = normalizedHost()
        if (host.isBlank()) return ""
        return "http://$host/api/upload"
    }

    fun buildHealthUrl(): String {
        val host = normalizedHost()
        if (host.isBlank()) return ""
        return "http://$host/health"
    }

    companion object {
        const val DEFAULT_DEVICE_ID = "agent_01"
        const val DEFAULT_SERVER_HOST = "192.168.1.100:8000"
        const val DEFAULT_RECORDING_DIR = "/storage/emulated/0/MIUI/sound_recorder/call_rec"
        const val DEFAULT_POST_CALL_SCAN_DELAY_SEC = 3
        const val MIN_SCAN_DELAY_SEC = 1
        const val MAX_SCAN_DELAY_SEC = 10
        const val DEFAULT_HEARTBEAT_INTERVAL_SEC = 20
        const val MIN_HEARTBEAT_SEC = 5
        const val MAX_HEARTBEAT_SEC = 120
        const val DEFAULT_AUTO_START_ON_BOOT = true
    }
}
