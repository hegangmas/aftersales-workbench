package com.example.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class LogCategory(val tag: String) {
    INFO("SYS"),
    WS("WS"),
    CALL("CALL"),
    UPLOAD("HTTP"),
    WARN("WARN"),
    ERROR("ERR"),
}

data class LogEntry(
    val id: Long,
    val timestamp: String,
    val category: LogCategory,
    val message: String,
)

object EventLogStore {
    private const val MAX_ENTRIES = 500
    private val idGenerator = AtomicLong(0L)
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val timeFormat = ThreadLocal.withInitial {
        SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    }

    fun log(category: LogCategory, message: String) {
        val now = timeFormat.get()?.format(Date()) ?: "--:--:--"
        val entry = LogEntry(
            id = idGenerator.incrementAndGet(),
            timestamp = now,
            category = category,
            message = message,
        )
        _logs.update { current ->
            val updated = current + entry
            if (updated.size > MAX_ENTRIES) {
                updated.takeLast(MAX_ENTRIES)
            } else {
                updated
            }
        }
    }

    fun info(message: String) = log(LogCategory.INFO, message)
    fun ws(message: String) = log(LogCategory.WS, message)
    fun call(message: String) = log(LogCategory.CALL, message)
    fun upload(message: String) = log(LogCategory.UPLOAD, message)
    fun warn(message: String) = log(LogCategory.WARN, message)
    fun error(message: String) = log(LogCategory.ERROR, message)

    fun clear() {
        _logs.value = emptyList()
    }
}
