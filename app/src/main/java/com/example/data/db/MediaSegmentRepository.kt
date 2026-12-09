package com.example.data.db

import com.example.data.model.TrackType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import java.io.File

data class StorageUsageSummary(
    val videoBytes: Long = 0L,
    val audioBytes: Long = 0L,
    val videoCount: Int = 0,
    val audioCount: Int = 0
) {
    val totalBytes: Long get() = videoBytes + audioBytes
}

class MediaSegmentRepository(private val dao: MediaSegmentDao) {

    fun observeSegmentsInRange(rangeStartMs: Long, rangeEndMs: Long): Flow<List<MediaSegmentEntity>> =
        dao.observeSegmentsInRange(rangeStartMs, rangeEndMs)

    fun observeStorageUsage(): Flow<StorageUsageSummary> = combine(
        dao.observeTotalBytesByTrack(TrackType.VIDEO.key),
        dao.observeTotalBytesByTrack(TrackType.AUDIO.key),
        dao.observeCountByTrack(TrackType.VIDEO.key),
        dao.observeCountByTrack(TrackType.AUDIO.key)
    ) { videoBytes, audioBytes, videoCount, audioCount ->
        StorageUsageSummary(
            videoBytes = videoBytes,
            audioBytes = audioBytes,
            videoCount = videoCount,
            audioCount = audioCount
        )
    }

    suspend fun insertSegment(segment: MediaSegmentEntity): Long = dao.insert(segment)

    suspend fun updateSegment(segment: MediaSegmentEntity) = dao.update(segment)

    suspend fun getSegmentById(id: Long): MediaSegmentEntity? = dao.getById(id)

    suspend fun deleteSegmentAndFile(segment: MediaSegmentEntity) {
        runCatching {
            val file = File(segment.filePath)
            if (file.exists()) {
                file.delete()
            }
        }
        dao.deleteById(segment.id)
    }

    suspend fun getOldestSegments(trackType: TrackType, limit: Int): List<MediaSegmentEntity> =
        dao.getOldestSegments(trackType.key, limit)

    suspend fun getSegmentsBefore(trackType: TrackType, cutoffMs: Long): List<MediaSegmentEntity> =
        dao.getSegmentsBefore(trackType.key, cutoffMs)
}
