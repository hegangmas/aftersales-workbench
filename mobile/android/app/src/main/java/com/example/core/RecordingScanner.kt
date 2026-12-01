package com.example.core

import android.annotation.SuppressLint
import android.content.Context
import android.os.PowerManager
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.CallBridgePrefs
import com.example.data.EventLogStore
import com.example.data.UploadQueueItem
import com.example.data.UploadQueueStore
import com.example.data.UploadStatus
import com.example.permissions.PermissionChecker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ScanResult(
    val directoryAccessible: Boolean,
    val candidatesFound: Int,
    val queuedForUpload: Int,
    val skippedAlreadyUploaded: Int,
    val skippedUnstableOrEmpty: Int,
)

object RecordingScanner {
    private val SUPPORTED_EXTENSIONS = setOf("mp3", "m4a", "aac", "amr", "wav")
    const val POST_CALL_RECENT_WINDOW_MS = 120_000L
    const val FALLBACK_RECENT_WINDOW_MS = 300_000L
    private const val STABILITY_CHECK_DELAY_MS = 1_000L
    private const val WAKE_LOCK_TIMEOUT_MS = 60_000L

    @SuppressLint("WakelockTimeout")
    suspend fun scanAndEnqueue(
        context: Context,
        delayBeforeScanMs: Long,
        recentWindowMs: Long?,
        triggerSource: String,
        verboseEmptyLog: Boolean = true,
    ): ScanResult = withContext(Dispatchers.IO) {
        val powerManager = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "CallBridge:RecordingScanWakeLock",
        )?.apply {
            setReferenceCounted(false)
        }

