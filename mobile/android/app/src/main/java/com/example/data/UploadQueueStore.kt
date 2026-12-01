package com.example.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

enum class UploadStatus {
    PENDING,
    UPLOADING,
    SUCCESS,
    FAILED,
}

data class UploadQueueItem(
    val fileName: String,
    val filePath: String,
    val fileSizeBytes: Long,
    val phone: String,
    val callType: String,
    val durationSec: Long,
    val callTimestamp: Long,
    val status: UploadStatus,
    val errorMessage: String = "",
    val updatedAt: Long = System.currentTimeMillis(),
)

object UploadQueueStore {
    private const val PREFS_NAME = "callbridge_upload_queue_prefs"
    private const val KEY_QUEUE_JSON = "upload_queue_items"
    private const val MAX_HISTORY_ITEMS = 100

    private val lock = Any()
    private val _items = MutableStateFlow<List<UploadQueueItem>>(emptyList())
    val items: StateFlow<List<UploadQueueItem>> = _items.asStateFlow()

    private fun prefs(context: Context): SharedPreferences {
        return context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun init(context: Context) {
        synchronized(lock) {
            val loaded = readFromDisk(context)
            _items.value = loaded
            syncPendingCount(loaded)
        }
    }

    fun upsert(context: Context, item: UploadQueueItem) {
        synchronized(lock) {
            val current = readFromDisk(context).toMutableList()
            val idx = current.indexOfFirst { it.fileName == item.fileName }
            if (idx >= 0) {
                current[idx] = item
            } else {
                current.add(0, item)
            }
            val trimmed = current
                .sortedByDescending { it.updatedAt }
                .take(MAX_HISTORY_ITEMS)
            persistToDisk(context, trimmed)
            _items.value = trimmed
            syncPendingCount(trimmed)
        }
    }

    fun updateStatus(
        context: Context,
        fileName: String,
        status: UploadStatus,
        errorMessage: String = "",
    ) {
        synchronized(lock) {
            val current = readFromDisk(context).toMutableList()
            val idx = current.indexOfFirst { it.fileName == fileName }
            if (idx >= 0) {
                current[idx] = current[idx].copy(
                    status = status,
                    errorMessage = errorMessage,
                    updatedAt = System.currentTimeMillis(),
                )
                val sorted = current.sortedByDescending { it.updatedAt }
                persistToDisk(context, sorted)
                _items.value = sorted
                syncPendingCount(sorted)
            }
        }
    }

    fun getRetryableItems(context: Context): List<UploadQueueItem> {
        synchronized(lock) {
            val list = readFromDisk(context)
            return list.filter { it.status == UploadStatus.PENDING || it.status == UploadStatus.FAILED }
        }
    }

    fun getPendingCount(context: Context): Int {
        synchronized(lock) {
            val list = readFromDisk(context)
            return countPending(list)
        }
    }

    fun clearCompleted(context: Context) {
        synchronized(lock) {
            val remaining = readFromDisk(context).filter { it.status != UploadStatus.SUCCESS }
            persistToDisk(context, remaining)
            _items.value = remaining
            syncPendingCount(remaining)
        }
    }

    private fun countPending(list: List<UploadQueueItem>): Int {
        return list.count {
            it.status == UploadStatus.PENDING ||
                it.status == UploadStatus.UPLOADING ||
                it.status == UploadStatus.FAILED
        }
    }

    private fun syncPendingCount(list: List<UploadQueueItem>) {
        ServiceStateHolder.updatePendingUploads(countPending(list))
    }

    private fun readFromDisk(context: Context): List<UploadQueueItem> {
        val raw = prefs(context).getString(KEY_QUEUE_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val statusName = obj.optString("status", UploadStatus.PENDING.name)
                    val status = runCatching { UploadStatus.valueOf(statusName) }
                        .getOrDefault(UploadStatus.PENDING)
                    add(
                        UploadQueueItem(
                            fileName = obj.optString("fileName"),
                            filePath = obj.optString("filePath"),
                            fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                            phone = obj.optString("phone"),
                            callType = obj.optString("callType", "unknown"),
                            durationSec = obj.optLong("durationSec", 0L),
                            callTimestamp = obj.optLong("callTimestamp", 0L),
                            status = status,
                            errorMessage = obj.optString("errorMessage"),
                            updatedAt = obj.optLong("updatedAt", 0L),
                        ),
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun persistToDisk(context: Context, items: List<UploadQueueItem>) {
        val arr = JSONArray()
        for (item in items) {
            arr.put(
                JSONObject().apply {
                    put("fileName", item.fileName)
                    put("filePath", item.filePath)
                    put("fileSizeBytes", item.fileSizeBytes)
                    put("phone", item.phone)
                    put("callType", item.callType)
                    put("durationSec", item.durationSec)
                    put("callTimestamp", item.callTimestamp)
                    put("status", item.status.name)
                    put("errorMessage", item.errorMessage)
                    put("updatedAt", item.updatedAt)
                },
            )
        }
        prefs(context).edit().putString(KEY_QUEUE_JSON, arr.toString()).apply()
    }
}
