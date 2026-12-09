package com.example.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.data.prefs.MonitorConfigRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Automatically restores background monitoring after tablet reboot when autoStartOnBoot is enabled.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val config = MonitorConfigRepository(context.applicationContext).configFlow.first()
                if (config.autoStartOnBoot && (config.videoEnabled || config.audioEnabled)) {
                    MonitoringService.start(context.applicationContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
