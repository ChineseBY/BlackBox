package com.example.server

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ServerAccessLog(
    val id: Long,
    val timestamp: String,
    val remoteIp: String,
    val method: String,
    val path: String,
    val statusCode: Int
)

data class ServerRuntimeState(
    val isRunning: Boolean = false,
    val boundPort: Int = 8088,
    val startedAtMs: Long = 0L,
    val activeConnections: Int = 0,
    val liveViewers: Int = 0,
    val lastError: String? = null,
    val recentLogs: List<ServerAccessLog> = emptyList()
)

object ServerRuntimeHub {

    private const val MAX_LOGS = 40
    private var logSeq = 0L

    private val _state = MutableStateFlow(ServerRuntimeState())
    val state: StateFlow<ServerRuntimeState> = _state.asStateFlow()

    fun setRunning(port: Int) {
        _state.update {
            it.copy(
                isRunning = true,
                boundPort = port,
                startedAtMs = System.currentTimeMillis(),
                lastError = null
            )
        }
    }

    fun setStopped(error: String? = null) {
        _state.update {
            it.copy(
                isRunning = false,
                startedAtMs = 0L,
                activeConnections = 0,
                liveViewers = 0,
                lastError = error
            )
        }
    }

    fun adjustConnections(delta: Int) {
        _state.update {
            it.copy(activeConnections = (it.activeConnections + delta).coerceAtLeast(0))
        }
    }

    fun setLiveViewers(count: Int) {
        _state.update { it.copy(liveViewers = count.coerceAtLeast(0)) }
    }

    fun recordAccess(remoteIp: String, method: String, path: String, statusCode: Int) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        // Strip any query string from access logs so sensitive params are never logged
        val cleanPath = path.substringBefore('?').take(80)
        val entry = ServerAccessLog(
            id = ++logSeq,
            timestamp = ts,
            remoteIp = remoteIp.take(45),
            method = method.take(10),
            path = cleanPath,
            statusCode = statusCode
        )
        _state.update { prev ->
            prev.copy(recentLogs = (listOf(entry) + prev.recentLogs).take(MAX_LOGS))
        }
    }

    fun clearLogs() {
        _state.update { it.copy(recentLogs = emptyList()) }
    }
}
