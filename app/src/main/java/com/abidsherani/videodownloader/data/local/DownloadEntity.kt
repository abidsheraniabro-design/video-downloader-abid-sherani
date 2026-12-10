package com.abidsherani.videodownloader.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.abidsherani.videodownloader.domain.model.DownloadStatus
import com.abidsherani.videodownloader.domain.model.MediaType

@Entity(
    tableName = "download_history",
    indices = [
        Index(value = ["status"]),
        Index(value = ["created_at_ms"]),
        Index(value = ["media_type"])
    ]
)
data class DownloadEntity(
    @PrimaryKey
    @ColumnInfo(name = "id")
    val id: String,

    @ColumnInfo(name = "source_url")
    val sourceUrl: String,

    @ColumnInfo(name = "source_url_hash")
    val sourceUrlHash: String,

    @ColumnInfo(name = "platform")
    val platform: String,

    @ColumnInfo(name = "title")
    val title: String,

    @ColumnInfo(name = "thumbnail_url")
    val thumbnailUrl: String?,

    @ColumnInfo(name = "duration_seconds")
    val durationSeconds: Long,

    @ColumnInfo(name = "format_id")
    val formatId: String,

    @ColumnInfo(name = "quality_label")
    val qualityLabel: String,

    @ColumnInfo(name = "media_type")
    val mediaType: MediaType,

    @ColumnInfo(name = "bitrate_kbps")
    val bitrateKbps: Int?,

    @ColumnInfo(name = "download_url")
    val downloadUrl: String,

    @ColumnInfo(name = "mime_type")
    val mimeType: String,

    @ColumnInfo(name = "requires_audio_conversion")
    val requiresAudioConversion: Boolean,

    @ColumnInfo(name = "total_bytes")
    val totalBytes: Long,

    @ColumnInfo(name = "downloaded_bytes")
    val downloadedBytes: Long = 0L,

    @ColumnInfo(name = "progress_percent")
    val progressPercent: Int = 0,

    @ColumnInfo(name = "status")
    val status: DownloadStatus = DownloadStatus.QUEUED,

    @ColumnInfo(name = "temp_file_path")
    val tempFilePath: String? = null,

    @ColumnInfo(name = "etag")
    val etag: String? = null,

    @ColumnInfo(name = "output_uri")
    val outputUri: String? = null,

    @ColumnInfo(name = "error_message")
    val errorMessage: String? = null,

    @ColumnInfo(name = "created_at_ms")
    val createdAtMs: Long = System.currentTimeMillis(),

    @ColumnInfo(name = "updated_at_ms")
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(tableName = "metadata_cache")
data class MetadataCacheEntity(
    @PrimaryKey
    @ColumnInfo(name = "canonical_url")
    val canonicalUrl: String,

    @ColumnInfo(name = "payload_json")
    val payloadJson: String,

    @ColumnInfo(name = "cached_at_ms")
    val cachedAtMs: Long
)
