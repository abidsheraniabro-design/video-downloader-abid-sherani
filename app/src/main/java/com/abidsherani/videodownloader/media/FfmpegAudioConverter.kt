package com.abidsherani.videodownloader.media

import com.abidsherani.videodownloader.util.PrivacyLogger
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

sealed interface ConversionResult {
    data class Success(val outputFile: File) : ConversionResult
    data class Failure(val reason: String) : ConversionResult
}

@Singleton
class FfmpegAudioConverter @Inject constructor() {

    suspend fun convertToMp3(
        inputFile: File,
        outputFile: File,
        bitrateKbps: Int,
        durationSeconds: Long,
        onProgress: (percent: Int) -> Unit
    ): ConversionResult = withContext(Dispatchers.IO) {
        val safeBitrate = when (bitrateKbps) {
            128, 192, 320 -> bitrateKbps
            else -> 192
        }

        if (outputFile.exists()) outputFile.delete()

        val durationMs = (durationSeconds * 1000L).coerceAtLeast(1L)
        val cmd = listOf(
            "-y",
            "-i", "\"${inputFile.absolutePath}\"",
            "-vn",
            "-c:a", "libmp3lame",
            "-b:a", "${safeBitrate}k",
            "-ar", "44100",
            "\"${outputFile.absolutePath}\""
        ).joinToString(" ")

        var lastReported = -1
        val session = FFmpegKit.executeAsync(
            cmd,
            { /* completion handled below synchronously via wait */ },
            { log -> PrivacyLogger.d("FFmpeg", log.message.orEmpty()) },
            { stats ->
                if (durationSeconds > 0) {
                    val pct = ((stats.time.toDouble() / durationMs) * 100.0)
                        .toInt()
                        .coerceIn(0, 99)
                    if (pct != lastReported) {
                        lastReported = pct
                        onProgress(pct)
                    }
                }
            }
        )

        // Wait cleanly for FFmpegKit session completion on Dispatchers.IO
        while (!session.state.name.equals("COMPLETED", ignoreCase = true) &&
            !session.state.name.equals("FAILED", ignoreCase = true)
        ) {
            kotlinx.coroutines.delay(150)
        }

        val returnCode = session.returnCode
        if (ReturnCode.isSuccess(returnCode) && outputFile.exists() && outputFile.length() > 0L) {
            onProgress(100)
            ConversionResult.Success(outputFile)
        } else {
            PrivacyLogger.e("FFmpeg", "MP3 conversion failed rc=${returnCode?.value}")
            ConversionResult.Failure("MP3 conversion failed (code=${returnCode?.value})")
        }
    }
}
