package com.abidsherani.videodownloader.download

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.abidsherani.videodownloader.data.local.DownloadDao
import com.abidsherani.videodownloader.data.local.DownloadEntity
import com.abidsherani.videodownloader.domain.model.DownloadStatus
import com.abidsherani.videodownloader.domain.model.QualityOption
import com.abidsherani.videodownloader.domain.model.VideoMetadata
import com.abidsherani.videodownloader.util.PrivacyLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DownloadManagerController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadDao: DownloadDao
) {
    private val workManager = WorkManager.getInstance(context)

    suspend fun enqueueDownload(metadata: VideoMetadata, quality: QualityOption): String {
        val id = UUID.randomUUID().toString()
        val entity = DownloadEntity(
            id = id,
            sourceUrl = metadata.canonicalUrl,
            sourceUrlHash = PrivacyLogger.hashUrl(metadata.canonicalUrl),
            platform = metadata.platform.displayName,
            title = metadata.title,
            thumbnailUrl = metadata.thumbnailUrl,
            durationSeconds = metadata.durationSeconds,
            formatId = quality.formatId,
            qualityLabel = quality.label,
            mediaType = quality.mediaType,
            bitrateKbps = quality.bitrateKbps,
            downloadUrl = quality.downloadUrl,
            mimeType = quality.mimeType,
            requiresAudioConversion = quality.requiresAudioConversion,
            totalBytes = quality.estimatedBytes,
            status = DownloadStatus.QUEUED
        )
        downloadDao.upsert(entity)
        enqueueWorker(id)
        return id
    }

    suspend fun pauseDownload(downloadId: String) {
        val entity = downloadDao.getById(downloadId) ?: return
        if (entity.status == DownloadStatus.DOWNLOADING || entity.status == DownloadStatus.QUEUED) {
            downloadDao.updateProgress(
                id = downloadId,
                downloadedBytes = entity.downloadedBytes,
                totalBytes = entity.totalBytes,
                progress = entity.progressPercent,
                status = DownloadStatus.PAUSED
            )
            workManager.cancelUniqueWork(uniqueWorkName(downloadId))
        }
    }

    suspend fun resumeDownload(downloadId: String) {
        val entity = downloadDao.getById(downloadId) ?: return
        if (entity.status == DownloadStatus.PAUSED || entity.status == DownloadStatus.FAILED) {
            downloadDao.updateProgress(
                id = downloadId,
                downloadedBytes = entity.downloadedBytes,
                totalBytes = entity.totalBytes,
                progress = entity.progressPercent,
                status = DownloadStatus.QUEUED
            )
            enqueueWorker(downloadId)
        }
    }

    suspend fun cancelDownload(downloadId: String) {
        val entity = downloadDao.getById(downloadId)
        downloadDao.updateTerminalState(
            id = downloadId,
            status = DownloadStatus.CANCELLED,
            progress = entity?.progressPercent ?: 0
        )
        workManager.cancelUniqueWork(uniqueWorkName(downloadId))
        entity?.tempFilePath?.let { runCatching { File(it).delete() } }
    }

    private fun enqueueWorker(downloadId: String) {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_DOWNLOAD_ID to downloadId))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

        workManager.enqueueUniqueWork(
            uniqueWorkName(downloadId),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    private fun uniqueWorkName(downloadId: String) = "dl_work_$downloadId"
}
