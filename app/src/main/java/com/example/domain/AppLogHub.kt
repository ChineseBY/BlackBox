package com.example.domain

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class LogLevel(val short: String) {
    DEBUG("D"),
    INFO("I"),
    WARN("W"),
    ERROR("E")
}

data class AppLogEntry(
    val id: Long,
    val timestamp: String,
    val level: LogLevel,
    val tag: String,
    val message: String
)

/**
 * In-memory ring buffer for live system diagnostics (camera, audio, segment rollovers,
 * storage quota cleanup, and embedded HTTP server events).
 */
object AppLogHub {

    private const val MAX_ENTRIES = 400
    private val seq = AtomicLong(0L)

    private val _logs = MutableStateFlow<List<AppLogEntry>>(emptyList())
    val logs: StateFlow<List<AppLogEntry>> = _logs.asStateFlow()

    fun d(tag: String, msg: String) = append(LogLevel.DEBUG, tag, msg)
    fun i(tag: String, msg: String) = append(LogLevel.INFO, tag, msg)
    fun w(tag: String, msg: String) = append(LogLevel.WARN, tag, msg)
    fun e(tag: String, msg: String) = append(LogLevel.ERROR, tag, msg)

    private fun append(level: LogLevel, tag: String, message: String) {
        val ts = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())
        val entry = AppLogEntry(
            id = seq.incrementAndGet(),
            timestamp = ts,
            level = level,
            tag = tag,
            message = message
        )
        _logs.update { prev ->
            (listOf(entry) + prev).take(MAX_ENTRIES)
        }
    }

    fun clear() {
        _logs.value = emptyList()
    }

    fun exportText(): String {
        return _logs.value.reversed().joinToString("\n") { e ->
            "${e.timestamp} [${e.level.short}/${e.tag}] ${e.message}"
        }
    }
}
