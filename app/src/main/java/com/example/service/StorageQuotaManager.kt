package com.example.service

import android.content.Context
import android.os.StatFs
import com.example.data.db.MediaSegmentDao
import com.example.data.db.MediaSegmentRepository
import com.example.data.model.MonitorConfig
import com.example.data.model.TrackType
import com.example.domain.DeviceTelemetryMonitor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CleanupResult(
    val deletedSegments: Int,
    val deletedOrphans: Int,
    val freedBytes: Long
)

/**
 * Enforces the 20 GB (configurable) total cap, independent Video/Audio track quotas,
 * low-disk protection, and orphan file cleanup via strict FIFO eviction.
 * Organizes recordings in daily date subfolders: BlackBox/YYYY_MM_DD/
 */
class StorageQuotaManager(
    private val context: Context,
    private val dao: MediaSegmentDao,
    private val repository: MediaSegmentRepository
) {
    companion object {
        private const val BYTES_PER_GB = 1024L * 1024L * 1024L
        private const val LOW_DISK_SAFETY_BYTES = 512L * 1024L * 1024L // Keep at least 512 MB free on tablet
        private const val ORPHAN_GRACE_MS = 120_000L // Never touch files modified within last 2 minutes
    }

    /**
     * Returns daily recording directory such as /storage/emulated/0/BlackBox/2025_02_23
     */
    fun dayDir(timestampMs: Long = System.currentTimeMillis()): File {
        val dayFolder = SimpleDateFormat("yyyy_MM_dd", Locale.US).format(Date(timestampMs))
        val root = DeviceTelemetryMonitor.mediaRootDir(context)
        val dir = File(root, dayFolder)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun videoDir(timestampMs: Long = System.currentTimeMillis()): File = dayDir(timestampMs)

    fun audioDir(timestampMs: Long = System.currentTimeMillis()): File = dayDir(timestampMs)

    suspend fun enforceQuota(
        config: MonitorConfig,
        activeFilePaths: Set<String> = emptySet()
    ): CleanupResult = withContext(Dispatchers.IO) {
        if (!config.autoCleanupEnabled) {
            return@withContext CleanupResult(0, 0, 0L)
        }

        var deletedSegments = 0
        var deletedOrphans = 0
        var freedBytes = 0L

        val allIndexed = dao.getAllSnapshot()
        val indexedPaths = allIndexed.map { it.filePath }.toHashSet()

        // 1. Remove DB rows whose underlying file was manually removed
        for (seg in allIndexed) {
            if (!File(seg.filePath).exists()) {
                dao.deleteById(seg.id)
            }
        }

        // 2. Remove unindexed orphan media files across all BlackBox daily subfolders
        val now = System.currentTimeMillis()
        val roots = DeviceTelemetryMonitor.allowedMediaRoots(context).filter { it.exists() && it.isDirectory }
        roots.forEach { root ->
            val subDirs = root.listFiles()?.filter { it.isDirectory }.orEmpty()
            subDirs.forEach { dir ->
                dir.listFiles()?.forEach { file ->
                    if (!file.isFile) return@forEach
                    val lower = file.name.lowercase(Locale.US)
                    if (!lower.endsWith(".mp4") && !lower.endsWith(".m4a")) return@forEach
                    val path = file.absolutePath
                    if (path in activeFilePaths || path in indexedPaths) return@forEach
                    if (now - file.lastModified() > ORPHAN_GRACE_MS || file.length() == 0L) {
                        val len = file.length()
                        if (file.delete()) {
                            deletedOrphans++
                            freedBytes += len
                        }
                    }
                }
            }
        }

        // 3. Enforce per-track FIFO quotas (Video cap = totalCap - audioReservedCap; Audio cap = audioReservedCap)
        val videoCapBytes = (config.effectiveVideoCapGb * BYTES_PER_GB).toLong()
        val audioCapBytes = (config.audioReservedCapGb * BYTES_PER_GB).toLong()
        val totalCapBytes = (config.totalStorageCapGb * BYTES_PER_GB).toLong()

        val videoEvict = evictTrackToTarget(
            trackType = TrackType.VIDEO,
            triggerCapBytes = (videoCapBytes * 0.95).toLong(),
            targetBytes = (videoCapBytes * 0.90).toLong(),
            activeFilePaths = activeFilePaths
        )
        deletedSegments += videoEvict.first
        freedBytes += videoEvict.second

        val audioEvict = evictTrackToTarget(
            trackType = TrackType.AUDIO,
            triggerCapBytes = (audioCapBytes * 0.95).toLong(),
            targetBytes = (audioCapBytes * 0.90).toLong(),
            activeFilePaths = activeFilePaths
        )
        deletedSegments += audioEvict.first
        freedBytes += audioEvict.second

        // 4. Global total cap & physical disk free space safety net
        val currentSnapshot = dao.getAllSnapshot()
        var currentTotal = currentSnapshot.sumOf { it.fileSizeBytes }
        val freeBytes = runCatching {
            StatFs(DeviceTelemetryMonitor.mediaRootDir(context).absolutePath).availableBytes
        }.getOrDefault(Long.MAX_VALUE)

        if (currentTotal > totalCapBytes || freeBytes < LOW_DISK_SAFETY_BYTES) {
            val needToFree = maxOf(
                currentTotal - (totalCapBytes * 0.92).toLong(),
                LOW_DISK_SAFETY_BYTES - freeBytes
            ).coerceAtLeast(0L)

            if (needToFree > 0L) {
                val candidates = currentSnapshot
                    .filter { it.filePath !in activeFilePaths }
                    .sortedWith(compareBy<com.example.data.db.MediaSegmentEntity> {
                        if (it.trackType == TrackType.VIDEO.key) 0 else 1
                    }.thenBy { it.startTimeMs })

                var freedNow = 0L
                for (seg in candidates) {
                    if (freedNow >= needToFree) break
                    repository.deleteSegmentAndFile(seg)
                    deletedSegments++
                    freedNow += seg.fileSizeBytes
                    freedBytes += seg.fileSizeBytes
                    currentTotal -= seg.fileSizeBytes
                }
            }
        }

        // 5. Remove empty historical date folders (keep today's folder)
        val todayName = SimpleDateFormat("yyyy_MM_dd", Locale.US).format(Date(now))
        roots.forEach { root ->
            root.listFiles()?.filter { it.isDirectory && it.name != todayName }?.forEach { dir ->
                if (dir.listFiles()?.isEmpty() == true) {
                    runCatching { dir.delete() }
                }
            }
        }

        CleanupResult(deletedSegments, deletedOrphans, freedBytes)
    }

    private suspend fun evictTrackToTarget(
        trackType: TrackType,
        triggerCapBytes: Long,
        targetBytes: Long,
        activeFilePaths: Set<String>
    ): Pair<Int, Long> {
        val all = dao.getAllSnapshot().filter { it.trackType == trackType.key }
        var total = all.sumOf { it.fileSizeBytes }
        if (total <= triggerCapBytes) return 0 to 0L

        var count = 0
        var freed = 0L
        val oldestFirst = all
            .filter { it.filePath !in activeFilePaths }
            .sortedBy { it.startTimeMs }

        for (seg in oldestFirst) {
            if (total <= targetBytes) break
            repository.deleteSegmentAndFile(seg)
            total -= seg.fileSizeBytes
            freed += seg.fileSizeBytes
            count++
        }
        return count to freed
    }
}
