package com.example.core

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.data.CallBridgePrefs
import com.example.data.EventLogStore
import com.example.data.UploadQueueStore
import com.example.data.UploadStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException
import java.util.Locale

class RecordingUploadWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val filePath = inputData.getString(KEY_FILE_PATH).orEmpty()
        val fileName = inputData.getString(KEY_FILE_NAME).orEmpty()
        val phone = inputData.getString(KEY_PHONE).orEmpty()
        val callType = inputData.getString(KEY_CALL_TYPE).orEmpty()
        val durationSec = inputData.getLong(KEY_DURATION_SEC, 0L)
        val callTimestamp = inputData.getLong(KEY_CALL_TIMESTAMP, 0L)

        // Always read latest config so retries pick up updated server host or deviceId immediately
        val latestConfig = CallBridgePrefs.loadConfig(applicationContext)
        val deviceId = latestConfig.deviceId.trim()
            .ifBlank { inputData.getString(KEY_DEVICE_ID).orEmpty() }
        val uploadUrl = latestConfig.buildUploadUrl()
            .ifBlank { inputData.getString(KEY_UPLOAD_URL).orEmpty() }

        if (filePath.isBlank() || fileName.isBlank() || uploadUrl.isBlank()) {
            val err = "缺少文件路径或服务器地址"
            EventLogStore.error("上传中止：$err")
            if (fileName.isNotBlank()) {
                UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
            }
            return@withContext Result.failure()
        }

        if (CallBridgePrefs.isFileUploaded(applicationContext, fileName)) {
            UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.SUCCESS, "")
            EventLogStore.info("跳过已上传文件：$fileName")
            return@withContext Result.success()
        }

        val file = File(filePath)
        if (!file.exists() || !file.isFile || !file.canRead()) {
            val err = "录音文件不存在或无读取权限"
            EventLogStore.error("上传失败（$fileName）：$err ($filePath)")
            UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
            return@withContext Result.failure()
        }

        val fileSize = file.length()
        if (fileSize <= 0L) {
            val err = "文件大小为 0 字节"
            EventLogStore.warn("上传中止（$fileName）：$err")
            UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
            return@withContext Result.failure()
        }

        UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.UPLOADING, "")

        try {
            val mimeType = resolveAudioMimeType(fileName)
            val multipartBody = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("deviceId", deviceId)
                .addFormDataPart("phone", phone)
                .addFormDataPart("callType", callType)
                .addFormDataPart("durationSec", durationSec.toString())
                .addFormDataPart("callTimestamp", callTimestamp.toString())
                .addFormDataPart("fileName", fileName)
                .addFormDataPart(
                    "file",
                    fileName,
                    file.asRequestBody(mimeType.toMediaTypeOrNull()),
                )
                .build()

            val request = Request.Builder()
                .url(uploadUrl)
                .apply {
                    latestConfig.authHeaderValue()?.let { key ->
                        header("X-API-Key", key)
                    }
                }
                .post(multipartBody)
                .build()

            EventLogStore.upload(
                "开始上传 -> $uploadUrl | $fileName (${formatBytes(fileSize)}, 号码=${phone.ifBlank { "未知" }}, 类型=$callType, ${durationSec}秒)"
            )

            HttpClients.uploadClient.newCall(request).execute().use { response ->
                val bodyPreview = response.body?.string().orEmpty().trim().take(200)
                if (response.isSuccessful) {
                    CallBridgePrefs.markFileUploaded(applicationContext, fileName)
                    UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.SUCCESS, "")
                    val summary = if (bodyPreview.isNotBlank()) " | 响应：$bodyPreview" else ""
                    EventLogStore.upload("上传成功 [HTTP ${response.code}]：$fileName$summary")
                    Result.success()
                } else if (response.code == 401) {
                    val err = "鉴权失败 HTTP 401：请核对接口密钥（X-API-Key）"
                    EventLogStore.error("上传失败（$fileName）：$err")
                    UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
                    Result.failure()
                } else if (response.code in 500..599) {
                    val err = "服务端异常 HTTP ${response.code}${if (bodyPreview.isNotBlank()) "：$bodyPreview" else ""}"
                    EventLogStore.warn(
                        "上传遇服务端错误（$fileName，第 ${runAttemptCount + 1}/$MAX_RETRIES 次）：$err"
                    )
                    UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
                    if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
                } else {
                    val err = "请求被拒绝 HTTP ${response.code}${if (bodyPreview.isNotBlank()) "：$bodyPreview" else ""}"
                    EventLogStore.error("上传失败（$fileName）：$err")
                    UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
                    Result.failure()
                }
            }
        } catch (ioe: IOException) {
            val err = "网络异常：${ioe.message ?: ioe.javaClass.simpleName}"
            EventLogStore.warn(
                "上传网络失败（$fileName，第 ${runAttemptCount + 1}/$MAX_RETRIES 次）：$err"
            )
            UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        } catch (iae: IllegalArgumentException) {
            val err = "上传地址格式无效：$uploadUrl"
            EventLogStore.error("上传失败（$fileName）：$err")
            UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
            Result.failure()
        } catch (t: Throwable) {
            val err = "未知异常：${t.message ?: t.javaClass.simpleName}"
            EventLogStore.error("上传失败（$fileName）：$err")
            UploadQueueStore.updateStatus(applicationContext, fileName, UploadStatus.FAILED, err)
            Result.failure()
        }
    }

    private fun resolveAudioMimeType(fileName: String): String {
        return when (fileName.substringAfterLast('.', "").lowercase(Locale.US)) {
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "aac" -> "audio/aac"
            "amr" -> "audio/amr"
            "wav" -> "audio/wav"
            else -> "application/octet-stream"
        }
    }

    private fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "${bytes}B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1fKB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2fMB", bytes / (1024.0 * 1024.0))
        }
    }

    companion object {
        const val KEY_FILE_PATH = "file_path"
        const val KEY_FILE_NAME = "file_name"
        const val KEY_DEVICE_ID = "device_id"
        const val KEY_PHONE = "phone"
        const val KEY_CALL_TYPE = "call_type"
        const val KEY_DURATION_SEC = "duration_sec"
        const val KEY_CALL_TIMESTAMP = "call_timestamp"
        const val KEY_UPLOAD_URL = "upload_url"
        const val TAG_RECORDING_UPLOAD = "callbridge_recording_upload"
        private const val MAX_RETRIES = 5
    }
}
