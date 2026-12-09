package com.example.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "media_segments",
    indices = [
        Index(value = ["trackType", "startTimeMs"]),
        Index(value = ["startTimeMs"])
    ]
)
data class MediaSegmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackType: String, // "VIDEO" or "AUDIO"
    val startTimeMs: Long,
    val endTimeMs: Long,
    val durationMs: Long,
    val filePath: String,
    val fileSizeBytes: Long,
    val codecSummary: String,
    val isFinalized: Boolean = true
)
