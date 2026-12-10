package com.abidsherani.videodownloader.data.repository

import com.abidsherani.videodownloader.BuildConfig
import com.abidsherani.videodownloader.data.local.DownloadDao
import com.abidsherani.videodownloader.data.local.MetadataCacheEntity
import com.abidsherani.videodownloader.data.remote.DownloaderApi
import com.abidsherani.videodownloader.data.remote.InspectMediaRequest
import com.abidsherani.videodownloader.data.remote.InspectMediaResponse
import com.abidsherani.videodownloader.domain.model.MediaType
import com.abidsherani.videodownloader.domain.model.MetadataResult
import com.abidsherani.videodownloader.domain.model.Platform
import com.abidsherani.videodownloader.domain.model.QualityOption
import com.abidsherani.videodownloader.domain.model.VideoMetadata
import com.abidsherani.videodownloader.domain.validator.UrlValidator
import com.abidsherani.videodownloader.util.PrivacyLogger
import kotlinx.coroutines.delay
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class VideoRepository @Inject constructor(
    private val api: DownloaderApi,
    private val downloadDao: DownloadDao,
    private val json: Json
) {
    private val memoryCache = object : LinkedHashMap<String, VideoMetadata>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, VideoMetadata>?): Boolean {
            return size > 32
        }
    }

    suspend fun inspectUrl(rawInput: String): MetadataResult {
        val parsed = UrlValidator.extractFirstSupportedUrl(rawInput)
            ?: return MetadataResult.InvalidUrl(rawInputHint = rawInput.take(64))

        val now = System.currentTimeMillis()
        synchronized(memoryCache) { memoryCache[parsed.canonicalUrl] }?.let { cached ->
            if (now - cached.fetchedAtEpochMs < CACHE_TTL_MS) {
                PrivacyLogger.d("VideoRepo", "Memory cache hit for hash=${PrivacyLogger.hashUrl(parsed.canonicalUrl)}")
                return MetadataResult.Available(cached)
            }
        }

        downloadDao.getCachedMetadata(parsed.canonicalUrl)?.let { diskCache ->
            if (now - diskCache.cachedAtMs < CACHE_TTL_MS) {
                val dto = runCatching { json.decodeFromString<InspectMediaResponse>(diskCache.payloadJson) }.getOrNull()
                if (dto != null) {
                    val mapped = mapResponseToResult(dto, parsed.platform, diskCache.cachedAtMs)
                    if (mapped is MetadataResult.Available) {
                        synchronized(memoryCache) { memoryCache[parsed.canonicalUrl] = mapped.metadata }
                    }
                    return mapped
                }
            }
        }

        val response = fetchWithRetry(
            InspectMediaRequest(
                url = parsed.canonicalUrl,
                platform = parsed.platform.name,
                clientVersion = BuildConfig.VERSION_NAME
            )
        ) ?: return MetadataResult.NetworkError("Unable to reach metadata service after retries.")

        if (response.code() in listOf(401, 403, 451)) {
            return MetadataResult.NotSupportedOrRestricted("Not supported / requires permission")
        }

        if (!response.isSuccessful) {
            return MetadataResult.NetworkError("Service returned HTTP ${response.code()}")
        }

        val body = response.body() ?: return MetadataResult.NetworkError("Empty metadata response")
        val result = mapResponseToResult(body, parsed.platform, now)

        if (result is MetadataResult.Available) {
            synchronized(memoryCache) { memoryCache[parsed.canonicalUrl] = result.metadata }
            downloadDao.upsertMetadataCache(
                MetadataCacheEntity(
                    canonicalUrl = parsed.canonicalUrl,
                    payloadJson = json.encodeToString(body),
                    cachedAtMs = now
                )
            )
        }
        return result
    }

    suspend fun clearCache() {
        synchronized(memoryCache) { memoryCache.clear() }
        downloadDao.clearMetadataCache()
    }

    internal fun mapResponseToResult(
        dto: InspectMediaResponse,
        platform: Platform,
        timestampMs: Long
    ): MetadataResult {
        if (dto.status != "AVAILABLE") {
            return MetadataResult.NotSupportedOrRestricted(
                dto.statusMessage ?: "Not supported / requires permission"
            )
        }

        // Only expose genuinely available, non-DRM formats. Never fabricate qualities.
        val validFormats = dto.formats
            .filter { it.isAvailable && !it.isDrmProtected && it.downloadUrl.isNotBlank() }
            .map { fmt ->
                val type = if (fmt.kind.equals("AUDIO", ignoreCase = true)) {
                    MediaType.AUDIO_MP3
                } else {
                    MediaType.VIDEO
                }
                QualityOption(
                    formatId = fmt.formatId,
                    label = fmt.label,
                    mediaType = type,
                    heightPx = fmt.heightPx,
                    bitrateKbps = fmt.bitrateKbps,
                    estimatedBytes = fmt.sizeBytes.coerceAtLeast(0L),
                    mimeType = fmt.mimeType,
                    downloadUrl = fmt.downloadUrl,
                    requiresAudioConversion = fmt.requiresAudioConversion
                )
            }
            .sortedWith(
                compareBy<QualityOption> { it.mediaType.ordinal }
                    .thenByDescending { it.heightPx ?: 0 }
                    .thenByDescending { it.bitrateKbps ?: 0 }
            )

        if (validFormats.isEmpty()) {
            return MetadataResult.NotSupportedOrRestricted("Not supported / requires permission")
        }

        val metadata = VideoMetadata(
            canonicalUrl = dto.canonicalUrl,
            platform = platform,
            title = dto.title?.takeIf { it.isNotBlank() } ?: "${platform.displayName} Video",
            thumbnailUrl = dto.thumbnailUrl,
            durationSeconds = dto.durationSeconds.coerceAtLeast(0L),
            availableFormats = validFormats,
            fetchedAtEpochMs = timestampMs
        )
        return MetadataResult.Available(metadata)
    }

    private suspend fun fetchWithRetry(
        request: InspectMediaRequest,
        maxAttempts: Int = 3
    ): retrofit2.Response<InspectMediaResponse>? {
        var attempt = 0
        var backoffMs = 400L
        while (attempt < maxAttempts) {
            try {
                val res = api.inspectMedia(request)
                if (res.isSuccessful || res.code() in 400..499) {
                    return res
                }
            } catch (io: IOException) {
                PrivacyLogger.w("VideoRepo", "Attempt ${attempt + 1} failed: ${io.message}", io)
            }
            attempt++
            if (attempt < maxAttempts) {
                delay(backoffMs)
                backoffMs *= 2
            }
        }
        return null
    }

    companion object {
        private const val CACHE_TTL_MS = 15 * 60 * 1000L
    }
}
