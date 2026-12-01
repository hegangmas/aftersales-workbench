package com.example.data

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DialTask(val id: String, val phone: String, val expiresAt: Long)

object DialTaskStore {
    private const val TTL_MS = 60_000L
    private const val RECEIPT_TTL_MS = 86_400_000L
    private val validPhone = Regex("[+]?[0-9]{3,20}")
    private val validId = Regex("[A-Za-z0-9_-]{1,80}")
    private val current = MutableStateFlow<DialTask?>(null)
    val pending = current.asStateFlow()

    @Synchronized
    fun offer(context: Context, id: String, phone: String): Boolean {
        if (!validId.matches(id) || !validPhone.matches(phone)) return false
        val prefs = context.getSharedPreferences("callbridge_dial_receipts", Context.MODE_PRIVATE)
        val now = System.currentTimeMillis()
        if (prefs.getLong(id, 0L) > now - RECEIPT_TTL_MS) return false
        val active = current.value
        if (active != null && remainingMs(active) > 0L) return false

        val edit = prefs.edit()
        prefs.all.forEach { (key, value) ->
            if (value is Long && value <= now - RECEIPT_TTL_MS) edit.remove(key)
        }
        // Consume the delivery before showing it so a process restart cannot revive it.
        if (!edit.putLong(id, now).commit()) return false
        current.value = DialTask(id, phone, SystemClock.elapsedRealtime() + TTL_MS)
        return true
    }

    fun remainingMs(task: DialTask): Long =
        (task.expiresAt - SystemClock.elapsedRealtime()).coerceAtLeast(0L)

    @Synchronized
    fun resolve(task: DialTask): Boolean {
        if (current.value != task) return false
        current.value = null
        return true
    }
}
