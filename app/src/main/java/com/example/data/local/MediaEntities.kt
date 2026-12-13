package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
  tableName = "media_items",
  indices =
    [
      Index(value = ["dateTakenMillis"]),
      Index(value = ["bucketId"]),
      Index(value = ["isTrashed", "dateTakenMillis"]),
      Index(value = ["isFavorite", "isTrashed"]),
      Index(value = ["isIndexed"]),
    ],
)
data class MediaItemEntity(
  @PrimaryKey val id: Long,
  val contentUri: String,
  val displayName: String,
  val mimeType: String,
  val isVideo: Boolean,
  val durationMs: Long,
  val sizeBytes: Long,
  val width: Int,
  val height: Int,
  val dateAddedSeconds: Long,
  val dateTakenMillis: Long,
  val dayBucket: String,
  val bucketId: String,
  val bucketDisplayName: String,
  val relativePath: String,
  val isFavorite: Boolean = false,
  val isTrashed: Boolean = false,
  val trashedAtMillis: Long? = null,
  val playbackPositionMs: Long = 0L,
  val aiLabelsId: String = "",
  val aiLabelsEn: String = "",
  val ocrText: String = "",
  val locationName: String = "",
  val latitude: Double? = null,
  val longitude: Double? = null,
  val faceCount: Int = 0,
  val faceSignature: String = "",
  val isIndexed: Boolean = false,
)

@Entity(tableName = "custom_albums")
data class CustomAlbumEntity(
  @PrimaryKey(autoGenerate = true) val albumId: Long = 0L,
  val name: String,
  val createdAtMillis: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "album_media_cross_ref",
  primaryKeys = ["albumId", "mediaId"],
  indices = [Index(value = ["mediaId"])],
)
data class AlbumMediaCrossRef(
  val albumId: Long,
  val mediaId: Long,
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
  @PrimaryKey val query: String,
  val timestampMillis: Long = System.currentTimeMillis(),
)

data class SmartAlbumSummary(
  val key: String,
  val title: String,
  val count: Int,
  val coverUri: String?,
)

data class CustomAlbumWithSummary(
  val albumId: Long,
  val name: String,
  val itemCount: Int,
  val coverUri: String?,
)
