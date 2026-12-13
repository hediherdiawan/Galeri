package com.example.data.local

import androidx.paging.PagingSource
import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {

  @Query(
    """
    SELECT * FROM media_items
    WHERE isTrashed = 0
    ORDER BY dateTakenMillis DESC, id DESC
    """
  )
  fun pagingAllMedia(): PagingSource<Int, MediaItemEntity>

  @Query(
    """
    SELECT * FROM media_items
    WHERE isTrashed = 0 AND isVideo = 1
    ORDER BY dateTakenMillis DESC, id DESC
    """
  )
  fun pagingVideos(): PagingSource<Int, MediaItemEntity>

  @Query(
    """
    SELECT * FROM media_items
    WHERE isTrashed = 0 AND isFavorite = 1
    ORDER BY dateTakenMillis DESC, id DESC
    """
  )
  fun pagingFavorites(): PagingSource<Int, MediaItemEntity>

  @Query(
    """
    SELECT * FROM media_items
    WHERE isTrashed = 1
    ORDER BY trashedAtMillis DESC, id DESC
    """
  )
  fun pagingTrashed(): PagingSource<Int, MediaItemEntity>

  @Query(
    """
    SELECT * FROM media_items
    WHERE isTrashed = 0 AND (
      LOWER(relativePath) LIKE '%' || LOWER(:pathHint) || '%'
      OR LOWER(bucketDisplayName) LIKE '%' || LOWER(:bucketHint) || '%'
    )
    ORDER BY dateTakenMillis DESC, id DESC
    """
  )
  fun pagingByFolderHint(pathHint: String, bucketHint: String): PagingSource<Int, MediaItemEntity>

  @Query(
    """
    SELECT m.* FROM media_items m
    INNER JOIN album_media_cross_ref c ON m.id = c.mediaId
    WHERE c.albumId = :albumId AND m.isTrashed = 0
    ORDER BY m.dateTakenMillis DESC, m.id DESC
    """
  )
  fun pagingCustomAlbum(albumId: Long): PagingSource<Int, MediaItemEntity>

  @Query("SELECT * FROM media_items WHERE isTrashed = 0 ORDER BY dateTakenMillis DESC LIMIT :limit")
  suspend fun getRecentMedia(limit: Int = 5000): List<MediaItemEntity>

  @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): MediaItemEntity?

  @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
  fun observeById(id: Long): Flow<MediaItemEntity?>

  @Query("SELECT id, isFavorite, isTrashed, trashedAtMillis, playbackPositionMs, aiLabelsId, aiLabelsEn, ocrText, locationName, latitude, longitude, faceCount, faceSignature, isIndexed FROM media_items")
  suspend fun getPreservedMetadata(): List<PreservedMediaMetadata>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertAll(items: List<MediaItemEntity>)

  @Query("DELETE FROM media_items WHERE id IN (:ids)")
  suspend fun deleteByIds(ids: List<Long>)

  @Query("SELECT id FROM media_items")
  suspend fun getAllIds(): List<Long>

  @Transaction
  suspend fun syncMediaSnapshot(freshItems: List<MediaItemEntity>) {
    val preserved = getPreservedMetadata().associateBy { it.id }
    val merged =
      freshItems.map { item ->
        val old = preserved[item.id]
        if (old != null) {
          item.copy(
            isFavorite = old.isFavorite,
            isTrashed = old.isTrashed,
            trashedAtMillis = old.trashedAtMillis,
            playbackPositionMs = old.playbackPositionMs,
            aiLabelsId = old.aiLabelsId,
            aiLabelsEn = old.aiLabelsEn,
            ocrText = old.ocrText,
            locationName = old.locationName.ifBlank { item.locationName },
            latitude = old.latitude ?: item.latitude,
            longitude = old.longitude ?: item.longitude,
            faceCount = old.faceCount,
            faceSignature = old.faceSignature,
            isIndexed = old.isIndexed,
          )
        } else {
          item
        }
      }

    val freshIds = freshItems.map { it.id }.toSet()
    val existingIds = getAllIds()
    val staleIds = existingIds.filter { it !in freshIds }
    if (staleIds.isNotEmpty()) {
      staleIds.chunked(500).forEach { chunk -> deleteByIds(chunk) }
    }
    merged.chunked(400).forEach { chunk -> upsertAll(chunk) }
  }

  @Query("UPDATE media_items SET isFavorite = :favorite WHERE id IN (:ids)")
  suspend fun setFavorite(ids: List<Long>, favorite: Boolean)

  @Query("UPDATE media_items SET isTrashed = :trashed, trashedAtMillis = :trashedAt WHERE id IN (:ids)")
  suspend fun setTrashed(ids: List<Long>, trashed: Boolean, trashedAt: Long?)

  @Query("SELECT * FROM media_items WHERE isTrashed = 1 AND trashedAtMillis IS NOT NULL AND trashedAtMillis < :cutoffMillis")
  suspend fun getExpiredTrashed(cutoffMillis: Long): List<MediaItemEntity>

  @Query("UPDATE media_items SET playbackPositionMs = :positionMs WHERE id = :id")
  suspend fun updatePlaybackPosition(id: Long, positionMs: Long)

  @Query(
    """
    UPDATE media_items SET
      aiLabelsId = :labelsId,
      aiLabelsEn = :labelsEn,
      ocrText = :ocrText,
      locationName = :locationName,
      faceCount = :faceCount,
      faceSignature = :faceSignature,
      isIndexed = 1
    WHERE id = :id
    """
  )
  suspend fun updateAiIndex(
    id: Long,
    labelsId: String,
    labelsEn: String,
    ocrText: String,
    locationName: String,
    faceCount: Int,
    faceSignature: String,
  )

  @Query("SELECT * FROM media_items WHERE isTrashed = 0 AND isIndexed = 0 ORDER BY dateTakenMillis DESC LIMIT :limit")
  suspend fun getUnindexedBatch(limit: Int = 25): List<MediaItemEntity>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0")
  fun observeTotalCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0 AND isIndexed = 1")
  fun observeIndexedCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0 AND isFavorite = 1")
  fun observeFavoritesCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 1")
  fun observeTrashCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0 AND isVideo = 1")
  fun observeVideosCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0 AND (LOWER(relativePath) LIKE '%dcim/camera%' OR LOWER(bucketDisplayName) = 'camera')")
  fun observeCameraCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0 AND (LOWER(relativePath) LIKE '%screenshot%' OR LOWER(bucketDisplayName) LIKE '%screenshot%')")
  fun observeScreenshotsCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0 AND (LOWER(relativePath) LIKE '%whatsapp%' OR LOWER(bucketDisplayName) LIKE '%whatsapp%')")
  fun observeWhatsAppCount(): Flow<Int>

  @Query("SELECT COUNT(*) FROM media_items WHERE isTrashed = 0 AND (LOWER(relativePath) LIKE '%download%' OR LOWER(bucketDisplayName) LIKE '%download%')")
  fun observeDownloadsCount(): Flow<Int>

  // Custom Albums
  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertCustomAlbum(album: CustomAlbumEntity): Long

  @Query("DELETE FROM custom_albums WHERE albumId = :albumId")
  suspend fun deleteCustomAlbum(albumId: Long)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun addMediaToAlbum(refs: List<AlbumMediaCrossRef>)

  @Query("DELETE FROM album_media_cross_ref WHERE albumId = :albumId AND mediaId IN (:mediaIds)")
  suspend fun removeMediaFromAlbum(albumId: Long, mediaIds: List<Long>)

  @Query(
    """
    SELECT a.albumId, a.name,
      COUNT(m.id) AS itemCount,
      (SELECT m2.contentUri FROM media_items m2
       INNER JOIN album_media_cross_ref c2 ON m2.id = c2.mediaId
       WHERE c2.albumId = a.albumId AND m2.isTrashed = 0
       ORDER BY m2.dateTakenMillis DESC LIMIT 1) AS coverUri
    FROM custom_albums a
    LEFT JOIN album_media_cross_ref c ON a.albumId = c.albumId
    LEFT JOIN media_items m ON c.mediaId = m.id AND m.isTrashed = 0
    GROUP BY a.albumId
    ORDER BY a.createdAtMillis DESC
    """
  )
  fun observeCustomAlbums(): Flow<List<CustomAlbumWithSummary>>

  // Search history
  @Query("SELECT * FROM search_history ORDER BY timestampMillis DESC LIMIT 12")
  fun observeSearchHistory(): Flow<List<SearchHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun saveSearchQuery(entry: SearchHistoryEntity)

  @Query("DELETE FROM search_history")
  suspend fun clearSearchHistory()

  // Face clusters (opt-in only)
  @Query("SELECT * FROM media_items WHERE isTrashed = 0 AND faceCount > 0 ORDER BY dateTakenMillis DESC")
  fun observeMediaWithFaces(): Flow<List<MediaItemEntity>>
}

data class PreservedMediaMetadata(
  val id: Long,
  val isFavorite: Boolean,
  val isTrashed: Boolean,
  val trashedAtMillis: Long?,
  val playbackPositionMs: Long,
  val aiLabelsId: String,
  val aiLabelsEn: String,
  val ocrText: String,
  val locationName: String,
  val latitude: Double?,
  val longitude: Double?,
  val faceCount: Int,
  val faceSignature: String,
  val isIndexed: Boolean,
)
