package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.FolderCopy
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.RestoreFromTrash
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.paging.compose.LazyPagingItems
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.data.repository.MediaExifDetails
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun requiredMediaPermissions(): Array<String> {
  return when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE ->
      arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
      )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
      arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
      )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q ->
      arrayOf(
        Manifest.permission.READ_EXTERNAL_STORAGE,
        Manifest.permission.ACCESS_MEDIA_LOCATION,
      )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
  }
}

fun hasMediaAccessPermission(context: Context): Boolean {
  return when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> {
      val img =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
          PackageManager.PERMISSION_GRANTED
      val vid =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
          PackageManager.PERMISSION_GRANTED
      val partial =
        ContextCompat.checkSelfPermission(
          context,
          Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
        ) == PackageManager.PERMISSION_GRANTED
      img || vid || partial
    }
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) ==
        PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) ==
          PackageManager.PERMISSION_GRANTED
    }
    else ->
      ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
        PackageManager.PERMISSION_GRANTED
  }
}

@Composable
fun MediaPermissionGate(
  onRequestPermission: () -> Unit,
  onPickViaPhotoPicker: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier.fillMaxSize().padding(24.dp),
    contentAlignment = Alignment.Center,
  ) {
    Card(
      shape = MaterialTheme.shapes.extraLarge,
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
        modifier = Modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.primaryContainer,
          modifier = Modifier.size(64.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Outlined.PhotoLibrary,
              contentDescription = stringResource(R.string.photos_permission_title),
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(32.dp),
            )
          }
        }
        Text(
          text = stringResource(R.string.photos_permission_title),
          style = MaterialTheme.typography.headlineSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
          text = stringResource(R.string.photos_permission_desc),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
          onClick = onRequestPermission,
          modifier =
            Modifier.fillMaxWidth()
              .height(52.dp)
              .minimumInteractiveComponentSize()
              .testTag("grant_media_permission_button"),
          shape = MaterialTheme.shapes.large,
        ) {
          Text(text = stringResource(R.string.action_allow_access))
        }
        OutlinedButton(
          onClick = onPickViaPhotoPicker,
          modifier =
            Modifier.fillMaxWidth()
              .height(48.dp)
              .minimumInteractiveComponentSize()
              .testTag("photo_picker_fallback_button"),
          shape = MaterialTheme.shapes.large,
        ) {
          Text(text = stringResource(R.string.action_pick_photos))
        }
      }
    }
  }
}

