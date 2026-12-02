package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import android.telecom.TelecomManager
import com.example.core.RecordingScanner
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.DeviceTelemetry
import com.example.core.HttpClients
import com.example.data.CallBridgePrefs
import com.example.data.ConnectionStatus
import com.example.data.DialTaskStore
import com.example.data.EventLogStore
import com.example.data.ServiceStateHolder
import com.example.data.UploadQueueStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class CallBridgeService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val isStopping = AtomicBoolean(false)
    private val reconnectAttempts = AtomicInteger(0)
    private val hasConnectedOnce = AtomicBoolean(false)
    private val networkWasLost = AtomicBoolean(false)

    @Volatile
    private var webSocket: WebSocket? = null
    private var heartbeatJob: Job? = null
    private var reconnectJob: Job? = null

    private var telephonyManager: TelephonyManager? = null
    private var telephonyCallback: TelephonyCallback? = null

    @Suppress("DEPRECATION")
    private var legacyPhoneStateListener: PhoneStateListener? = null
    private var phoneStateReceiver: BroadcastReceiver? = null

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    private data class WorkCall(val phone: String, val direction: String, val startedAt: Long)

    private val callStateLock = Any()
    private var workCall: WorkCall? = null
    private var lastControlTask: String? = null
    private var lastCallState: Int = TelephonyManager.CALL_STATE_IDLE
    private var hasInitializedCallState = false

    @Volatile
    private var latestIncomingNumber: String = ""

    override fun onCreate() {
        super.onCreate()
        CallBridgePrefs.init(applicationContext)
        createNotificationChannel()
        serviceScope.launch {
            DialTaskStore.pending.collectLatest { task ->
                val runtime = ServiceStateHolder.state.value
                if (runtime.isServiceRunning && !isStopping.get()) {
                    updateNotification(runtime.connectionStatus, runtime.reconnectAttempt)
                }
                if (task != null) {
                    delay(DialTaskStore.remainingMs(task))
                    val latest = ServiceStateHolder.state.value
                    if (latest.isServiceRunning && !isStopping.get()) {
                        updateNotification(latest.connectionStatus, latest.reconnectAttempt)
                    }
                }
            }
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        ServiceStateHolder.updateLastDisconnectReason("系统已结束后台值班，请打开 App 重新开始")
        stopSelf()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DIAL_RESULT -> {
                val taskId = intent.getStringExtra("taskId").orEmpty()
                val phone = intent.getStringExtra("phone").orEmpty()
                val sent = intent.getBooleanExtra("launched", false)
                if (sent && phone.isNotBlank()) synchronized(callStateLock) {
                    if (lastCallState != TelephonyManager.CALL_STATE_RINGING && workCall == null) {
                        workCall = WorkCall(phone, "outgoing", System.currentTimeMillis())
                    }
                }
                sendJson(JSONObject().apply {
                    put("event", if (sent) "dial_ack" else "dial_failed")
                    put("taskId", taskId)
                    put("phone", phone)
                })
                return START_STICKY
            }
            ACTION_STOP -> {
                EventLogStore.info("用户请求停止桥接服务")
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_RECONNECT -> {
                EventLogStore.info("按最新配置重新连接 WebSocket…")
                reconnectAttempts.set(0)
                disconnectWebSocket(normalClose = true)
                connectWebSocket()
                return START_STICKY
            }
        }

        isStopping.set(false)
        ServiceStateHolder.updateServiceRunning(true)
        ServiceStateHolder.updateConnectionStatus(ConnectionStatus.RECONNECTING, 0)
        DeviceTelemetry.readBattery(applicationContext)

        val notification = buildNotification(ConnectionStatus.RECONNECTING, 0)
        startForegroundCompat(notification)

        registerCallMonitoring()
        registerNetworkCallback()

        if (webSocket == null && reconnectJob?.isActive != true) {
            EventLogStore.info("CallBridge 前台服务已启动")
            connectWebSocket()
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isStopping.set(true)
        DialTaskStore.pending.value?.let(DialTaskStore::resolve)
        heartbeatJob?.cancel()
        reconnectJob?.cancel()
        disconnectWebSocket(normalClose = true)
        unregisterCallMonitoring()
        unregisterNetworkCallback()
        ServiceStateHolder.updateServiceRunning(false)
        ServiceStateHolder.updateConnectionStatus(ConnectionStatus.DISCONNECTED, 0)
        EventLogStore.info("CallBridge 前台服务已停止")
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startForegroundCompat(notification: Notification) {
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(status: ConnectionStatus, attempt: Int = 0) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(status, attempt))
    }

    private fun buildNotification(status: ConnectionStatus, attempt: Int): Notification {
        val config = CallBridgePrefs.loadConfig(applicationContext)
        val deviceId = config.deviceId.ifBlank { "agent_01" }

        val statusLabel = when (status) {
            ConnectionStatus.CONNECTED -> getString(R.string.status_connected)
            ConnectionStatus.RECONNECTING -> getString(R.string.status_reconnecting)
            ConnectionStatus.DISCONNECTED -> getString(R.string.status_disconnected)
        }

        val pending = DialTaskStore.pending.value
        val hasPending = pending != null && DialTaskStore.remainingMs(pending) > 0L
        val contentText = if (hasPending) {
            "有待回拨任务，打开 App 确认"
        } else when (status) {
            ConnectionStatus.CONNECTED -> getString(R.string.notif_text_connected, deviceId)
            ConnectionStatus.RECONNECTING -> getString(
                R.string.notif_text_reconnecting,
                deviceId,
                attempt.coerceAtLeast(1),
            )
            ConnectionStatus.DISCONNECTED -> getString(R.string.notif_text_disconnected, deviceId)
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (hasPending) action = MainActivity.ACTION_OPEN_CALLBACK
        }
        val openPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val stopIntent = Intent(this, CallBridgeService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPendingIntent = PendingIntent.getService(
            this,
            1,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_callbridge)
            .setContentTitle(getString(R.string.notif_title, statusLabel))
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPendingIntent)
            .addAction(0, getString(R.string.notif_action_stop), stopPendingIntent)
            .build()
    }

    private fun registerNetworkCallback() {
        if (networkCallback != null) return
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        connectivityManager = cm

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (isStopping.get()) return
                val wasLost = networkWasLost.getAndSet(false)
                val status = ServiceStateHolder.state.value.connectionStatus

                if (wasLost || status != ConnectionStatus.CONNECTED) {
                    EventLogStore.ws("检测到网络恢复连通，重置退避计时并立即重连 WebSocket…")
                    reconnectAttempts.set(0)
                    reconnectJob?.cancel()
                    serviceScope.launch {
                        if (!isStopping.get() && ServiceStateHolder.state.value.connectionStatus != ConnectionStatus.CONNECTED) {
                            connectWebSocket()
                        }
                    }
                }
            }

            override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                if (isStopping.get()) return
                val transport = when {
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN"
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "移动网络"
                    capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "有线网络"
                    else -> "其他网络"
                }
                ServiceStateHolder.updateNetworkType(transport)
            }

            override fun onLost(network: Network) {
                if (isStopping.get()) return
                ServiceStateHolder.updateNetworkType("未连接")
                networkWasLost.set(true)
                EventLogStore.warn("检测到网络连接中断，等待网络恢复…")
            }
        }

        try {
            cm.registerDefaultNetworkCallback(callback)
            networkCallback = callback
            EventLogStore.info("已启用网络状态监听（断网恢复秒级重连）")
        } catch (t: Throwable) {
            EventLogStore.warn("网络监听注册失败：${t.message}")
        }
    }

    private fun unregisterNetworkCallback() {
        val cm = connectivityManager
        val cb = networkCallback
        if (cm != null && cb != null) {
            try {
                cm.unregisterNetworkCallback(cb)
            } catch (_: Throwable) {
                // Ignore
            }
        }
        networkCallback = null
        connectivityManager = null
    }

    private fun connectWebSocket() {
        if (isStopping.get()) return
        reconnectJob?.cancel()

        val config = CallBridgePrefs.loadConfig(applicationContext)
        val fullUrl = config.buildWebSocketUrl()

        if (fullUrl.isBlank()) {
            EventLogStore.error("服务器地址为空，请填写「服务器地址」后再启动服务")
            setStatus(ConnectionStatus.DISCONNECTED, 0)
            return
        }

        val request = try {
            Request.Builder().url(fullUrl).apply {
                config.authHeaderValue()?.let { key ->
                    header("X-API-Key", key)
                }
            }.build()
        } catch (iae: IllegalArgumentException) {
            EventLogStore.error("WebSocket 地址格式无效（$fullUrl）：${iae.message}")
            setStatus(ConnectionStatus.DISCONNECTED, 0)
            return
        }

        setStatus(ConnectionStatus.RECONNECTING, reconnectAttempts.get())
        EventLogStore.ws("正在连接 -> $fullUrl")

        disconnectWebSocket(normalClose = false)
        webSocket = HttpClients.wsClient.newWebSocket(request, createSocketListener())
    }

    private fun createSocketListener(): WebSocketListener = object : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            if (isStopping.get()) {
                webSocket.close(1000, "服务正在停止")
                return
            }
            if (hasConnectedOnce.getAndSet(true)) {
                ServiceStateHolder.incrementTotalReconnectCount()
            }
            reconnectAttempts.set(0)
            setStatus(ConnectionStatus.CONNECTED, 0)
            EventLogStore.ws("WebSocket 已连接（HTTP ${response.code}）")
            startHeartbeatLoop()
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            EventLogStore.ws("收到消息 <- $text")
            handleIncomingMessage(text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            EventLogStore.ws("连接关闭中 ($code)：${reason.ifBlank { "服务端主动断开" }}")
            webSocket.close(1000, null)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (this@CallBridgeService.webSocket !== webSocket) return
            heartbeatJob?.cancel()
            this@CallBridgeService.webSocket = null
            ServiceStateHolder.updateLastDisconnectReason("连接关闭 ($code)：${reason.ifBlank { "已关闭" }}")
            EventLogStore.ws("连接已断开 ($code)：${reason.ifBlank { "已关闭" }}")
            if (!isStopping.get()) {
                scheduleReconnect()
            } else {
                setStatus(ConnectionStatus.DISCONNECTED, 0)
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (this@CallBridgeService.webSocket !== webSocket) return
            heartbeatJob?.cancel()
            this@CallBridgeService.webSocket = null
            val failure = if (response?.code == 401) {
                "服务端鉴权失败（HTTP 401），请核对接口密钥（X-API-Key）"
            } else {
                val httpHint = response?.let { " [HTTP ${it.code}]" }.orEmpty()
                "WebSocket 连接失败$httpHint：${t.javaClass.simpleName}"
            }
            ServiceStateHolder.updateLastDisconnectReason(failure)
            EventLogStore.error(failure)
            if (!isStopping.get()) {
                scheduleReconnect()
            } else {
                setStatus(ConnectionStatus.DISCONNECTED, 0)
            }
        }
    }

    private fun startHeartbeatLoop() {
        heartbeatJob?.cancel()
        heartbeatJob = serviceScope.launch {
            while (isActive && !isStopping.get()) {
                val config = CallBridgePrefs.loadConfig(applicationContext)
                val intervalMs = config.heartbeatIntervalSec.coerceAtLeast(5) * 1_000L
                delay(intervalMs)
                if (isStopping.get()) break

                val latestConfig = CallBridgePrefs.loadConfig(applicationContext)
                val battery = DeviceTelemetry.readBattery(applicationContext)
                val pendingUploads = UploadQueueStore.getPendingCount(applicationContext)
                val now = System.currentTimeMillis()

                val payload = JSONObject().apply {
                    put("event", "ping")
                    put("remoteCallControl", canControlCalls())
                    put("deviceId", latestConfig.deviceId.trim())
                    put("timestamp", now)
                    put("batteryLevel", battery.level)
                    put("isCharging", battery.isCharging)
                    put("pendingUploads", pendingUploads)
                }.toString()

                val sent = webSocket?.send(payload) ?: false
                if (sent) {
                    ServiceStateHolder.updateLastHeartbeat(now)
                    EventLogStore.ws("心跳发送 -> $payload")
                } else {
                    ServiceStateHolder.updateLastDisconnectReason("心跳发送失败")
                    EventLogStore.warn("心跳发送失败，触发自动重连")
                    scheduleReconnect()
                    break
                }
            }
        }
    }

    private fun scheduleReconnect() {
        if (isStopping.get()) return
        reconnectJob?.cancel()
        val attempt = reconnectAttempts.incrementAndGet()
        val backoffSec = (INITIAL_BACKOFF_SEC * (1L shl (attempt - 1).coerceAtMost(4)))
            .coerceAtMost(MAX_BACKOFF_SEC)
        setStatus(ConnectionStatus.RECONNECTING, attempt)
        EventLogStore.ws("将在 ${backoffSec} 秒后重试连接（第 $attempt 次）…")

        reconnectJob = serviceScope.launch {
            delay(backoffSec * 1_000L)
            if (!isStopping.get()) {
                connectWebSocket()
            }
        }
    }

    private fun disconnectWebSocket(normalClose: Boolean) {
        heartbeatJob?.cancel()
        val current = webSocket
        webSocket = null
        if (current != null) {
            if (normalClose) {
                current.close(1000, "客户端关闭")
            } else {
                current.cancel()
            }
        }
    }

    private fun sendJson(payload: JSONObject) {
        val raw = payload.toString()
        val socket = webSocket
        if (socket != null && socket.send(raw)) {
            EventLogStore.ws("发送消息 -> $raw")
        } else {
            EventLogStore.warn("未发送（WebSocket 未连接）：$raw")
        }
    }

    private fun handleIncomingMessage(raw: String) {
        val json = try {
            JSONObject(raw)
        } catch (_: Throwable) {
            EventLogStore.warn("忽略非 JSON 消息：${raw.take(120)}")
            return
        }

        val action = json.optString("action", "")
        if (action == "answer" || action == "hangup") {
            val taskId = json.optString("taskId")
            if (taskId.isNotBlank()) handleCallControl(action, taskId)
            return
        }
        if (action == "dial") {
            val phone = json.optString("phone", "").trim()
            val taskId = json.optString("taskId", "").trim()
            if (phone.isBlank()) {
                EventLogStore.warn("拨号指令缺少号码字段（taskId=$taskId）")
                return
            }
            if (!isStopping.get() && DialTaskStore.offer(applicationContext, taskId, phone)) {
                EventLogStore.info("收到回拨任务，等待手机确认")
            }
        }
    }

    private fun canControlCalls(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED

    @Suppress("DEPRECATION")
    @SuppressLint("MissingPermission")
    private fun handleCallControl(action: String, taskId: String) {
        val accepted = synchronized(callStateLock) {
            if (lastControlTask == taskId) return
            lastControlTask = taskId
            val stateAllows = if (action == "answer") {
                lastCallState == TelephonyManager.CALL_STATE_RINGING
            } else lastCallState == TelephonyManager.CALL_STATE_OFFHOOK
            if (!canControlCalls() || !stateAllows || workCall == null) false
            else runCatching {
                val telecom = getSystemService(TelecomManager::class.java) ?: return@runCatching false
                if (action == "answer") {
                    telecom.acceptRingingCall()
                    true
                } else telecom.endCall()
            }.getOrDefault(false)
        }
        sendJson(JSONObject().apply {
            put("event", "call_control_result")
            put("taskId", taskId)
            put("action", action)
            put("accepted", accepted)
        })
    }

    private fun registerCallMonitoring() {
        val hasPhoneState = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_PHONE_STATE,
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPhoneState) {
            EventLogStore.warn("未授予「电话状态」权限，通话状态上报暂未启用")
            return
        }

        if (telephonyManager != null) return

        val tm = getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        if (tm == null) {
            EventLogStore.warn("当前设备不支持 TelephonyManager")
            return
        }
        telephonyManager = tm

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
                @Suppress("DEPRECATION")
                val incoming = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                if (!incoming.isNullOrBlank()) {
                    latestIncomingNumber = incoming
                }
            }
        }
        phoneStateReceiver = receiver
        ContextCompat.registerReceiver(
            this,
            receiver,
            IntentFilter(TelephonyManager.ACTION_PHONE_STATE_CHANGED),
            ContextCompat.RECEIVER_EXPORTED,
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                registerApi31TelephonyCallback(tm)
            } else {
                registerLegacyPhoneStateListener(tm)
            }
            EventLogStore.call("通话状态监听已就绪（Android API ${Build.VERSION.SDK_INT}）")
        } catch (se: SecurityException) {
            EventLogStore.warn("通话状态监听权限被拒绝：${se.message}")
        } catch (t: Throwable) {
            EventLogStore.warn("通话状态监听初始化失败：${t.message}")
        }
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun registerApi31TelephonyCallback(tm: TelephonyManager) {
        val callback = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                onRawCallStateChanged(state, incomingNumberHint = null)
            }
        }
        telephonyCallback = callback
        tm.registerTelephonyCallback(mainExecutor, callback)
    }

    @Suppress("DEPRECATION")
    private fun registerLegacyPhoneStateListener(tm: TelephonyManager) {
        val listener = object : PhoneStateListener() {
            @Deprecated("Deprecated in Java")
            override fun onCallStateChanged(state: Int, phoneNumber: String?) {
                if (!phoneNumber.isNullOrBlank()) {
                    latestIncomingNumber = phoneNumber
                }
                onRawCallStateChanged(state, incomingNumberHint = phoneNumber)
            }
        }
        legacyPhoneStateListener = listener
        tm.listen(listener, PhoneStateListener.LISTEN_CALL_STATE)
    }

    private fun unregisterCallMonitoring() {
        val tm = telephonyManager
        if (tm != null) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    telephonyCallback?.let { tm.unregisterTelephonyCallback(it) }
                } else {
                    @Suppress("DEPRECATION")
                    legacyPhoneStateListener?.let { tm.listen(it, PhoneStateListener.LISTEN_NONE) }
                }
            } catch (_: Throwable) {
                // Ignore teardown race
            }
        }
        telephonyCallback = null
        legacyPhoneStateListener = null
        telephonyManager = null

        phoneStateReceiver?.let {
            try {
                unregisterReceiver(it)
            } catch (_: IllegalArgumentException) {
                // Already unregistered
            }
        }
        phoneStateReceiver = null
        hasInitializedCallState = false
    }

    private fun onRawCallStateChanged(newState: Int, incomingNumberHint: String?) {
        val shouldEmit: Boolean
        val timestamp = System.currentTimeMillis()
        val completed: WorkCall?
        synchronized(callStateLock) {
            if (!hasInitializedCallState) {
                hasInitializedCallState = true
                lastCallState = newState
                ServiceStateHolder.updateCallState(stateName(newState))
                if (newState == TelephonyManager.CALL_STATE_IDLE) {
                    return
                }
                shouldEmit = true
            } else if (newState == lastCallState) {
                return
            } else {
                lastCallState = newState
                shouldEmit = true
            }
            if (newState == TelephonyManager.CALL_STATE_RINGING) {
                workCall = WorkCall(incomingNumberHint ?: latestIncomingNumber, "incoming", timestamp)
            }
            completed = if (newState == TelephonyManager.CALL_STATE_IDLE) workCall else null
            if (completed != null) workCall = null
        }

        if (!shouldEmit) return

        val stateLabel = stateName(newState)
        ServiceStateHolder.updateCallState(stateLabel)

        serviceScope.launch {
            val deviceId = CallBridgePrefs.loadConfig(applicationContext).deviceId.trim()
            when (newState) {
                TelephonyManager.CALL_STATE_RINGING -> {
                    var phone = incomingNumberHint?.takeIf { it.isNotBlank() }
                        ?: latestIncomingNumber
                    if (phone.isBlank()) {
                        delay(200L)
                        phone = latestIncomingNumber
                    }
                    synchronized(callStateLock) {
                        if (workCall?.startedAt == timestamp && phone.isNotBlank()) {
                            workCall = WorkCall(phone, "incoming", timestamp)
                        }
                    }
                    EventLogStore.call("通话状态 -> 来电振铃（号码=${phone.ifBlank { "未知" }}）")
                    sendJson(
                        JSONObject().apply {
                            put("event", "ringing")
                            put("deviceId", deviceId)
                            put("phone", phone)
                            put("timestamp", timestamp)
                        },
                    )
                }

                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    EventLogStore.call("通话状态 -> 拨号或通话中")
                    sendJson(
                        JSONObject().apply {
                            put("event", "offhook")
                            put("deviceId", deviceId)
                            put("timestamp", timestamp)
                        },
                    )
                }

                TelephonyManager.CALL_STATE_IDLE -> {
                    val finished = completed?.let {
                        if (it.direction == "incoming" && it.phone.isBlank()) it.copy(phone = latestIncomingNumber) else it
                    }
                    latestIncomingNumber = ""
                    EventLogStore.call("通话状态 -> 已挂机（空闲）")
                    sendJson(
                        JSONObject().apply {
                            put("event", "idle")
                            put("deviceId", deviceId)
                            put("timestamp", timestamp)
                        },
                    )
                    if (finished != null && finished.phone.isNotBlank()) {
                        RecordingScanner.enqueueWorkCall(applicationContext, finished.phone, finished.direction, finished.startedAt, timestamp)
                    }
                }
            }
        }
    }

    private fun setStatus(status: ConnectionStatus, attempt: Int) {
        ServiceStateHolder.updateConnectionStatus(status, attempt)
        updateNotification(status, attempt)
    }

    private fun stateName(state: Int): String = when (state) {
        TelephonyManager.CALL_STATE_RINGING -> "RINGING"
        TelephonyManager.CALL_STATE_OFFHOOK -> "OFFHOOK"
        else -> "IDLE"
    }

    companion object {
        private const val ACTION_DIAL_RESULT = "com.example.callbridge.ACTION_DIAL_RESULT"

        fun reportDialResult(context: Context, taskId: String, phone: String, launched: Boolean) {
            if (!ServiceStateHolder.state.value.isServiceRunning) return
            context.startService(Intent(context, CallBridgeService::class.java).apply {
                action = ACTION_DIAL_RESULT
                putExtra("taskId", taskId)
                putExtra("phone", phone)
                putExtra("launched", launched)
            })
        }

        const val ACTION_START = "com.example.callbridge.ACTION_START"
        const val ACTION_STOP = "com.example.callbridge.ACTION_STOP"
        const val ACTION_RECONNECT = "com.example.callbridge.ACTION_RECONNECT"

        private const val CHANNEL_ID = "callbridge_service_channel"
        private const val NOTIFICATION_ID = 1001
        private const val INITIAL_BACKOFF_SEC = 2L
        private const val MAX_BACKOFF_SEC = 30L

        fun start(context: Context) {
            val intent = Intent(context, CallBridgeService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CallBridgeService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun reconnect(context: Context) {
            if (!ServiceStateHolder.state.value.isServiceRunning) return
            val intent = Intent(context, CallBridgeService::class.java).apply {
                action = ACTION_RECONNECT
            }
            context.startService(intent)
        }
    }
}
