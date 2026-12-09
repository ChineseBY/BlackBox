package com.example.domain

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import androidx.core.content.ContextCompat
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Calendar

data class DeviceTelemetry(
    val batteryLevelPct: Int = 100,
    val isCharging: Boolean = false,
    val batteryTempC: Float = 0f,
    val availableDiskBytes: Long = 0L,
    val totalDiskBytes: Long = 0L,
    val lanAddresses: List<String> = emptyList(),
    val cameraGranted: Boolean = false,
    val audioGranted: Boolean = false,
    val notificationsGranted: Boolean = true,
    val allFilesAccessGranted: Boolean = false,
    val activeStoragePath: String = "",
    val ignoringBatteryOptimizations: Boolean = false,
    val currentMinuteOfDay: Int = 0
) {
    val allCorePermissionsGranted: Boolean
        get() = cameraGranted && audioGranted && notificationsGranted
}

object DeviceTelemetryMonitor {

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
    }

    @Suppress("DEPRECATION")
    fun publicBlackBoxRootDir(): File {
        return File(Environment.getExternalStorageDirectory(), "BlackBox")
    }

    fun fallbackMediaRootDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "BlackBox")
    }

    fun legacyMediaRootDir(context: Context): File {
        val base = context.getExternalFilesDir(null) ?: context.filesDir
        return File(base, "quietguard_media")
    }

    /**
     * Resolves the active root directory for recordings:
     * - When All Files Access is granted on Android 11+ (or pre-Android 11): /storage/emulated/0/BlackBox
     * - Otherwise falls back cleanly to app-scoped external storage /BlackBox so recording never fails.
     */
    fun mediaRootDir(context: Context): File {
        if (hasAllFilesAccess()) {
            val pub = publicBlackBoxRootDir()
            val ready = runCatching {
                (pub.exists() || pub.mkdirs()) && pub.isDirectory && pub.canWrite()
            }.getOrDefault(false)
            if (ready) return pub
        }
        return fallbackMediaRootDir(context).apply { mkdirs() }
    }

    fun allowedMediaRoots(context: Context): List<File> {
        return listOf(
            publicBlackBoxRootDir(),
            fallbackMediaRootDir(context),
            legacyMediaRootDir(context)
        ).distinctBy { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
    }

    fun readSnapshot(context: Context): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) (level * 100) / scale else 100
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
        val tempTenths = batteryIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = tempTenths / 10f

        val storageDir = mediaRootDir(context)
        val statFs = runCatching { StatFs(storageDir.absolutePath) }.getOrNull()
        val availBytes = statFs?.availableBytes ?: 0L
        val totalBytes = statFs?.totalBytes ?: 0L

        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringOpt = pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false

        val camGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        val micGranted = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }

        val cal = Calendar.getInstance()
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)

        return DeviceTelemetry(
            batteryLevelPct = pct,
            isCharging = charging,
            batteryTempC = tempC,
            availableDiskBytes = availBytes,
            totalDiskBytes = totalBytes,
            lanAddresses = findLanIpv4Addresses(),
            cameraGranted = camGranted,
            audioGranted = micGranted,
            notificationsGranted = notifGranted,
            allFilesAccessGranted = hasAllFilesAccess(),
            activeStoragePath = storageDir.absolutePath,
            ignoringBatteryOptimizations = ignoringOpt,
            currentMinuteOfDay = minuteOfDay
        )
    }

    private fun findLanIpv4Addresses(): List<String> {
        val ips = mutableListOf<String>()
        runCatching {
            val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching
            while (interfaces.hasMoreElements()) {
                val nif = interfaces.nextElement()
                if (!nif.isUp || nif.isLoopback) continue
                val addrs = nif.inetAddresses
                while (addrs.hasMoreElements()) {
                    val addr = addrs.nextElement()
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        addr.hostAddress?.let { ips.add(it) }
                    }
                }
            }
        }
        return ips.distinct()
    }
}
