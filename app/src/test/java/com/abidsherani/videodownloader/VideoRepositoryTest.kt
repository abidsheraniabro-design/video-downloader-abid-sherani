package com.abidsherani.videodownloader

import com.abidsherani.videodownloader.data.local.DownloadDao
import com.abidsherani.videodownloader.data.remote.DownloaderApi
import com.abidsherani.videodownloader.data.remote.InspectMediaResponse
import com.abidsherani.videodownloader.data.remote.RemoteFormatDto
import com.abidsherani.videodownloader.data.repository.VideoRepository
import com.abidsherani.videodownloader.domain.model.MetadataResult
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException

class VideoRepositoryTest {

    private val api = mockk<DownloaderApi>()
    private val dao = mockk<DownloadDao>(relaxed = true)
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `filters out unavailable and DRM formats and never fakes 4K`() = runTest {
        coEvery { dao.getCachedMetadata(any()) } returns null
        coEvery { api.inspectMedia(any()) } returns Response.success(
            InspectMediaResponse(
                status = "AVAILABLE",
                canonicalUrl = "https://www.youtube.com/watch?v=abc123",
                platform = "YOUTUBE",
                title = "Sample Clip",
                durationSeconds = 90L,
                formats = listOf(
                    RemoteFormatDto("f4k", "VIDEO", "4K", 2160, null, 1000L, "video/mp4", "", isDrmProtected = false, isAvailable = false),
                    RemoteFormatDto("fdrm", "VIDEO", "1080p", 1080, null, 500L, "video/mp4", "https://cdn/1080.mp4", isDrmProtected = true, isAvailable = true),
                    RemoteFormatDto("f720", "VIDEO", "720p", 720, null, 250L, "video/mp4", "https://cdn/720.mp4", isDrmProtected = false, isAvailable = true),
                    RemoteFormatDto("mp3_192", "AUDIO", "MP3 192 kbps", null, 192, 40L, "audio/mpeg", "https://cdn/audio.m4a", isDrmProtected = false, isAvailable = true, requiresAudioConversion = true)
                )
            )
        )

        val repo = VideoRepository(api, dao, json)
        val result = repo.inspectUrl("https://www.youtube.com/watch?v=abc123")

        assertTrue(result is MetadataResult.Available)
        val formats = (result as MetadataResult.Available).metadata.availableFormats
        assertEquals(listOf("720p", "MP3 192 kbps"), formats.map { it.label })
        assertFalse(formats.any { it.label == "4K" })
    }

    @Test
    fun `returns clear permission message on HTTP 403 or DRM status`() = runTest {
        coEvery { dao.getCachedMetadata(any()) } returns null
        coEvery { api.inspectMedia(any()) } returns Response.error(403, "Forbidden".toResponseBody())

        val repo = VideoRepository(api, dao, json)
        val result = repo.inspectUrl("https://www.instagram.com/reel/private123/")

        assertTrue(result is MetadataResult.NotSupportedOrRestricted)
        assertTrue((result as MetadataResult.NotSupportedOrRestricted).reason.contains("Not supported / requires permission"))
    }

    @Test
    fun `retries transient IOException and uses cache on second call`() = runTest {
        coEvery { dao.getCachedMetadata(any()) } returns null
        coEvery { api.inspectMedia(any()) } throws IOException("timeout") andThen Response.success(
            InspectMediaResponse(
                status = "AVAILABLE",
                canonicalUrl = "https://www.tiktok.com/@u/video/123",
                platform = "TIKTOK",
                title = "TikTok Demo",
                formats = listOf(
                    RemoteFormatDto("f360", "VIDEO", "360p", 360, null, 120L, "video/mp4", "https://cdn/360.mp4")
                )
            )
        )

        val repo = VideoRepository(api, dao, json)
        val first = repo.inspectUrl("https://www.tiktok.com/@u/video/123")
        val second = repo.inspectUrl("https://www.tiktok.com/@u/video/123")

        assertTrue(first is MetadataResult.Available)
        assertTrue(second is MetadataResult.Available)
        coVerify(exactly = 2) { api.inspectMedia(any()) }
    }
}
