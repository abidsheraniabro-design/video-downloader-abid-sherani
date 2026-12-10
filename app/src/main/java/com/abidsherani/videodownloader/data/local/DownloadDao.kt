package com.abidsherani.videodownloader.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.abidsherani.videodownloader.domain.model.DownloadStatus
import com.abidsherani.videodownloader.domain.model.MediaType
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM download_history ORDER BY created_at_ms DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM download_history WHERE media_type = :mediaType ORDER BY created_at_ms DESC")
    fun observeByMediaType(mediaType: MediaType): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM download_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DownloadEntity)

    @Query(
        """
        UPDATE download_history 
        SET downloaded_bytes = :downloadedBytes, 
            total_bytes = :totalBytes,
            progress_percent = :progress,
            status = :status,
            temp_file_path = COALESCE(:tempFilePath, temp_file_path),
            etag = COALESCE(:etag, etag),
            updated_at_ms = :updatedAtMs
        WHERE id = :id
        """
    )
    suspend fun updateProgress(
        id: String,
        downloadedBytes: Long,
        totalBytes: Long,
        progress: Int,
        status: DownloadStatus,
        tempFilePath: String? = null,
        etag: String? = null,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Query(
        """
        UPDATE download_history
        SET status = :status,
            output_uri = :outputUri,
            progress_percent = :progress,
            error_message = :errorMessage,
            updated_at_ms = :updatedAtMs
        WHERE id = :id
        """
    )
    suspend fun updateTerminalState(
        id: String,
        status: DownloadStatus,
        outputUri: String? = null,
        progress: Int = 100,
        errorMessage: String? = null,
        updatedAtMs: Long = System.currentTimeMillis()
    )

    @Query("DELETE FROM download_history WHERE id = :id")
    suspend fun deleteById(id: String)

    @Query("SELECT * FROM metadata_cache WHERE canonical_url = :canonicalUrl LIMIT 1")
    suspend fun getCachedMetadata(canonicalUrl: String): MetadataCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetadataCache(cache: MetadataCacheEntity)

    @Query("DELETE FROM metadata_cache")
    suspend fun clearMetadataCache()
}
