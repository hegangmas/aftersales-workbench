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
            val callMeta = if (stableFiles.size == 1 && pendingCandidates.size == 1) CallLogReader.readLatestCall(context) else CallMetadata()

            for (file in stableFiles) {
                val matched = callMeta.takeIf {
                    it.callTimestamp > 0 && identifiesPhone(file.nameWithoutExtension, CallLogReader.normalizedPhone(it.phone))
                        && file.lastModified() in it.callTimestamp..(it.callTimestamp + it.durationSec * 1000 + 45_000L)
                } ?: CallMetadata()
                val queueItem = UploadQueueItem(
                    fileName = file.name,
                    filePath = file.absolutePath,
                    fileSizeBytes = file.length(),
                    phone = matched.phone,
                    callType = matched.callType,
                    durationSec = matched.durationSec,
                    callTimestamp = matched.callTimestamp,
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

    suspend fun enqueueWorkCall(
        context: Context, phone: String, callType: String, startedAt: Long, endedAt: Long,
    ) = withContext(Dispatchers.IO) {
        val config = CallBridgePrefs.loadConfig(context)
        val folder = File(config.recordingDir.trim())
        val expectedPhone = CallLogReader.normalizedPhone(phone)
        val uploadUrl = config.buildUploadUrl()
        if (expectedPhone.length < 6 || uploadUrl.isBlank() || !folder.isDirectory) return@withContext
        delay(config.postCallScanDelaySec * 1000L)
        repeat(7) {
            val meta = CallLogReader.matchCall(context, phone, callType, startedAt - 2000L, endedAt)
            val candidates = folder.listFiles()?.filter { file ->
                file.isFile && file.extension.lowercase(Locale.US) in SUPPORTED_EXTENSIONS &&
                    file.lastModified() in startedAt..(endedAt + 45_000L) &&
                    identifiesPhone(file.nameWithoutExtension, expectedPhone)
            }.orEmpty()
            val file = candidates.singleOrNull()
            if (candidates.size > 1) {
                EventLogStore.warn("找到多份可能的通话录音，请核对后手动上传")
                return@withContext
            }
            if (meta != null && file != null) {
                if (CallBridgePrefs.isFileUploaded(context, file.name) ||
                    UploadQueueStore.items.value.any { it.fileName == file.name }
                ) return@withContext
                val length = file.length()
                val modified = file.lastModified()
                delay(STABILITY_CHECK_DELAY_MS)
                if (length > 0 && file.length() == length && file.lastModified() == modified) {
                    val item = UploadQueueItem(file.name, file.absolutePath, length, meta.phone,
                        meta.callType, meta.durationSec, meta.callTimestamp, UploadStatus.PENDING)
                    UploadQueueStore.upsert(context, item)
                    enqueueWorker(context, item, config.deviceId.trim(), uploadUrl, replaceExisting = false)
                    EventLogStore.upload("本次工作通话录音已加入自动上传队列")
                    return@withContext
                }
            }
            delay(4000L)
        }
        EventLogStore.warn("本次工作通话未找到可唯一匹配的录音，请检查系统录音")
    }

    private val phoneToken = Regex("[+0-9][0-9+ -]{5,}")
    private fun identifiesPhone(name: String, expected: String): Boolean =
        phoneToken.findAll(name).any { CallLogReader.normalizedPhone(it.value) == expected }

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
