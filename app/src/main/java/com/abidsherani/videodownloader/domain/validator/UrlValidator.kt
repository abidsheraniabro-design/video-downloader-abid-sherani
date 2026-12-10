package com.abidsherani.videodownloader.domain.validator

import com.abidsherani.videodownloader.domain.model.Platform
import java.net.URI

data class ParsedVideoUrl(
    val canonicalUrl: String,
    val platform: Platform
)

object UrlValidator {

    private val urlExtractRegex = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    private val youtubeHosts = setOf("youtube.com", "www.youtube.com", "m.youtube.com", "youtu.be", "music.youtube.com")
    private val instagramHosts = setOf("instagram.com", "www.instagram.com", "m.instagram.com")
    private val facebookHosts = setOf("facebook.com", "www.facebook.com", "m.facebook.com", "fb.watch", "www.fb.watch")
    private val tiktokHosts = setOf("tiktok.com", "www.tiktok.com", "vm.tiktok.com", "vt.tiktok.com", "m.tiktok.com")

    fun extractFirstSupportedUrl(rawText: String?): ParsedVideoUrl? {
        if (rawText.isNullOrBlank()) return null
        val matches = urlExtractRegex.findAll(rawText.trim())
        for (match in matches) {
            val parsed = validate(match.value)
            if (parsed != null) return parsed
        }
        return null
    }

    fun validate(rawUrl: String): ParsedVideoUrl? {
        val trimmed = rawUrl.trim().trimEnd('.', ',', ';', ')', ']')
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "https" && scheme != "http") return null
        val host = uri.host?.lowercase() ?: return null
        val path = uri.path.orEmpty()

        val platform = when {
            host in youtubeHosts && isValidYouTubePath(host, path, uri.query) -> Platform.YOUTUBE
            host in instagramHosts && isValidInstagramPath(path) -> Platform.INSTAGRAM
            host in facebookHosts && isValidFacebookPath(host, path) -> Platform.FACEBOOK
            host in tiktokHosts && isValidTikTokPath(path) -> Platform.TIKTOK
            else -> return null
        }

        val cleanUri = URI(
            "https",
            host,
            path,
            sanitizeQuery(platform, uri.query),
            null
        ).toString()

        return ParsedVideoUrl(canonicalUrl = cleanUri, platform = platform)
    }

    private fun isValidYouTubePath(host: String, path: String, query: String?): Boolean {
        if (host == "youtu.be") return path.length > 1
        return path.startsWith("/watch") && !query.isNullOrBlank() && query.contains("v=") ||
            path.startsWith("/shorts/") && path.length > "/shorts/".length ||
            path.startsWith("/live/") && path.length > "/live/".length
    }

    private fun isValidInstagramPath(path: String): Boolean {
        return path.startsWith("/reel/") || path.startsWith("/reels/") ||
            path.startsWith("/p/") || path.startsWith("/tv/")
    }

    private fun isValidFacebookPath(host: String, path: String): Boolean {
        if (host.endsWith("fb.watch")) return path.length > 1
        return path.contains("/videos/") || path.startsWith("/reel/") ||
            path.startsWith("/watch") || path.startsWith("/share/v/") || path.startsWith("/share/r/")
    }

    private fun isValidTikTokPath(path: String): Boolean {
        return path.contains("/video/") || path.startsWith("/t/") || path.length > 1
    }

    private fun sanitizeQuery(platform: Platform, rawQuery: String?): String? {
        if (rawQuery.isNullOrBlank()) return null
        if (platform != Platform.YOUTUBE) return null
        val vParam = rawQuery.split('&').firstOrNull { it.startsWith("v=") }
        return vParam
    }
}
