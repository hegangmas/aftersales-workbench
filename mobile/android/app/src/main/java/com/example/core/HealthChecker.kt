package com.example.core

import android.os.SystemClock
import com.example.data.CallBridgeConfig
import com.example.data.EventLogStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class HealthCheckResult(
    val success: Boolean,
    val httpCode: Int? = null,
    val latencyMs: Long = 0L,
    val message: String,
    val checkedAtMs: Long = System.currentTimeMillis(),
)

object HealthChecker {
    private val probeClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .writeTimeout(5, TimeUnit.SECONDS)
            .retryOnConnectionFailure(false)
            .build()
    }

    suspend fun testConnection(config: CallBridgeConfig): HealthCheckResult = withContext(Dispatchers.IO) {
        val url = config.buildHealthUrl()
        if (url.isBlank()) {
            val msg = "服务器地址为空，请先填写 IP:端口"
            EventLogStore.warn("连通性检测取消：$msg")
            return@withContext HealthCheckResult(success = false, message = msg)
        }

        EventLogStore.info("正在检测服务器连通性：GET $url")
        val startElapsed = SystemClock.elapsedRealtime()

        try {
            val request = Request.Builder().url(url).get().build()
            probeClient.newCall(request).execute().use { response ->
                val latency = (SystemClock.elapsedRealtime() - startElapsed).coerceAtLeast(1L)
                val code = response.code
                if (response.isSuccessful) {
                    val msg = "连接成功（HTTP $code，延迟 ${latency}ms）"
                    EventLogStore.upload("连通性检测通过：$msg")
                    HealthCheckResult(
                        success = true,
                        httpCode = code,
                        latencyMs = latency,
                        message = msg,
                    )
                } else {
                    val msg = "服务器响应异常（HTTP $code，延迟 ${latency}ms）"
                    EventLogStore.error("连通性检测失败：$msg")
                    HealthCheckResult(
                        success = false,
                        httpCode = code,
                        latencyMs = latency,
                        message = msg,
                    )
                }
            }
        } catch (iae: IllegalArgumentException) {
            val msg = "服务器地址格式无效：${config.serverHost}"
            EventLogStore.error("连通性检测失败：$msg")
            HealthCheckResult(success = false, message = msg)
        } catch (t: Throwable) {
            val latency = (SystemClock.elapsedRealtime() - startElapsed).coerceAtLeast(1L)
            val reason = t.message?.take(100) ?: t.javaClass.simpleName
            val msg = "无法连接服务器（${latency}ms）：$reason"
            EventLogStore.error("连通性检测失败：$msg")
            HealthCheckResult(
                success = false,
                latencyMs = latency,
                message = msg,
            )
        }
    }
}
