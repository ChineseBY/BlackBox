package com.example.server

import android.content.Context
import com.example.data.db.AppDatabase
import com.example.data.model.MonitorConfig
import com.example.data.model.TrackType
import com.example.data.prefs.MonitorConfigRepository
import com.example.domain.DeviceTelemetryMonitor
import com.example.service.MonitoringRuntimeHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Ultra-lightweight pure-Kotlin coroutine HTTP/1.1 embedded server for QuietGuard.
 * - Zero heavy web framework footprint.
 * - Supports HTTP/1.1 Range (206 Partial Content) for instant video/audio scrubbing.
 * - Enforces PBKDF2 password verification, per-IP brute-force throttling, in-memory 256-bit
 *   session tokens (Cookie + Bearer), CSRF custom header checks on POST, and strict Room-ID
 *   canonical file confinement to prevent path traversal.
 * - Activates camera JPEG snapshots strictly on-demand while MJPEG live viewers are connected.
 */
class EmbeddedHttpServer(
    private val context: Context,
    private val configProvider: () -> MonitorConfig
) {
    companion object {
        private const val MAX_HEADER_BYTES = 16 * 1024
        private const val MAX_BODY_BYTES = 4 * 1024
        private const val MAX_CONCURRENT_CONNS = 24
        private const val MAX_LIVE_VIEWERS = 4
        private const val SESSION_TTL_MS = 24L * 3600_000L
        private const val RATE_LIMIT_WINDOW_MS = 60_000L
        private const val RATE_LIMIT_MAX_FAILS = 5
        private const val COOKIE_NAME = "qg_session"
        private const val MJPEG_BOUNDARY = "qgframe"
    }

    private val db = AppDatabase.getInstance(context.applicationContext)

    private val connSemaphore = Semaphore(MAX_CONCURRENT_CONNS)
    private val liveViewerSemaphore = Semaphore(MAX_LIVE_VIEWERS)

    private val sessions = ConcurrentHashMap<String, Long>() // token -> expiresAtMs
    private val failedLogins = ConcurrentHashMap<String, MutableList<Long>>() // ip -> fail timestamps
    private val secureRandom = SecureRandom()

    private var scope: CoroutineScope? = null
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null

    @Volatile
    var boundPort: Int = -1
        private set

    val isRunning: Boolean
        get() = serverSocket != null && serverSocket?.isClosed == false

    @Synchronized
    fun start(port: Int): Result<Unit> {
        if (isRunning && boundPort == port) return Result.success(Unit)
        stop()

        return runCatching {
            val ss = ServerSocket()
            ss.reuseAddress = true
            ss.bind(InetSocketAddress("0.0.0.0", port))
            serverSocket = ss
            boundPort = port

            val srvScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            scope = srvScope
            ServerRuntimeHub.setRunning(port)

            acceptJob = srvScope.launch {
                while (isActive && !ss.isClosed) {
                    val client = try {
                        ss.accept()
                    } catch (_: Exception) {
                        break
                    }
                    srvScope.launch {
                        handleSocket(client)
                    }
                }
            }
        }.onFailure { err ->
            stop(error = "端口 $port 启动失败：${err.message}")
        }
    }

    @Synchronized
    fun stop(error: String? = null) {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        boundPort = -1
        scope?.cancel()
        scope = null
        sessions.clear()
        ServerRuntimeHub.setStopped(error)
    }

    fun invalidateAllSessions() {
        sessions.clear()
    }

    private suspend fun handleSocket(socket: Socket) {
        if (!connSemaphore.tryAcquire()) {
            runCatching { socket.close() }
            return
        }
        ServerRuntimeHub.adjustConnections(1)
        val remoteIp = socket.inetAddress?.hostAddress ?: "unknown"
        try {
            socket.soTimeout = 15_000
            val input = BufferedInputStream(socket.getInputStream())
            val output = BufferedOutputStream(socket.getOutputStream())

            val req = readHttpRequest(input) ?: return
            val statusCode = routeRequest(req, remoteIp, socket, output)
            ServerRuntimeHub.recordAccess(remoteIp, req.method, req.path, statusCode)
        } catch (_: Exception) {
            // Normal client disconnect or read timeout
        } finally {
            runCatching { socket.close() }
            ServerRuntimeHub.adjustConnections(-1)
            connSemaphore.release()
        }
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: ByteArray
    )

    private fun readHttpRequest(input: BufferedInputStream): HttpRequest? {
        val headerBuf = ByteArrayOutputStream()
        var state = 0
        while (headerBuf.size() < MAX_HEADER_BYTES) {
            val b = input.read()
            if (b == -1) return null
            headerBuf.write(b)
            state = when (state) {
                0 -> if (b == '\r'.code) 1 else 0
                1 -> if (b == '\n'.code) 2 else 0
                2 -> if (b == '\r'.code) 3 else 0
                3 -> if (b == '\n'.code) 4 else 0
                else -> 0
            }
            if (state == 4) break
        }
        if (state != 4) return null

        val headerText = headerBuf.toString(Charsets.ISO_8859_1.name())
        val lines = headerText.split("\r\n").filter { it.isNotEmpty() }
        if (lines.isEmpty()) return null

        val parts = lines[0].split(" ")
        if (parts.size < 2) return null
        val method = parts[0].uppercase(Locale.US)
        val rawTarget = parts[1]
        val path = rawTarget.substringBefore('?')
        val queryStr = rawTarget.substringAfter('?', "")
        val query = parseQueryParams(queryStr)

        val headers = HashMap<String, String>()
        for (i in 1 until lines.size) {
            val idx = lines[i].indexOf(':')
            if (idx > 0) {
                val k = lines[i].substring(0, idx).trim().lowercase(Locale.US)
                val v = lines[i].substring(idx + 1).trim()
                headers[k] = v
            }
        }

        val contentLen = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
        val body = if (contentLen > 0) {
            val arr = ByteArray(contentLen)
            var read = 0
            while (read < contentLen) {
                val n = input.read(arr, read, contentLen - read)
                if (n <= 0) break
                read += n
            }
            arr.copyOf(read)
        } else {
            ByteArray(0)
        }

        return HttpRequest(method, path, query, headers, body)
    }

    private suspend fun routeRequest(
        req: HttpRequest,
        remoteIp: String,
        socket: Socket,
        out: OutputStream
    ): Int {
        val cfg = configProvider()

        // 1. Embedded SPA Web Console
        if (req.method == "GET" && (req.path == "/" || req.path == "/index.html")) {
            writeBytesResponse(
                out = out,
                status = "200 OK",
                contentType = "text/html; charset=utf-8",
                body = WebConsoleHtml.HTML.toByteArray(Charsets.UTF_8)
            )
            return 200
        }

        // 2. Auth discovery endpoint
        if (req.method == "GET" && req.path == "/api/auth-info") {
            val authed = isAuthenticated(req, cfg)
            val json = JSONObject()
                .put("passwordRequired", cfg.hasServerPassword)
                .put("authenticated", authed)
            writeJsonResponse(out, "200 OK", json.toString())
            return 200
        }

        // 3. Login route (rate-limited + custom header CSRF protection)
        if (req.method == "POST" && req.path == "/api/login") {
            if (!hasCsrfHeader(req)) {
                writeJsonResponse(out, "403 Forbidden", """{"error":"Missing X-Requested-With header"}""")
                return 403
            }
            if (isRateLimited(remoteIp)) {
                writeJsonResponse(out, "429 Too Many Requests", """{"error":"尝试次数过多，请 1 分钟后再试"}""")
                return 429
            }
            val password = runCatching {
                JSONObject(req.body.toString(Charsets.UTF_8)).optString("password", "")
            }.getOrDefault("")

            val ok = !cfg.hasServerPassword || MonitorConfigRepository.verifyPassword(
                rawPassword = password,
                salt = cfg.serverPasswordSalt,
                expectedHash = cfg.serverPasswordHash
            )
            if (!ok) {
                recordLoginFailure(remoteIp)
                writeJsonResponse(out, "401 Unauthorized", """{"error":"访问密码不正确"}""")
                return 401
            }

            clearLoginFailures(remoteIp)
            val token = issueSessionToken()
            val body = JSONObject().put("token", token).toString()
            writeJsonResponse(
                out = out,
                status = "200 OK",
                json = body,
                extraHeaders = listOf("Set-Cookie: $COOKIE_NAME=$token; HttpOnly; SameSite=Lax; Path=/")
            )
            return 200
        }

        // 4. Logout route
        if (req.method == "POST" && req.path == "/api/logout") {
            if (!hasCsrfHeader(req)) {
                writeJsonResponse(out, "403 Forbidden", """{"error":"Missing X-Requested-With header"}""")
                return 403
            }
            extractToken(req)?.let { sessions.remove(it) }
            writeJsonResponse(
                out = out,
                status = "200 OK",
                json = """{"ok":true}""",
                extraHeaders = listOf("Set-Cookie: $COOKIE_NAME=; HttpOnly; SameSite=Lax; Path=/; Max-Age=0")
            )
            return 200
        }

        // --- All remaining /api/* routes enforce authentication ---
        if (!isAuthenticated(req, cfg)) {
            writeJsonResponse(out, "401 Unauthorized", """{"error":"需要登录后访问"}""")
            return 401
        }

        // 5. Status & Telemetry API
        if (req.method == "GET" && req.path == "/api/status") {
            val telemetry = DeviceTelemetryMonitor.readSnapshot(context)
            val rt = MonitoringRuntimeHub.state.value
            val allSegs = db.mediaSegmentDao().getAllSnapshot()
            val usedBytes = allSegs.sumOf { it.fileSizeBytes }

            val json = JSONObject()
                .put("recordingRunning", rt.isServiceRunning)
                .put("videoState", rt.videoState.label)
                .put("audioState", rt.audioState.label)
                .put("batteryPct", telemetry.batteryLevelPct)
                .put("isCharging", telemetry.isCharging)
                .put("batteryTempC", telemetry.batteryTempC.toDouble())
                .put("usedBytes", usedBytes)
                .put("capGb", cfg.totalStorageCapGb.toInt())
                .put("allowRemoteLivePreview", cfg.allowRemoteLivePreview)
                .put("liveViewers", MonitoringRuntimeHub.liveStreamConsumers.get())
            writeJsonResponse(out, "200 OK", json.toString())
            return 200
        }

        // 6. Dual-Track Timeline API
        if (req.method == "GET" && req.path == "/api/timeline") {
            val dayStartMs = req.query["dayStartMs"]?.toLongOrNull()
                ?: com.example.ui.viewmodel.MonitorViewModel.startOfTodayMs()
            val dayEndMs = dayStartMs + 24L * 3600_000L

            val allSegs = db.mediaSegmentDao().getAllSnapshot()
                .filter { it.endTimeMs > dayStartMs && it.startTimeMs < dayEndMs }
                .sortedBy { it.startTimeMs }

            val arr = JSONArray()
            for (seg in allSegs) {
                arr.put(
                    JSONObject()
                        .put("id", seg.id)
                        .put("trackType", seg.trackType)
                        .put("startTimeMs", seg.startTimeMs)
                        .put("endTimeMs", seg.endTimeMs)
                        .put("durationMs", seg.durationMs)
                        .put("fileSizeBytes", seg.fileSizeBytes)
                        .put("codecSummary", seg.codecSummary)
                )
            }
            val payload = JSONObject()
                .put("dayStartMs", dayStartMs)
                .put("segments", arr)
                .toString()
            writeJsonResponse(out, "200 OK", payload)
            return 200
        }

        // 7. Media Stream (HTTP 206 Range) & Download by strict Room numeric ID
        if (req.method == "GET" && (req.path.startsWith("/api/media/") || req.path.startsWith("/api/download/"))) {
            val isDownload = req.path.startsWith("/api/download/")
            val idStr = req.path.substringAfterLast('/')
            val segId = idStr.toLongOrNull()
            if (segId == null) {
                writeJsonResponse(out, "400 Bad Request", """{"error":"无效片段编号"}""")
                return 400
            }
            val seg = db.mediaSegmentDao().getById(segId)
            if (seg == null) {
                writeJsonResponse(out, "404 Not Found", """{"error":"片段不存在"}""")
                return 404
            }
            val file = File(seg.filePath)
            // Strict canonical path confinement check across allowed BlackBox media roots
            val canonical = runCatching { file.canonicalPath }.getOrNull()
            val allowedRoots = DeviceTelemetryMonitor.allowedMediaRoots(context)
                .mapNotNull { runCatching { it.canonicalPath }.getOrNull() }
            val insideAllowedRoot = canonical != null &&
                allowedRoots.any { root -> canonical.startsWith(root + File.separator) }
            if (!insideAllowedRoot || !file.isFile) {
                writeJsonResponse(out, "403 Forbidden", """{"error":"文件访问被拒绝"}""")
                return 403
            }

            val mime = if (seg.trackType == TrackType.VIDEO.key) "video/mp4" else "audio/mp4"
            return serveFileWithRange(file, mime, req.headers["range"], isDownload, out)
        }

        // 8. On-Demand Live MJPEG Stream (zero idle camera overhead)
        if (req.method == "GET" && req.path == "/api/live.mjpeg") {
            if (!cfg.allowRemoteLivePreview) {
                writeJsonResponse(out, "403 Forbidden", """{"error":"平板端已关闭远程实时画面权限"}""")
                return 403
            }
            if (!MonitoringRuntimeHub.state.value.isServiceRunning) {
                writeJsonResponse(out, "503 Service Unavailable", """{"error":"平板后台值守未启动"}""")
                return 503
            }
            if (!liveViewerSemaphore.tryAcquire()) {
                writeJsonResponse(out, "503 Service Unavailable", """{"error":"实时观看人数已达上限"}""")
                return 503
            }
            return try {
                streamLiveMjpeg(socket, out)
            } finally {
                liveViewerSemaphore.release()
            }
        }

        // 9. Single Live Snapshot fallback
        if (req.method == "GET" && req.path == "/api/live.jpg") {
            if (!cfg.allowRemoteLivePreview || !MonitoringRuntimeHub.state.value.isServiceRunning) {
                writeJsonResponse(out, "503 Service Unavailable", """{"error":"实时抓拍不可用"}""")
                return 503
            }
            val count = MonitoringRuntimeHub.onLiveViewerConnected()
            ServerRuntimeHub.setLiveViewers(count)
            try {
                var frame = MonitoringRuntimeHub.latestLiveJpeg.get()
                var waited = 0
                while (frame == null && waited < 3000) {
                    delay(150)
                    waited += 150
                    frame = MonitoringRuntimeHub.latestLiveJpeg.get()
                }
                if (frame == null) {
                    writeJsonResponse(out, "503 Service Unavailable", """{"error":"当前镜头未处于视频录制时段"}""")
                    return 503
                }
                writeBytesResponse(out, "200 OK", "image/jpeg", frame)
                return 200
            } finally {
                val left = MonitoringRuntimeHub.onLiveViewerDisconnected()
                ServerRuntimeHub.setLiveViewers(left)
            }
        }

        writeJsonResponse(out, "404 Not Found", """{"error":"Not Found"}""")
        return 404
    }

    private suspend fun streamLiveMjpeg(socket: Socket, out: OutputStream): Int {
        val count = MonitoringRuntimeHub.onLiveViewerConnected()
        ServerRuntimeHub.setLiveViewers(count)
        try {
            // Wait up to 4 seconds for first frame while Camera2 rebinds ImageReader
            var firstFrame = MonitoringRuntimeHub.latestLiveJpeg.get()
            var waited = 0
            while (firstFrame == null && waited < 4000) {
                delay(150)
                waited += 150
                firstFrame = MonitoringRuntimeHub.latestLiveJpeg.get()
            }
            if (firstFrame == null) {
                writeJsonResponse(out, "503 Service Unavailable", """{"error":"视频通道休眠中或尚未出帧"}""")
                return 503
            }

            socket.soTimeout = 0
            val header = buildString {
                append("HTTP/1.1 200 OK\r\n")
                append("Content-Type: multipart/x-mixed-replace; boundary=$MJPEG_BOUNDARY\r\n")
                append("Cache-Control: no-store, no-cache, must-revalidate\r\n")
                append("Pragma: no-cache\r\n")
                append("X-Content-Type-Options: nosniff\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(header.toByteArray(Charsets.ISO_8859_1))
            out.flush()

            var lastSentRef: ByteArray? = null
            while (!socket.isClosed && isRunning && configProvider().allowRemoteLivePreview) {
                val frame = MonitoringRuntimeHub.latestLiveJpeg.get()
                if (frame != null && frame !== lastSentRef) {
                    val partHeader = "--$MJPEG_BOUNDARY\r\n" +
                        "Content-Type: image/jpeg\r\n" +
                        "Content-Length: ${frame.size}\r\n\r\n"
                    out.write(partHeader.toByteArray(Charsets.ISO_8859_1))
                    out.write(frame)
                    out.write("\r\n".toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                    lastSentRef = frame
                }
                delay(280)
            }
            return 200
        } finally {
            val left = MonitoringRuntimeHub.onLiveViewerDisconnected()
            ServerRuntimeHub.setLiveViewers(left)
        }
    }

    private fun serveFileWithRange(
        file: File,
        mimeType: String,
        rangeHeader: String?,
        asDownload: Boolean,
        out: OutputStream
    ): Int {
        val totalLen = file.length()
        if (totalLen <= 0L) {
            writeJsonResponse(out, "404 Not Found", """{"error":"空文件"}""")
            return 404
        }

        var start = 0L
        var end = totalLen - 1L
        var isPartial = false

        if (!rangeHeader.isNullOrBlank() && rangeHeader.startsWith("bytes=")) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val startStr = spec.substring(0, dash).trim()
                val endStr = spec.substring(dash + 1).trim()
                if (startStr.isEmpty() && endStr.isNotEmpty()) {
                    val suffix = endStr.toLongOrNull() ?: 0L
                    start = (totalLen - suffix).coerceAtLeast(0L)
                } else {
                    start = startStr.toLongOrNull() ?: 0L
                    if (endStr.isNotEmpty()) {
                        end = (endStr.toLongOrNull() ?: (totalLen - 1L)).coerceAtMost(totalLen - 1L)
                    }
                }
                if (start >= totalLen || start > end) {
                    val resp = "HTTP/1.1 416 Range Not Satisfiable\r\n" +
                        "Content-Range: bytes */$totalLen\r\n" +
                        "Connection: close\r\n\r\n"
                    out.write(resp.toByteArray(Charsets.ISO_8859_1))
                    out.flush()
                    return 416
                }
                isPartial = true
            }
        }

        val contentLen = (end - start) + 1L
        val safeFilename = file.name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val header = buildString {
            append(if (isPartial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: $mimeType\r\n")
            append("Accept-Ranges: bytes\r\n")
            append("Content-Length: $contentLen\r\n")
            if (isPartial) {
                append("Content-Range: bytes $start-$end/$totalLen\r\n")
            }
            if (asDownload) {
                append("Content-Disposition: attachment; filename=\"$safeFilename\"\r\n")
            }
            append("Cache-Control: private, max-age=300\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.ISO_8859_1))
        out.flush()

        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buf = ByteArray(64 * 1024)
            var remaining = contentLen
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val n = raf.read(buf, 0, toRead)
                if (n <= 0) break
                out.write(buf, 0, n)
                remaining -= n
            }
            out.flush()
        }
        return if (isPartial) 206 else 200
    }

    private fun isAuthenticated(req: HttpRequest, cfg: MonitorConfig): Boolean {
        if (!cfg.hasServerPassword) return true
        val token = extractToken(req) ?: return false
        val now = System.currentTimeMillis()
        val exp = sessions[token] ?: return false
        if (exp < now) {
            sessions.remove(token)
            return false
        }
        return true
    }

    private fun extractToken(req: HttpRequest): String? {
        val auth = req.headers["authorization"]
        if (auth != null && auth.startsWith("Bearer ", ignoreCase = true)) {
            return auth.substring(7).trim().ifBlank { null }
        }
        val cookieHeader = req.headers["cookie"] ?: return null
        return cookieHeader.split(';')
            .map { it.trim() }
            .firstOrNull { it.startsWith("$COOKIE_NAME=") }
            ?.substringAfter('=')
            ?.trim()
            ?.ifBlank { null }
    }

    private fun hasCsrfHeader(req: HttpRequest): Boolean {
        return req.headers["x-requested-with"].equals("QuietGuard", ignoreCase = true)
    }

    private fun issueSessionToken(): String {
        val now = System.currentTimeMillis()
        // Opportunistic expiry prune
        if (sessions.size > 64) {
            sessions.entries.removeIf { it.value < now }
        }
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        val token = bytes.joinToString("") { "%02x".format(it) }
        sessions[token] = now + SESSION_TTL_MS
        return token
    }

    private fun isRateLimited(ip: String): Boolean {
        val now = System.currentTimeMillis()
        val list = failedLogins[ip] ?: return false
        synchronized(list) {
            list.removeAll { now - it > RATE_LIMIT_WINDOW_MS }
            return list.size >= RATE_LIMIT_MAX_FAILS
        }
    }

    private fun recordLoginFailure(ip: String) {
        val now = System.currentTimeMillis()
        val list = failedLogins.computeIfAbsent(ip) { mutableListOf() }
        synchronized(list) {
            list.removeAll { now - it > RATE_LIMIT_WINDOW_MS }
            list.add(now)
        }
    }

    private fun clearLoginFailures(ip: String) {
        failedLogins.remove(ip)
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = HashMap<String, String>()
        for (pair in query.split('&')) {
            val eq = pair.indexOf('=')
            if (eq > 0) {
                val k = pair.substring(0, eq)
                val v = pair.substring(eq + 1)
                map[k] = v
            }
        }
        return map
    }

    private fun writeJsonResponse(
        out: OutputStream,
        status: String,
        json: String,
        extraHeaders: List<String> = emptyList()
    ) {
        writeBytesResponse(
            out = out,
            status = status,
            contentType = "application/json; charset=utf-8",
            body = json.toByteArray(Charsets.UTF_8),
            extraHeaders = extraHeaders
        )
    }

    private fun writeBytesResponse(
        out: OutputStream,
        status: String,
        contentType: String,
        body: ByteArray,
        extraHeaders: List<String> = emptyList()
    ) {
        val header = buildString {
            append("HTTP/1.1 $status\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Referrer-Policy: no-referrer\r\n")
            for (h in extraHeaders) {
                append("$h\r\n")
            }
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }
}
