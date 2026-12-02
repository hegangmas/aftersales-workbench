package com.example.data

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class CallBridgeConfig(
    val deviceId: String = DEFAULT_DEVICE_ID,
    val serverHost: String = DEFAULT_SERVER_HOST,
    val recordingDir: String = DEFAULT_RECORDING_DIR,
    val postCallScanDelaySec: Int = DEFAULT_POST_CALL_SCAN_DELAY_SEC,
    val heartbeatIntervalSec: Int = DEFAULT_HEARTBEAT_INTERVAL_SEC,
    val autoStartOnBoot: Boolean = DEFAULT_AUTO_START_ON_BOOT,
    val apiKey: String = "",
) {
    fun authHeaderValue(): String? = apiKey.trim().takeIf { it.isNotEmpty() }
    private fun endpoint(path: String): HttpUrl.Builder? {
        val address = serverHost.trim()
        if (address.isEmpty()) return null
        val httpAddress = when {
            address.startsWith("wss://", ignoreCase = true) -> "https://" + address.substring(6)
            address.startsWith("ws://", ignoreCase = true) -> "http://" + address.substring(5)
            "://" in address -> address
            else -> "http://$address"
        }
        val base = httpAddress.toHttpUrlOrNull() ?: return null
        if (base.query != null || base.fragment != null || base.username.isNotEmpty() || base.password.isNotEmpty()) {
            return null
        }
        return base.newBuilder().encodedPath(base.encodedPath.trimEnd('/') + "/" + path)
    }

    fun buildWebSocketUrl(): String {
        val connection = endpoint("ws")
            ?.addQueryParameter("deviceId", deviceId.trim().ifBlank { DEFAULT_DEVICE_ID })
            ?.build() ?: return ""
        return if (connection.isHttps) {
            connection.toString().replaceFirst("https://", "wss://")
        } else {
            connection.toString().replaceFirst("http://", "ws://")
        }
    }

    fun buildUploadUrl(): String = endpoint("api/upload")?.build()?.toString().orEmpty()

    fun buildHealthUrl(): String = endpoint("health")?.build()?.toString().orEmpty()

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
