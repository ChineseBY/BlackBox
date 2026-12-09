package com.example.server

import android.content.Context
import com.example.data.model.MonitorConfig
import com.example.data.prefs.MonitorConfigRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Application-scoped controller that keeps the EmbeddedHttpServer strictly synchronized
 * with MonitorConfig (serverEnabled, serverPort, serverPasswordHash).
 * Works cleanly both while the UI is open and while MonitoringService runs in the background.
 */
object EmbeddedServerController {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observerJob: Job? = null
    private var server: EmbeddedHttpServer? = null

    @Volatile
    private var latestConfig: MonitorConfig = MonitorConfig()

    private var lastPasswordHash: String? = null

    @Synchronized
    fun ensureInitialized(context: Context) {
        if (observerJob?.isActive == true) return
        val appCtx = context.applicationContext
        val repo = MonitorConfigRepository(appCtx)
        val srv = EmbeddedHttpServer(appCtx) { latestConfig }
        server = srv

        observerJob = scope.launch {
            repo.configFlow.collect { cfg ->
                val prevHash = lastPasswordHash
                latestConfig = cfg
                lastPasswordHash = cfg.serverPasswordHash

                // Immediately invalidate active browser sessions whenever password changes
                if (prevHash != null && prevHash != cfg.serverPasswordHash) {
                    srv.invalidateAllSessions()
                }

                if (cfg.serverEnabled) {
                    if (!srv.isRunning || srv.boundPort != cfg.serverPort) {
                        srv.start(cfg.serverPort)
                    }
                } else {
                    if (srv.isRunning) {
                        srv.stop()
                    }
                }
            }
        }
    }
}
