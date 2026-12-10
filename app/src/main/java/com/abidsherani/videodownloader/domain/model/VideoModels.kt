package com.abidsherani.videodownloader.domain.model

enum class Platform(val displayName: String) {
    YOUTUBE("YouTube"),
    INSTAGRAM("Instagram"),
    FACEBOOK("Facebook"),
    TIKTOK("TikTok")
}

enum class MediaType {
    VIDEO,
    AUDIO_MP3
}

enum class VideoQualityRank(val label: String, val heightPx: Int) {
    Q_4K("4K", 2160),
    Q_1080P("1080p", 1080),
    Q_720P("720p", 720),
    Q_480P("480p", 480),
    Q_360P("360p", 360),
    Q_240P("240p", 240),
    Q_144P("144p", 144)
}

enum class AudioBitrateRank(val label: String, val kbps: Int) {
    MP3_320("MP3 320 kbps", 320),
    MP3_192("MP3 192 kbps", 192),
    MP3_128("MP3 128 kbps", 128)
}

data class QualityOption(
    val formatId: String,
    val label: String,
    val mediaType: MediaType,
    val heightPx: Int? = null,
    val bitrateKbps: Int? = null,
    val estimatedBytes: Long,
    val mimeType: String,
    val downloadUrl: String,
    val requiresAudioConversion: Boolean = false
)

data class VideoMetadata(
    val canonicalUrl: String,
    val platform: Platform,
    val title: String,
    val thumbnailUrl: String?,
    val durationSeconds: Long,
    val availableFormats: List<QualityOption>,
    val fetchedAtEpochMs: Long = System.currentTimeMillis()
)

sealed interface MetadataResult {
    data class Available(val metadata: VideoMetadata) : MetadataResult
    data class NotSupportedOrRestricted(val reason: String) : MetadataResult
    data class InvalidUrl(val rawInputHint: String) : MetadataResult
    data class NetworkError(val message: String) : MetadataResult
}

enum class DownloadStatus {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    CONVERTING,
    COMPLETED,
    FAILED,
    CANCELLED
}
