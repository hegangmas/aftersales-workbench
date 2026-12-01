package com.example.core

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import androidx.core.content.ContextCompat
import com.example.data.EventLogStore

data class CallMetadata(
    val phone: String = "",
    val callType: String = "unknown",
    val durationSec: Long = 0L,
    val callTimestamp: Long = 0L,
)

object CallLogReader {
    fun readLatestCall(context: Context): CallMetadata {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG,
        ) == PackageManager.PERMISSION_GRANTED

        if (!granted) {
            EventLogStore.warn("未授予「通话记录」权限，上传录音时将附带空通话元数据")
            return CallMetadata(callTimestamp = System.currentTimeMillis())
        }

        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.TYPE,
            CallLog.Calls.DURATION,
            CallLog.Calls.DATE,
        )

        return try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC",
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val numberIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                    val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                    val durationIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)
                    val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)

                    val number = if (numberIdx >= 0) cursor.getString(numberIdx).orEmpty() else ""
                    val rawType = if (typeIdx >= 0) cursor.getInt(typeIdx) else -1
                    val duration = if (durationIdx >= 0) cursor.getLong(durationIdx) else 0L
                    val timestamp = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()

                    CallMetadata(
                        phone = number,
                        callType = mapCallType(rawType),
                        durationSec = duration,
                        callTimestamp = timestamp,
                    )
                } else {
                    CallMetadata(callTimestamp = System.currentTimeMillis())
                }
            } ?: CallMetadata(callTimestamp = System.currentTimeMillis())
        } catch (se: SecurityException) {
            EventLogStore.warn("读取通话记录被拒绝：${se.message}")
            CallMetadata(callTimestamp = System.currentTimeMillis())
        } catch (t: Throwable) {
            EventLogStore.warn("读取通话记录失败：${t.message}")
            CallMetadata(callTimestamp = System.currentTimeMillis())
        }
    }

    private fun mapCallType(type: Int): String = when (type) {
        CallLog.Calls.INCOMING_TYPE -> "incoming"
        CallLog.Calls.OUTGOING_TYPE -> "outgoing"
        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE -> "missed"
        else -> "unknown"
    }
}