@Composable
fun DateGroupedMediaGrid(
  pagingItems: LazyPagingItems<MediaItemEntity>,
  columnCount: Int,
  selectedIds: Set<Long>,
  onChangeColumns: (Int) -> Unit,
  onMediaClick: (MediaItemEntity) -> Unit,
  onMediaLongClick: (MediaItemEntity) -> Unit,
  modifier: Modifier = Modifier,
) {
  var accumulatedZoom by remember { mutableFloatStateOf(1f) }
  val todayBucket = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
  val yesterdayBucket = remember {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(System.currentTimeMillis() - 86_400_000L))
  }

  val pinchModifier =
    Modifier.pointerInput(columnCount) {
      awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
          val event = awaitPointerEvent()
          if (event.changes.count { it.pressed } >= 2) {
            val zoom = event.calculateZoom()
            if (zoom != 1f) {
              accumulatedZoom *= zoom
              if (accumulatedZoom > 1.24f) {
                onChangeColumns((columnCount - 1).coerceIn(2, 5))
                accumulatedZoom = 1f
              } else if (accumulatedZoom < 0.80f) {
                onChangeColumns((columnCount + 1).coerceIn(2, 5))
                accumulatedZoom = 1f
              }
              event.changes.forEach { it.consume() }
            }
          }
        } while (event.changes.any { it.pressed })
        accumulatedZoom = 1f
      }
    }

  LazyVerticalGrid(
    columns = GridCells.Fixed(columnCount.coerceIn(2, 5)),
    modifier = modifier.fillMaxSize().then(pinchModifier).testTag("photos_media_grid"),
    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(4.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    val count = pagingItems.itemCount
    for (idx in 0 until count) {
      val peek = pagingItems.peek(idx)
      val prevPeek = if (idx > 0) pagingItems.peek(idx - 1) else null
      if (peek != null && (prevPeek == null || prevPeek.dayBucket != peek.dayBucket)) {
        item(
          key = "hdr_${peek.dayBucket}_$idx",
          span = { GridItemSpan(maxLineSpan) },
        ) {
          val label = formatDayHeader(peek.dayBucket, todayBucket, yesterdayBucket)
          Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp),
          )
        }
      }

      item(key = peek?.id ?: "placeholder_$idx") {
        val item = pagingItems[idx]
        if (item != null) {
          MediaGridThumbnail(
            item = item,
            isSelected = item.id in selectedIds,
            selectionMode = selectedIds.isNotEmpty(),
            onClick = { onMediaClick(item) },
            onLongClick = { onMediaLongClick(item) },
          )
        } else {
          Box(
            modifier =
              Modifier.fillMaxWidth()
                .aspectRatio(1f)
                .clip(MaterialTheme.shapes.small)
                .background(MaterialTheme.colorScheme.surfaceContainer)
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGridThumbnail(
  item: MediaItemEntity,
  isSelected: Boolean,
  selectionMode: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
) {
  val context = LocalContext.current
  val req =
    remember(item.contentUri) {
      ImageRequest.Builder(context)
        .data(item.contentUri)
        .size(360)
        .crossfade(false)
        .build()
    }

  Box(
    modifier =
      Modifier.fillMaxWidth()
        .aspectRatio(1f)
        .clip(MaterialTheme.shapes.small)
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .then(
          if (isSelected) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.small)
          else Modifier
        )
        .combinedClickable(onClick = onClick, onLongClick = onLongClick)
        .testTag("media_tile_${item.id}")
  ) {
    AsyncImage(
      model = req,
      contentDescription = item.displayName,
      contentScale = ContentScale.Crop,
      modifier = Modifier.fillMaxSize(),
    )

    if (item.isVideo) {
      Surface(
        color = Color.Black.copy(alpha = 0.62f),
        shape = MaterialTheme.shapes.extraSmall,
        modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          Icon(
            imageVector = Icons.Filled.PlayArrow,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = formatDurationShort(item.durationMs),
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
          )
        }
      }
    }

    if (item.isFavorite && !selectionMode) {
      Icon(
        imageVector = Icons.Filled.Favorite,
        contentDescription = stringResource(R.string.action_favorite),
        tint = Color.White,
        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp).size(16.dp),
      )
    }

    if (selectionMode) {
      Icon(
        imageVector =
          if (isSelected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
        contentDescription = null,
        tint = if (isSelected) MaterialTheme.colorScheme.primary else Color.White,
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(6.dp)
            .size(22.dp)
            .background(
              if (isSelected) Color.White else Color.Black.copy(alpha = 0.35f),
              CircleShape,
            ),
      )
    }
  }
}

@Composable
fun SelectionContextualBar(
  selectedCount: Int,
  isTrashView: Boolean,
  onClearSelection: () -> Unit,
  onShare: () -> Unit,
  onFavorite: () -> Unit,
  onAddToAlbum: () -> Unit,
  onCopyToFolder: () -> Unit,
  onMoveToVault: () -> Unit,
  onTrashOrRestore: () -> Unit,
  onDeleteForever: () -> Unit,
  onShowInfo: () -> Unit,
) {
  Surface(
    tonalElevation = 3.dp,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape = MaterialTheme.shapes.large,
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = onClearSelection,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("clear_selection_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Close,
              contentDescription = stringResource(R.string.action_clear_selection),
            )
          }
          Text(
            text = stringResource(R.string.photos_selected_count, selectedCount),
            style = MaterialTheme.typography.titleMedium,
          )
        }
        if (selectedCount == 1) {
          IconButton(
            onClick = onShowInfo,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("selection_info_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.Info,
              contentDescription = stringResource(R.string.action_info),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
      ) {
        if (isTrashView) {
          IconButton(
            onClick = onTrashOrRestore,
            modifier = Modifier.minimumInteractiveComponentSize().testTag("trash_restore_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.RestoreFromTrash,
              contentDescription = stringResource(R.string.trash_restore),
            )
          }
          IconButton(
            onClick = onDeleteForever,
            modifier =
              Modifier.minimumInteractiveComponentSize().testTag("trash_delete_forever_button"),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.trash_delete_forever),
              tint = MaterialTheme.colorScheme.error,
            )
          }
        } else {
          IconButton(onClick = onShare, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(
              imageVector = Icons.Outlined.Share,
              contentDescription = stringResource(R.string.action_share),
            )
          }
          IconButton(onClick = onFavorite, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(
              imageVector = Icons.Outlined.FavoriteBorder,
              contentDescription = stringResource(R.string.action_favorite),
            )
          }
          IconButton(onClick = onAddToAlbum, modifier = Modifier.minimumInteractiveComponentSize()) {
            Icon(
              imageVector = Icons.Outlined.CreateNewFolder,
              contentDescription = stringResource(R.string.action_add_to_album),
            )
          }
          IconButton(
            onClick = onCopyToFolder,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.Outlined.FolderCopy,
              contentDescription = stringResource(R.string.action_copy),
            )
          }
          IconButton(
            onClick = onMoveToVault,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.Outlined.Lock,
              contentDescription = stringResource(R.string.action_move_to_vault),
            )
          }
          IconButton(
            onClick = onTrashOrRestore,
            modifier = Modifier.minimumInteractiveComponentSize(),
          ) {
            Icon(
              imageVector = Icons.Outlined.DeleteOutline,
              contentDescription = stringResource(R.string.action_delete),
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaInfoSheet(
  item: MediaItemEntity,
  exif: MediaExifDetails?,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val dateStr = remember(item.dateTakenMillis) {
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.getDefault()).format(Date(item.dateTakenMillis))
  }
  ModalBottomSheet(onDismissRequest = onDismiss) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = stringResource(R.string.info_title),
        style = MaterialTheme.typography.headlineSmall,
      )
      Text(
        text = item.displayName,
        style = MaterialTheme.typography.titleMedium,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      HorizontalDivider()
      InfoRow(stringResource(R.string.info_date), dateStr)
      if (item.width > 0 && item.height > 0) {
        InfoRow(stringResource(R.string.info_dimensions), "${item.width} × ${item.height}")
      }
      InfoRow(
        stringResource(R.string.info_size),
        Formatter.formatShortFileSize(context, item.sizeBytes),
      )
      InfoRow(stringResource(R.string.info_path), item.relativePath.ifBlank { item.bucketDisplayName })
      if (exif != null && exif.cameraModel.isNotBlank()) {
        val specs = listOf(exif.aperture, exif.shutterSpeed, exif.iso, exif.focalLength)
          .filter { it.isNotBlank() }
          .joinToString(" · ")
        InfoRow(
          stringResource(R.string.info_camera),
          if (specs.isNotBlank()) "${exif.cameraModel} ($specs)" else exif.cameraModel,
        )
      }
      val loc = exif?.locationLabel?.ifBlank { item.locationName } ?: item.locationName
      if (loc.isNotBlank()) {
        InfoRow(stringResource(R.string.info_location), loc)
      }
      Spacer(modifier = Modifier.height(20.dp))
    }
  }
}

@Composable
private fun InfoRow(label: String, value: String) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.SpaceBetween,
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = value,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(start = 16.dp),
    )
  }
}

fun formatDayHeader(dayBucket: String, todayBucket: String, yesterdayBucket: String): String {
  if (dayBucket == todayBucket) return "Today"
  if (dayBucket == yesterdayBucket) return "Yesterday"
  return runCatching {
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dayBucket)
    if (parsed != null) SimpleDateFormat("EEE, dd MMM yyyy", Locale.getDefault()).format(parsed)
    else dayBucket
  }.getOrDefault(dayBucket)
}

fun formatDurationShort(durationMs: Long): String {
  val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
  val mins = totalSec / 60L
  val secs = totalSec % 60L
  val hrs = mins / 60L
  return if (hrs > 0) String.format(Locale.US, "%d:%02d:%02d", hrs, mins % 60, secs)
  else String.format(Locale.US, "%d:%02d", mins, secs)
}
