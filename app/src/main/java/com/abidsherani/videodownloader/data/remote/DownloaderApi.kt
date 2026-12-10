package com.abidsherani.videodownloader.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.POST

interface DownloaderApi {
    @POST("media/inspect")
    suspend fun inspectMedia(@Body request: InspectMediaRequest): Response<InspectMediaResponse>
}

@Serializable
data class InspectMediaRequest(
    @SerialName("url") val url: String,
    @SerialName("platform") val platform: String,
    @SerialName("client_version") val clientVersion: String
)

@Serializable
data class InspectMediaResponse(
    @SerialName("status") val status: String, // "AVAILABLE", "DRM_PROTECTED", "AUTH_REQUIRED", "UNSUPPORTED"
    @SerialName("status_message") val statusMessage: String? = null,
    @SerialName("canonical_url") val canonicalUrl: String,
    @SerialName("platform") val platform: String,
    @SerialName("title") val title: String? = null,
    @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
    @SerialName("duration_seconds") val durationSeconds: Long = 0L,
    @SerialName("formats") val formats: List<RemoteFormatDto> = emptyList()
)

@Serializable
data class RemoteFormatDto(
    @SerialName("format_id") val formatId: String,
    @SerialName("kind") val kind: String, // "VIDEO" or "AUDIO"
    @SerialName("label") val label: String, // e.g. "1080p", "720p", "MP3 320 kbps"
    @SerialName("height_px") val heightPx: Int? = null,
    @SerialName("bitrate_kbps") val bitrateKbps: Int? = null,
    @SerialName("size_bytes") val sizeBytes: Long,
    @SerialName("mime_type") val mimeType: String,
    @SerialName("download_url") val downloadUrl: String,
    @SerialName("is_drm_protected") val isDrmProtected: Boolean = false,
    @SerialName("is_available") val isAvailable: Boolean = true,
    @SerialName("requires_audio_conversion") val requiresAudioConversion: Boolean = false
)
