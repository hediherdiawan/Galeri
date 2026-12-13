package com.example.data.repository

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.exifinterface.media.ExifInterface
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import com.example.data.local.AlbumMediaCrossRef
import com.example.data.local.CustomAlbumEntity
import com.example.data.local.CustomAlbumWithSummary
import com.example.data.local.MediaDao
import com.example.data.local.MediaItemEntity
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext

enum class AlbumFilterType {
  ALL,
  CAMERA,
  SCREENSHOTS,
  WHATSAPP,
  VIDEOS,
  DOWNLOADS,
  FAVORITES,
  TRASH,
  CUSTOM,
}

data class MediaExifDetails(
  val cameraModel: String = "",
  val aperture: String = "",
  val shutterSpeed: String = "",
  val iso: String = "",
  val focalLength: String = "",
  val locationLabel: String = "",
  val latitude: Double? = null,
  val longitude: Double? = null,
)

data class SmartAlbumCounts(
  val camera: Int = 0,
  val screenshots: Int = 0,
  val whatsapp: Int = 0,
  val videos: Int = 0,
  val downloads: Int = 0,
  val favorites: Int = 0,
  val trash: Int = 0,
)

class MediaRepository(
  private val context: Context,
  private val mediaDao: MediaDao,
) {

  private val contentResolver: ContentResolver = context.contentResolver

  fun observeTotalCount(): Flow<Int> = mediaDao.observeTotalCount()

  fun observeIndexedCount(): Flow<Int> = mediaDao.observeIndexedCount()

  fun observeCustomAlbums(): Flow<List<CustomAlbumWithSummary>> = mediaDao.observeCustomAlbums()

  fun observeSmartAlbumCounts(): Flow<SmartAlbumCounts> =
    combine(
      mediaDao.observeCameraCount(),
      mediaDao.observeScreenshotsCount(),
      mediaDao.observeWhatsAppCount(),
      mediaDao.observeVideosCount(),
      mediaDao.observeDownloadsCount(),
      mediaDao.observeFavoritesCount(),
      mediaDao.observeTrashCount(),
    ) { counts ->
      SmartAlbumCounts(
        camera = counts[0],
        screenshots = counts[1],
        whatsapp = counts[2],
        videos = counts[3],
        downloads = counts[4],
        favorites = counts[5],
        trash = counts[6],
      )
    }

  fun observeMediaById(id: Long): Flow<MediaItemEntity?> = mediaDao.observeById(id)

  suspend fun getMediaById(id: Long): MediaItemEntity? = mediaDao.getById(id)

  fun pagedMedia(filter: AlbumFilterType, customAlbumId: Long? = null): Flow<PagingData<MediaItemEntity>> {
    return Pager(
      config =
        PagingConfig(
          pageSize = 60,
          prefetchDistance = 30,
          enablePlaceholders = false,
          initialLoadSize = 90,
        ),
      pagingSourceFactory = {
        when (filter) {
          AlbumFilterType.ALL -> mediaDao.pagingAllMedia()
          AlbumFilterType.CAMERA -> mediaDao.pagingByFolderHint("dcim/camera", "camera")
          AlbumFilterType.SCREENSHOTS -> mediaDao.pagingByFolderHint("screenshot", "screenshot")
          AlbumFilterType.WHATSAPP -> mediaDao.pagingByFolderHint("whatsapp", "whatsapp")
          AlbumFilterType.VIDEOS -> mediaDao.pagingVideos()
          AlbumFilterType.DOWNLOADS -> mediaDao.pagingByFolderHint("download", "download")
          AlbumFilterType.FAVORITES -> mediaDao.pagingFavorites()
          AlbumFilterType.TRASH -> mediaDao.pagingTrashed()
          AlbumFilterType.CUSTOM -> mediaDao.pagingCustomAlbum(customAlbumId ?: -1L)
        }
      },
    ).flow
  }

  fun observeMediaStoreChanges(): Flow<Unit> = callbackFlow {
    val observer =
      object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
          trySend(Unit)
        }
      }
    contentResolver.registerContentObserver(
      MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
      true,
      observer,
    )
    contentResolver.registerContentObserver(
      MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
      true,
      observer,
    )
    awaitClose { contentResolver.unregisterContentObserver(observer) }
  }

  suspend fun syncFromMediaStore() =
    withContext(Dispatchers.IO) {
      val items = mutableListOf<MediaItemEntity>()
      val dayFormatter = SimpleDateFormat("yyyy-MM-dd", Locale.US)

      fun queryCollection(uri: Uri, isVideo: Boolean) {
        val projection =
          arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.WIDTH,
            MediaStore.MediaColumns.HEIGHT,
            MediaStore.MediaColumns.DATE_ADDED,
            MediaStore.MediaColumns.DATE_TAKEN,
            MediaStore.MediaColumns.BUCKET_ID,
            MediaStore.MediaColumns.BUCKET_DISPLAY_NAME,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              MediaStore.MediaColumns.RELATIVE_PATH
            } else {
              MediaStore.MediaColumns.DATA
            },
            if (isVideo) MediaStore.Video.VideoColumns.DURATION else MediaStore.MediaColumns._ID,
          )

        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        contentResolver.query(uri, projection, null, null, sortOrder)?.use { cursor ->
          val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
          val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
          val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
          val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
          val widthCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
          val heightCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
          val dateAddedCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
          val dateTakenCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_TAKEN)
          val bucketIdCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_ID)
          val bucketNameCol =
            cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.BUCKET_DISPLAY_NAME)
          val pathCol =
            cursor.getColumnIndexOrThrow(
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.MediaColumns.RELATIVE_PATH
              } else {
                MediaStore.MediaColumns.DATA
              }
            )
          val durationCol =
            if (isVideo) cursor.getColumnIndexOrThrow(MediaStore.Video.VideoColumns.DURATION) else -1

          while (cursor.moveToNext()) {
            val id = cursor.getLong(idCol)
            val contentUri = ContentUris.withAppendedId(uri, id).toString()
            val displayName = cursor.getString(nameCol) ?: "Media_$id"
            val mimeType =
              cursor.getString(mimeCol) ?: if (isVideo) "video/mp4" else "image/jpeg"
            val sizeBytes = cursor.getLong(sizeCol)
            val width = cursor.getInt(widthCol)
            val height = cursor.getInt(heightCol)
            val dateAdded = cursor.getLong(dateAddedCol)
            val rawDateTaken = cursor.getLong(dateTakenCol)
            val dateTaken = if (rawDateTaken > 0L) rawDateTaken else dateAdded * 1000L
            val bucketId = cursor.getString(bucketIdCol) ?: ""
            val bucketName = cursor.getString(bucketNameCol) ?: "Other"
            val rawPath = cursor.getString(pathCol) ?: ""
            val relativePath =
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                rawPath
              } else {
                File(rawPath).parent?.let { "$it/" } ?: ""
              }
            val durationMs = if (isVideo && durationCol >= 0) cursor.getLong(durationCol) else 0L

            // Exclude any hidden/.nomedia or vault directories defensively
            if (relativePath.contains("/.vault", ignoreCase = true)) continue

            items.add(
              MediaItemEntity(
                id = id,
                contentUri = contentUri,
                displayName = displayName,
                mimeType = mimeType,
                isVideo = isVideo,
                durationMs = durationMs,
                sizeBytes = sizeBytes,
                width = width,
                height = height,
                dateAddedSeconds = dateAdded,
                dateTakenMillis = dateTaken,
                dayBucket = dayFormatter.format(Date(dateTaken)),
                bucketId = bucketId,
                bucketDisplayName = bucketName,
                relativePath = relativePath,
              )
            )
          }
        }
      }

      runCatching { queryCollection(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, false) }
      runCatching { queryCollection(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true) }

      mediaDao.syncMediaSnapshot(items)
      purgeExpiredTrashInternal()
    }

  suspend fun toggleFavorite(ids: List<Long>, favorite: Boolean) {
    mediaDao.setFavorite(ids, favorite)
  }

  suspend fun moveToTrash(ids: List<Long>) {
    mediaDao.setTrashed(ids, trashed = true, trashedAt = System.currentTimeMillis())
  }

  suspend fun restoreFromTrash(ids: List<Long>) {
    mediaDao.setTrashed(ids, trashed = false, trashedAt = null)
  }

  suspend fun updatePlaybackPosition(id: Long, positionMs: Long) {
    mediaDao.updatePlaybackPosition(id, positionMs)
  }

  suspend fun createCustomAlbum(name: String, initialMediaIds: List<Long> = emptyList()): Long {
    val clean = name.trim()
    if (clean.isEmpty()) return -1L
    val albumId = mediaDao.insertCustomAlbum(CustomAlbumEntity(name = clean))
    if (initialMediaIds.isNotEmpty()) {
      mediaDao.addMediaToAlbum(initialMediaIds.map { AlbumMediaCrossRef(albumId, it) })
    }
    return albumId
  }

  suspend fun addMediaToCustomAlbum(albumId: Long, mediaIds: List<Long>) {
    mediaDao.addMediaToAlbum(mediaIds.map { AlbumMediaCrossRef(albumId, it) })
  }

  suspend fun deleteCustomAlbum(albumId: Long) {
    mediaDao.deleteCustomAlbum(albumId)
  }

  suspend fun copyMediaToFolder(items: List<MediaItemEntity>, targetFolderName: String): Int =
    withContext(Dispatchers.IO) {
      var copied = 0
      val safeFolder = targetFolderName.trim().ifEmpty { "Lumina" }
      for (item in items) {
        val sourceUri = Uri.parse(item.contentUri)
        val collection =
          if (item.isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
          else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val baseDir =
          if (item.isVideo) Environment.DIRECTORY_MOVIES else Environment.DIRECTORY_PICTURES
        val values =
          ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "Copy_${item.displayName}")
            put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              put(MediaStore.MediaColumns.RELATIVE_PATH, "$baseDir/$safeFolder")
              put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
          }
        val destUri = contentResolver.insert(collection, values) ?: continue
        val success =
          runCatching {
            contentResolver.openInputStream(sourceUri)?.use { input ->
              contentResolver.openOutputStream(destUri)?.use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
              }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
              contentResolver.update(destUri, done, null, null)
            }
            true
          }.getOrDefault(false)

        if (success) {
          copied++
        } else {
          runCatching { contentResolver.delete(destUri, null, null) }
        }
      }
      if (copied > 0) syncFromMediaStore()
      copied
    }

  fun buildDeleteIntentSender(uris: List<Uri>): IntentSender? {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && uris.isNotEmpty()) {
      return MediaStore.createDeleteRequest(contentResolver, uris).intentSender
    }
    return null
  }

  suspend fun deletePermanentlyDirect(items: List<MediaItemEntity>): Int =
    withContext(Dispatchers.IO) {
      var deletedCount = 0
      val deletedIds = mutableListOf<Long>()
      for (item in items) {
        val rows = runCatching { contentResolver.delete(Uri.parse(item.contentUri), null, null) }.getOrDefault(0)
        if (rows > 0) {
          deletedCount++
          deletedIds.add(item.id)
        }
      }
      if (deletedIds.isNotEmpty()) {
        mediaDao.deleteByIds(deletedIds)
      }
      deletedCount
    }

  suspend fun removeFromIndexAfterExternalDelete(ids: List<Long>) {
    mediaDao.deleteByIds(ids)
  }

  private suspend fun purgeExpiredTrashInternal() {
    val thirtyDaysMillis = 30L * 24L * 60L * 60L * 1000L
    val cutoff = System.currentTimeMillis() - thirtyDaysMillis
    val expired = mediaDao.getExpiredTrashed(cutoff)
    if (expired.isNotEmpty()) {
      deletePermanentlyDirect(expired)
    }
  }

  suspend fun readExifDetails(item: MediaItemEntity): MediaExifDetails =
    withContext(Dispatchers.IO) {
      if (item.isVideo) {
        return@withContext MediaExifDetails(locationLabel = item.locationName)
      }
      val uri = Uri.parse(item.contentUri)
      runCatching {
        val originalUri =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { MediaStore.setRequireOriginal(uri) }.getOrDefault(uri)
          } else {
            uri
          }
        contentResolver.openInputStream(originalUri)?.use { input ->
          val exif = ExifInterface(input)
          val make = exif.getAttribute(ExifInterface.TAG_MAKE).orEmpty().trim()
          val model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty().trim()
          val camera =
            when {
              model.startsWith(make, ignoreCase = true) -> model
              make.isNotEmpty() && model.isNotEmpty() -> "$make $model"
              else -> model.ifEmpty { make }
            }
          val aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" }.orEmpty()
          val exposure =
            exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.toDoubleOrNull()?.let { sec ->
              if (sec in 0.0001..0.5) "1/${(1.0 / sec).toInt()}s" else "${sec}s"
            }.orEmpty()
          val iso =
            exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" }
              .orEmpty()
          val focal =
            exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
              .takeIf { it > 0 }
              ?.let { "${it.toInt()}mm" }
              .orEmpty()
          val latLong = exif.latLong
          val city =
            if (latLong != null) OfflineGeocoder.resolveRegion(latLong[0], latLong[1])
            else item.locationName
          MediaExifDetails(
            cameraModel = camera,
            aperture = aperture,
            shutterSpeed = exposure,
            iso = iso,
            focalLength = focal,
            locationLabel = city,
            latitude = latLong?.getOrNull(0),
            longitude = latLong?.getOrNull(1),
          )
        } ?: MediaExifDetails(locationLabel = item.locationName)
      }.getOrDefault(MediaExifDetails(locationLabel = item.locationName))
    }
}
