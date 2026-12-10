package com.abidsherani.videodownloader.download

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.abidsherani.videodownloader.domain.model.MediaType
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ScopedStorageSaver @Inject constructor(
    @ApplicationContext private val context: Context
) {
    suspend fun saveToPublicDownloads(
        sourceFile: File,
        displayName: String,
        mimeType: String,
        mediaType: MediaType
    ): Uri = withContext(Dispatchers.IO) {
        val sanitizedName = displayName.replace(Regex("[^a-zA-Z0-9._ -]"), "_").take(80)
        val subFolder = if (mediaType == MediaType.VIDEO) "Videos" else "Audio"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, sanitizedName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    "${Environment.DIRECTORY_DOWNLOADS}/VideoDownloaderByAbidSherani/$subFolder"
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }

            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values)
                ?: throw IOException("Failed to create MediaStore entry")

            try {
                resolver.openOutputStream(itemUri)?.use { out ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(out, bufferSize = 16 * 1024)
                    }
                } ?: throw IOException("Unable to open MediaStore output stream")

                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                itemUri
            } catch (t: Throwable) {
                resolver.delete(itemUri, null, null)
                throw t
            }
        } else {
            @Suppress("DEPRECATION")
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val targetDir = File(downloadsDir, "VideoDownloaderByAbidSherani/$subFolder").apply { mkdirs() }
            val targetFile = File(targetDir, sanitizedName)
            sourceFile.inputStream().use { input ->
                targetFile.outputStream().use { out ->
                    input.copyTo(out, bufferSize = 16 * 1024)
                }
            }
            Uri.fromFile(targetFile)
        }
    }
}