        try {
            wakeLock?.acquire(WAKE_LOCK_TIMEOUT_MS)

            if (delayBeforeScanMs > 0L) {
                EventLogStore.info("[$triggerSource] 等待 ${delayBeforeScanMs / 1000} 秒，确保 HyperOS 完成录音写入…")
                delay(delayBeforeScanMs)
            }

            val config = CallBridgePrefs.loadConfig(context)
            val dirPath = config.recordingDir.trim()
            val folder = File(dirPath)
            val exists = folder.exists()
            val isDir = folder.isDirectory
            val canRead = folder.canRead()
            val hasAllFilesPerm = PermissionChecker.isAllFilesAccessGranted()

            if (!exists || !isDir) {
                EventLogStore.warn(
                    "[$triggerSource] 录音目录不存在 | 路径=$dirPath | 存在=$exists, 目录=$isDir, 可读=$canRead, 所有文件权限=${if (hasAllFilesPerm) "已授权" else "未授权"}"
                )
                return@withContext ScanResult(
                    directoryAccessible = false,
                    candidatesFound = 0,
                    queuedForUpload = 0,
                    skippedAlreadyUploaded = 0,
                    skippedUnstableOrEmpty = 0,
                )
            }

            val files = folder.listFiles()
            if (files == null) {
                EventLogStore.warn(
                    "[$triggerSource] 无法读取录音目录（无目录列表权限）| 路径=$dirPath | 可读=$canRead, 所有文件权限=${if (hasAllFilesPerm) "已授权" else "未授权"}，请在权限清单中授予「所有文件访问权限」"
                )
                return@withContext ScanResult(
                    directoryAccessible = false,
                    candidatesFound = 0,
                    queuedForUpload = 0,
                    skippedAlreadyUploaded = 0,
                    skippedUnstableOrEmpty = 0,
                )
            }

            val now = System.currentTimeMillis()
            val allAudioFiles = files
                .filter { file ->
                    file.isFile && file.extension.lowercase(Locale.US) in SUPPORTED_EXTENSIONS
                }
                .sortedByDescending { it.lastModified() }

            val latestAudio = allAudioFiles.firstOrNull()
            val latestSummary = if (latestAudio != null) {
                val ageSec = ((now - latestAudio.lastModified()).coerceAtLeast(0L)) / 1000L
                "${latestAudio.name} (${formatBytes(latestAudio.length())}, ${ageSec}秒前)"
            } else {
                "无"
            }

            if (allAudioFiles.isEmpty()) {
                if (verboseEmptyLog) {
                    EventLogStore.info(
                        "[$triggerSource] 未发现录音文件 | 路径=$dirPath | 可读=是 | 目录内音频总数=0（支持 mp3/m4a/aac/amr/wav）"
                    )
                }
                return@withContext ScanResult(
                    directoryAccessible = true,
                    candidatesFound = 0,
                    queuedForUpload = 0,
                    skippedAlreadyUploaded = 0,
                    skippedUnstableOrEmpty = 0,
                )
            }

            val windowAudioFiles = allAudioFiles.filter { file ->
                if (recentWindowMs == null) {
                    true
                } else {
                    val ageMs = now - file.lastModified()
                    ageMs in 0..recentWindowMs
                }
            }

            var skippedUploaded = 0
            var skippedUnstable = 0
            var queued = 0

            val pendingCandidates = mutableListOf<File>()
            for (file in windowAudioFiles) {
                if (CallBridgePrefs.isFileUploaded(context, file.name)) {
                    skippedUploaded++
                } else {
                    pendingCandidates.add(file)
                }
            }

            if (pendingCandidates.isEmpty()) {
                if (verboseEmptyLog) {
                    val reason = when {
                        windowAudioFiles.isEmpty() && recentWindowMs != null ->
                            "无近 ${recentWindowMs / 1000} 秒内的新录音（最新文件已超出自动扫描窗口）"
                        skippedUploaded > 0 ->
                            "时间窗口内 $skippedUploaded 个音频均已上传过"
                        else ->
                            "未发现待上传的新音频"
                    }
                    EventLogStore.info(
                        "[$triggerSource] 无需上传：$reason | 路径=$dirPath | 可读=是 | 目录内音频总数=${allAudioFiles.size} | 最新文件=$latestSummary"
                    )
                }
                return@withContext ScanResult(
                    directoryAccessible = true,
                    candidatesFound = 0,
                    queuedForUpload = 0,
                    skippedAlreadyUploaded = skippedUploaded,
                    skippedUnstableOrEmpty = 0,
                )
            }

            EventLogStore.info(
                "[$triggerSource] 发现 ${pendingCandidates.size} 个待传录音（目录内音频总数=${allAudioFiles.size}，最新=$latestSummary），正在执行 1 秒防截断校验…"
            )

            // Snapshot initial sizes before 1s stability verification
            val initialSizes = pendingCandidates.associateWith { it.length() }
            delay(STABILITY_CHECK_DELAY_MS)

            val stableFiles = mutableListOf<File>()
            for (file in pendingCandidates) {
                val sizeBefore = initialSizes[file] ?: 0L
                val sizeAfter = if (file.exists()) file.length() else 0L
                if (sizeBefore > 0L && sizeAfter == sizeBefore) {
                    stableFiles.add(file)
                } else {
                    skippedUnstable++
                    EventLogStore.warn(
                        "[$triggerSource] 跳过未落盘或空文件：${file.name}（${sizeBefore}B -> ${sizeAfter}B）"
                    )
                }
            }

            if (stableFiles.isEmpty()) {
                return@withContext ScanResult(
                    directoryAccessible = true,
                    candidatesFound = pendingCandidates.size,
                    queuedForUpload = 0,
                    skippedAlreadyUploaded = skippedUploaded,
                    skippedUnstableOrEmpty = skippedUnstable,
                )
            }

            val uploadUrl = config.buildUploadUrl()
            val callMeta = CallLogReader.readLatestCall(context)

            for (file in stableFiles) {
                val queueItem = UploadQueueItem(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    fileSizeBytes = file.length(),
                    phone = callMeta.phone,
                    callType = callMeta.callType,
                    durationSec = callMeta.durationSec,
                    callTimestamp = callMeta.callTimestamp,
                    status = UploadStatus.PENDING,
                    errorMessage = "",
                    updatedAt = System.currentTimeMillis(),
                )
                UploadQueueStore.upsert(context, queueItem)
                enqueueWorker(
                    context = context,
                    item = queueItem,
                    deviceId = config.deviceId.trim(),
                    uploadUrl = uploadUrl,
                    replaceExisting = false,
                )
                queued++
                EventLogStore.upload("已加入上传队列：${file.name}（${formatBytes(file.length())}）")
            }

            ScanResult(
                directoryAccessible = true,
                candidatesFound = pendingCandidates.size,
                queuedForUpload = queued,
                skippedAlreadyUploaded = skippedUploaded,
                skippedUnstableOrEmpty = skippedUnstable,
            )
        } finally {
            try {
                if (wakeLock?.isHeld == true) {
                    wakeLock.release()
                }
            } catch (_: Throwable) {
                // Ignore release error
            }
        }
    }

    fun retryItem(context: Context, item: UploadQueueItem) {
        val config = CallBridgePrefs.loadConfig(context)
        val uploadUrl = config.buildUploadUrl()
        val updated = item.copy(
            status = UploadStatus.PENDING,
            errorMessage = "",
            updatedAt = System.currentTimeMillis(),
        )
        UploadQueueStore.upsert(context, updated)
        enqueueWorker(
            context = context,
            item = updated,
            deviceId = config.deviceId.trim(),
            uploadUrl = uploadUrl,
            replaceExisting = true,
        )
        EventLogStore.upload("已触发单条重试：${item.fileName}")
    }

    fun retryAllPending(context: Context, reason: String = "手动全部重试"): Int {
        val retryable = UploadQueueStore.getRetryableItems(context)
        if (retryable.isEmpty()) return 0

        val config = CallBridgePrefs.loadConfig(context)
        val uploadUrl = config.buildUploadUrl()
        for (item in retryable) {
            val updated = item.copy(
                status = UploadStatus.PENDING,
                errorMessage = "",
                updatedAt = System.currentTimeMillis(),
            )
            UploadQueueStore.upsert(context, updated)
            enqueueWorker(
                context = context,
                item = updated,
                deviceId = config.deviceId.trim(),
                uploadUrl = uploadUrl,
                replaceExisting = true,
            )
        }
        EventLogStore.upload("[$reason] 已重新提交 ${retryable.size} 条待传/失败录音任务")
        return retryable.size
    }

    private fun enqueueWorker(
        context: Context,
        item: UploadQueueItem,
        deviceId: String,
        uploadUrl: String,
        replaceExisting: Boolean,
    ) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val inputData = Data.Builder()
            .putString(RecordingUploadWorker.KEY_FILE_PATH, item.filePath)
            .putString(RecordingUploadWorker.KEY_FILE_NAME, item.fileName)
            .putString(RecordingUploadWorker.KEY_DEVICE_ID, deviceId)
            .putString(RecordingUploadWorker.KEY_PHONE, item.phone)
            .putString(RecordingUploadWorker.KEY_CALL_TYPE, item.callType)
            .putLong(RecordingUploadWorker.KEY_DURATION_SEC, item.durationSec)
            .putLong(RecordingUploadWorker.KEY_CALL_TIMESTAMP, item.callTimestamp)
            .putString(RecordingUploadWorker.KEY_UPLOAD_URL, uploadUrl)
            .build()

        val uploadRequest = OneTimeWorkRequestBuilder<RecordingUploadWorker>()
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
            .setInputData(inputData)
            .addTag(RecordingUploadWorker.TAG_RECORDING_UPLOAD)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            "callbridge_upload_${item.fileName}",
            if (replaceExisting) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
            uploadRequest,
        )
    }

    private fun formatBytes(bytes: Long): String {
        return when {
            bytes < 1024L -> "${bytes}B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1fKB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2fMB", bytes / (1024.0 * 1024.0))
        }
    }
}
