package com.example.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

object CallBridgePrefs {
    private const val PREFS_NAME = "callbridge_enterprise_prefs"
    private const val KEY_DEVICE_ID = "device_id"
    private const val KEY_SERVER_HOST = "server_host"
    private const val KEY_API_KEY = "api_key"
    private const val KEY_LEGACY_WS_URL = "ws_url"
    private const val KEY_RECORDING_DIR = "recording_dir"
    private const val KEY_SCAN_DELAY_SEC = "post_call_scan_delay_sec"
    private const val KEY_HEARTBEAT_SEC = "heartbeat_interval_sec"
    private const val KEY_AUTO_START_BOOT = "auto_start_on_boot"
    private const val KEY_UPLOADED_FILES = "uploaded_recording_files"

    private val lock = Any()
    private val _configFlow = MutableStateFlow(CallBridgeConfig())
    val configFlow: StateFlow<CallBridgeConfig> = _configFlow.asStateFlow()

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun init(context: Context) {
        val loaded = loadConfig(context)
        _configFlow.value = loaded
        ServiceStateHolder.updateUploadedTotal(getUploadedCount(context))
        UploadQueueStore.init(context)
    }

    fun loadConfig(context: Context): CallBridgeConfig {
        val p = prefs(context)
        // Migrate legacy ws_url smoothly if server_host was not saved yet
        val savedHost = p.getString(KEY_SERVER_HOST, null) ?: run {
            val legacyWs = p.getString(KEY_LEGACY_WS_URL, null)
            if (!legacyWs.isNullOrBlank()) {
                legacyWs.trim()
                    .removePrefix("ws://")
                    .removePrefix("wss://")
                    .removePrefix("http://")
                    .removePrefix("https://")
                    .substringBefore("/")
                    .ifBlank { CallBridgeConfig.DEFAULT_SERVER_HOST }
            } else {
                CallBridgeConfig.DEFAULT_SERVER_HOST
            }
        }

        val scanDelay = p.getInt(KEY_SCAN_DELAY_SEC, CallBridgeConfig.DEFAULT_POST_CALL_SCAN_DELAY_SEC)
            .coerceIn(CallBridgeConfig.MIN_SCAN_DELAY_SEC, CallBridgeConfig.MAX_SCAN_DELAY_SEC)
        val heartbeatSec = p.getInt(KEY_HEARTBEAT_SEC, CallBridgeConfig.DEFAULT_HEARTBEAT_INTERVAL_SEC)
            .coerceIn(CallBridgeConfig.MIN_HEARTBEAT_SEC, CallBridgeConfig.MAX_HEARTBEAT_SEC)
        val autoStart = p.getBoolean(KEY_AUTO_START_BOOT, CallBridgeConfig.DEFAULT_AUTO_START_ON_BOOT)
        val deviceId = synchronized(lock) {
            p.getString(KEY_DEVICE_ID, null) ?: run {
                val generated = "phone_" + UUID.randomUUID().toString().replace("-", "").take(6)
                p.edit().putString(KEY_DEVICE_ID, generated).apply()
                generated
            }
        }
        val apiKey = p.getString(KEY_API_KEY, "") ?: ""

        return CallBridgeConfig(
            deviceId = deviceId,
            serverHost = savedHost,
            recordingDir = p.getString(KEY_RECORDING_DIR, CallBridgeConfig.DEFAULT_RECORDING_DIR)
                ?: CallBridgeConfig.DEFAULT_RECORDING_DIR,
            postCallScanDelaySec = scanDelay,
            heartbeatIntervalSec = heartbeatSec,
            autoStartOnBoot = autoStart,
            apiKey = apiKey,
        )
    }

    fun saveConfig(context: Context, config: CallBridgeConfig) {
        val clamped = config.copy(
            postCallScanDelaySec = config.postCallScanDelaySec.coerceIn(
                CallBridgeConfig.MIN_SCAN_DELAY_SEC,
                CallBridgeConfig.MAX_SCAN_DELAY_SEC,
            ),
            heartbeatIntervalSec = config.heartbeatIntervalSec.coerceIn(
                CallBridgeConfig.MIN_HEARTBEAT_SEC,
                CallBridgeConfig.MAX_HEARTBEAT_SEC,
            ),
        )
        prefs(context).edit()
            .putString(KEY_DEVICE_ID, clamped.deviceId)
            .putString(KEY_SERVER_HOST, clamped.serverHost)
            .putString(KEY_API_KEY, clamped.apiKey)
            .putString(KEY_RECORDING_DIR, clamped.recordingDir)
            .putInt(KEY_SCAN_DELAY_SEC, clamped.postCallScanDelaySec)
            .putInt(KEY_HEARTBEAT_SEC, clamped.heartbeatIntervalSec)
            .putBoolean(KEY_AUTO_START_BOOT, clamped.autoStartOnBoot)
            .apply()
        _configFlow.value = clamped
    }

    fun resetDefaults(context: Context): CallBridgeConfig {
        val current = loadConfig(context)
        val defaults = CallBridgeConfig(
            deviceId = current.deviceId,
            apiKey = "",
        )
        saveConfig(context, defaults)
        return defaults
    }

    fun isFileUploaded(context: Context, fileName: String): Boolean {
        synchronized(lock) {
            val uploaded = prefs(context).getStringSet(KEY_UPLOADED_FILES, emptySet()).orEmpty()
            return uploaded.contains(fileName)
        }
    }

    fun markFileUploaded(context: Context, fileName: String): Int {
        synchronized(lock) {
            val p = prefs(context)
            val current = p.getStringSet(KEY_UPLOADED_FILES, emptySet()).orEmpty().toMutableSet()
            current.add(fileName)
            p.edit().putStringSet(KEY_UPLOADED_FILES, current).apply()
            val total = current.size
            ServiceStateHolder.updateUploadedTotal(total)
            return total
        }
    }

    fun getUploadedCount(context: Context): Int {
        synchronized(lock) {
            return prefs(context).getStringSet(KEY_UPLOADED_FILES, emptySet()).orEmpty().size
        }
    }
}
