package com.abidsherani.videodownloader.download

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.abidsherani.videodownloader.R
import com.abidsherani.videodownloader.VideoDownloaderApp
import com.abidsherani.videodownloader.data.local.DownloadDao
import com.abidsherani.videodownloader.data.local.DownloadEntity
import com.abidsherani.videodownloader.domain.model.DownloadStatus
import com.abidsherani.videodownloader.domain.model.MediaType
import com.abidsherani.videodownloader.media.ConversionResult
import com.abidsherani.videodownloader.media.FfmpegAudioConverter
import com.abidsherani.videodownloader.util.PrivacyLogger
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

@HiltWorker
class DownloadWorker @AssistedInject constructor(
    @Assisted private val appContext: Context,
    @Assisted params: WorkerParameters,
    private val downloadDao: DownloadDao,
    private val okHttpClient: OkHttpClient,
    private val ffmpegAudioConverter: FfmpegAudioConverter,
    private val scopedStorageSaver: ScopedStorageSaver
) : CoroutineWorker(appContext, params) {

    private val notificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val downloadId = inputData.getString(KEY_DOWNLOAD_ID) ?: return@withContext Result.failure()
        val entity = downloadDao.getById(downloadId) ?: return@withContext Result.failure()

        val notifId = downloadId.hashCode()
        setForeground(createForegroundInfo(notifId, entity, 0, isConverting = false))

        val tempDir = File(appContext.cacheDir, "dl_tmp").apply { mkdirs() }
        val tempFile = entity.tempFilePath?.let { File(it) }
            ?: File(tempDir, "${entity.id}.part")

        var downloadedBytes = if (tempFile.exists()) tempFile.length() else 0L
        downloadDao.updateProgress(
            id = downloadId,
            downloadedBytes = downloadedBytes,
            totalBytes = entity.totalBytes,
            progress = computePercent(downloadedBytes, entity.totalBytes),
            status = DownloadStatus.DOWNLOADING,
            tempFilePath = tempFile.absolutePath
        )

        val requestBuilder = Request.Builder().url(entity.downloadUrl)
        if (downloadedBytes > 0L) {
            requestBuilder.header("Range", "bytes=$downloadedBytes-")
            entity.etag?.let { requestBuilder.header("If-Range", it) }
        }

        val response = try {
            okHttpClient.newCall(requestBuilder.build()).execute()
        } catch (t: Throwable) {
            PrivacyLogger.e("DownloadWorker", "Network failure for id=$downloadId", t)
            downloadDao.updateTerminalState(
                id = downloadId,
                status = DownloadStatus.FAILED,
                progress = computePercent(downloadedBytes, entity.totalBytes),
                errorMessage = appContext.getString(R.string.notif_failed)
            )
            postTerminalNotification(notifId, entity.title, appContext.getString(R.string.notif_failed))
            return@withContext Result.retry()
        }

        response.use { res ->
            if (!res.isSuccessful && res.code != 206) {
                downloadDao.updateTerminalState(
                    id = downloadId,
                    status = DownloadStatus.FAILED,
                    progress = 0,
                    errorMessage = "HTTP ${res.code}"
                )
                postTerminalNotification(notifId, entity.title, appContext.getString(R.string.notif_failed))
                return@withContext Result.failure()
            }

            val isResumed = res.code == 206
            if (!isResumed && tempFile.exists()) {
                tempFile.delete()
                downloadedBytes = 0L
            }

            val contentLength = res.body?.contentLength() ?: -1L
            val totalBytes = when {
                isResumed && contentLength > 0 -> downloadedBytes + contentLength
                contentLength > 0 -> contentLength
                else -> entity.totalBytes
            }
            val etag = res.header("ETag")
            val bodyStream = res.body?.byteStream() ?: return@withContext Result.failure()

            val buffer = ByteArray(16 * 1024)
            var lastNotifyMs = 0L

            FileOutputStream(tempFile, isResumed).use { fos ->
                bodyStream.use { input ->
                    while (true) {
                        val current = downloadDao.getById(downloadId)
                        if (current?.status == DownloadStatus.PAUSED) {
                            downloadDao.updateProgress(
                                id = downloadId,
                                downloadedBytes = downloadedBytes,
                                totalBytes = totalBytes,
                                progress = computePercent(downloadedBytes, totalBytes),
                                status = DownloadStatus.PAUSED,
                                tempFilePath = tempFile.absolutePath,
                                etag = etag
                            )
                            postPausedNotification(notifId, entity)
                            return@withContext Result.success()
                        }
                        if (current?.status == DownloadStatus.CANCELLED || isStopped) {
                            tempFile.delete()
                            notificationManager.cancel(notifId)
                            return@withContext Result.success()
                        }

                        val read = input.read(buffer)
                        if (read == -1) break
                        fos.write(buffer, 0, read)
                        downloadedBytes += read

                        val now = System.currentTimeMillis()
                        if (now - lastNotifyMs >= 450L) {
                            lastNotifyMs = now
                            val pct = computePercent(downloadedBytes, totalBytes)
                            downloadDao.updateProgress(
                                id = downloadId,
                                downloadedBytes = downloadedBytes,
                                totalBytes = totalBytes,
                                progress = pct,
                                status = DownloadStatus.DOWNLOADING,
                                tempFilePath = tempFile.absolutePath,
                                etag = etag
                            )
                            notificationManager.notify(
                                notifId,
                                buildProgressNotification(notifId, entity, pct, isConverting = false)
                            )
                        }
                    }
                }
            }

            var finalFile = tempFile
            var finalMime = entity.mimeType
            var finalExt = if (entity.mediaType == MediaType.VIDEO) "mp4" else "mp3"

            if (entity.mediaType == MediaType.AUDIO_MP3 && entity.requiresAudioConversion) {
                downloadDao.updateProgress(
                    id = downloadId,
                    downloadedBytes = downloadedBytes,
                    totalBytes = totalBytes,
                    progress = 0,
                    status = DownloadStatus.CONVERTING
                )
                val mp3Out = File(tempDir, "${entity.id}.mp3")
                val conversion = ffmpegAudioConverter.convertToMp3(
                    inputFile = tempFile,
                    outputFile = mp3Out,
                    bitrateKbps = entity.bitrateKbps ?: 192,
                    durationSeconds = entity.durationSeconds
                ) { pct ->
                    notificationManager.notify(
                        notifId,
                        buildProgressNotification(notifId, entity, pct, isConverting = true)
                    )
                }
                when (conversion) {
                    is ConversionResult.Success -> {
                        tempFile.delete()
                        finalFile = conversion.outputFile
                        finalMime = "audio/mpeg"
                        finalExt = "mp3"
                    }
                    is ConversionResult.Failure -> {
                        tempFile.delete()
                        downloadDao.updateTerminalState(
                            id = downloadId,
                            status = DownloadStatus.FAILED,
                            progress = 0,
                            errorMessage = conversion.reason
                        )
                        postTerminalNotification(notifId, entity.title, conversion.reason)
                        return@withContext Result.failure()
                    }
                }
            }

            val savedUri = scopedStorageSaver.saveToPublicDownloads(
                sourceFile = finalFile,
                displayName = "${entity.title}_${entity.qualityLabel}.$finalExt",
                mimeType = finalMime,
                mediaType = entity.mediaType
            )
            finalFile.delete()

            downloadDao.updateTerminalState(
                id = downloadId,
                status = DownloadStatus.COMPLETED,
                outputUri = savedUri.toString(),
                progress = 100
            )
            postTerminalNotification(
                notifId,
                entity.title,
                appContext.getString(R.string.notif_completed)
            )
            Result.success()
        }
    }

    private fun computePercent(downloaded: Long, total: Long): Int {
        if (total <= 0L) return 0
        return ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
    }

    private fun createForegroundInfo(
        notifId: Int,
        entity: DownloadEntity,
        percent: Int,
        isConverting: Boolean
    ): ForegroundInfo {
        val notification = buildProgressNotification(notifId, entity, percent, isConverting)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notifId,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notifId, notification)
        }
    }

    private fun buildProgressNotification(
        notifId: Int,
        entity: DownloadEntity,
        percent: Int,
        isConverting: Boolean
    ): Notification {
        val text = if (isConverting) {
            appContext.getString(R.string.notif_converting_mp3, percent)
        } else {
            appContext.getString(R.string.notif_downloading, percent)
        }

        val builder = NotificationCompat.Builder(appContext, VideoDownloaderApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_brand_logo)
            .setContentTitle(entity.title)
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .setProgress(100, percent, percent == 0)

        if (!isConverting) {
            builder.addAction(
                0,
                appContext.getString(R.string.action_pause),
                actionPendingIntent(entity.id, DownloadActionReceiver.ACTION_PAUSE, notifId)
            )
        }
        builder.addAction(
            0,
            appContext.getString(R.string.action_cancel),
            actionPendingIntent(entity.id, DownloadActionReceiver.ACTION_CANCEL, notifId + 1)
        )
        return builder.build()
    }

    private fun postPausedNotification(notifId: Int, entity: DownloadEntity) {
        val notification = NotificationCompat.Builder(appContext, VideoDownloaderApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_brand_logo)
            .setContentTitle(entity.title)
            .setContentText(appContext.getString(R.string.notif_paused))
            .addAction(
                0,
                appContext.getString(R.string.action_resume),
                actionPendingIntent(entity.id, DownloadActionReceiver.ACTION_RESUME, notifId + 2)
            )
            .addAction(
                0,
                appContext.getString(R.string.action_cancel),
                actionPendingIntent(entity.id, DownloadActionReceiver.ACTION_CANCEL, notifId + 3)
            )
            .build()
        notificationManager.notify(notifId, notification)
    }

    private fun postTerminalNotification(notifId: Int, title: String, message: String) {
        val notification = NotificationCompat.Builder(appContext, VideoDownloaderApp.CHANNEL_DOWNLOADS)
            .setSmallIcon(R.drawable.ic_brand_logo)
            .setContentTitle(title)
            .setContentText(message)
            .setAutoCancel(true)
            .build()
        notificationManager.notify(notifId, notification)
    }

    private fun actionPendingIntent(downloadId: String, action: String, reqCode: Int): PendingIntent {
        val intent = Intent(appContext, DownloadActionReceiver::class.java).apply {
            this.action = action
            putExtra(KEY_DOWNLOAD_ID, downloadId)
        }
        return PendingIntent.getBroadcast(
            appContext,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        const val KEY_DOWNLOAD_ID = "extra_download_id"
    }
}
