package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaSegmentDao {

    @Query(
        """
        SELECT * FROM media_segments
        WHERE endTimeMs > :rangeStartMs AND startTimeMs < :rangeEndMs
        ORDER BY startTimeMs ASC
        """
    )
    fun observeSegmentsInRange(rangeStartMs: Long, rangeEndMs: Long): Flow<List<MediaSegmentEntity>>

    @Query("SELECT COALESCE(SUM(fileSizeBytes), 0) FROM media_segments WHERE trackType = :trackType")
    fun observeTotalBytesByTrack(trackType: String): Flow<Long>

    @Query("SELECT COUNT(*) FROM media_segments WHERE trackType = :trackType")
    fun observeCountByTrack(trackType: String): Flow<Int>

    @Query("SELECT * FROM media_segments WHERE trackType = :trackType ORDER BY startTimeMs ASC LIMIT :limit")
    suspend fun getOldestSegments(trackType: String, limit: Int): List<MediaSegmentEntity>

    @Query("SELECT * FROM media_segments WHERE trackType = :trackType AND endTimeMs < :cutoffMs ORDER BY startTimeMs ASC")
    suspend fun getSegmentsBefore(trackType: String, cutoffMs: Long): List<MediaSegmentEntity>

    @Query("SELECT * FROM media_segments WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MediaSegmentEntity?

    @Query("SELECT * FROM media_segments")
    suspend fun getAllSnapshot(): List<MediaSegmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(segment: MediaSegmentEntity): Long

    @Update
    suspend fun update(segment: MediaSegmentEntity)

    @Query("DELETE FROM media_segments WHERE id = :id")
    suspend fun deleteById(id: Long)
}
