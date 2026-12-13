package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.local.CustomAlbumWithSummary
import com.example.data.repository.AlbumFilterType
import com.example.data.repository.SmartAlbumCounts
import com.example.ui.components.LuminaTopBar
import com.example.ui.components.MediaPermissionGate

private data class SmartAlbumItem(
  val filter: AlbumFilterType,
  val titleRes: Int,
  val count: Int,
  val icon: ImageVector,
)

@Composable
fun AlbumsScreen(
  hasPermission: Boolean,
  smartCounts: SmartAlbumCounts,
  customAlbums: List<CustomAlbumWithSummary>,
  onRequestPermission: () -> Unit,
  onPickViaPhotoPicker: () -> Unit,
  onOpenSmartAlbum: (AlbumFilterType, String) -> Unit,
  onOpenCustomAlbum: (Long, String) -> Unit,
  onCreateAlbum: (String) -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showCreateDialog by remember { mutableStateOf(false) }
  var newAlbumName by remember { mutableStateOf("") }

  Column(
    modifier = modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LuminaTopBar(
      title = stringResource(R.string.albums_title),
      subtitle = stringResource(R.string.albums_subtitle),
      onSettingsClick = onOpenSettings,
      modifier = Modifier.widthIn(max = 880.dp),
    )

    if (!hasPermission) {
      MediaPermissionGate(
        onRequestPermission = onRequestPermission,
        onPickViaPhotoPicker = onPickViaPhotoPicker,
        modifier = Modifier.widthIn(max = 600.dp),
      )
      return
    }

    val smartAlbums =
      listOf(
        SmartAlbumItem(AlbumFilterType.CAMERA, R.string.album_camera, smartCounts.camera, Icons.Outlined.PhotoCamera),
        SmartAlbumItem(AlbumFilterType.SCREENSHOTS, R.string.album_screenshots, smartCounts.screenshots, Icons.Outlined.Screenshot),
        SmartAlbumItem(AlbumFilterType.WHATSAPP, R.string.album_whatsapp, smartCounts.whatsapp, Icons.Outlined.ChatBubbleOutline),
        SmartAlbumItem(AlbumFilterType.VIDEOS, R.string.album_videos, smartCounts.videos, Icons.Outlined.Videocam),
        SmartAlbumItem(AlbumFilterType.DOWNLOADS, R.string.album_downloads, smartCounts.downloads, Icons.Outlined.Download),
      )

    val collections =
      listOf(
        SmartAlbumItem(AlbumFilterType.FAVORITES, R.string.album_favorites, smartCounts.favorites, Icons.Outlined.FavoriteBorder),
        SmartAlbumItem(AlbumFilterType.TRASH, R.string.album_trash, smartCounts.trash, Icons.Outlined.DeleteOutline),
      )

    LazyVerticalGrid(
      columns = GridCells.Adaptive(minSize = 156.dp),
      modifier = Modifier.widthIn(max = 880.dp).fillMaxSize(),
      contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      item(span = { GridItemSpan(maxLineSpan) }) {
        Text(
          text = stringResource(R.string.albums_auto_section),
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.primary,
        )
      }

      items(smartAlbums) { album ->
        val title = stringResource(album.titleRes)
        AlbumFolderCard(
          title = title,
          count = album.count,
          icon = album.icon,
          coverUri = null,
          onClick = { onOpenSmartAlbum(album.filter, title) },
        )
      }

      item(span = { GridItemSpan(maxLineSpan) }) {
        Row(
          modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = stringResource(R.string.albums_custom_section),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
          )
          FilledTonalButton(
            onClick = { showCreateDialog = true },
            modifier = Modifier.minimumInteractiveComponentSize().testTag("new_album_button"),
          ) {
            Icon(imageVector = Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Text(text = " ${stringResource(R.string.albums_new_album)}")
          }
        }
      }

      items(collections) { album ->
        val title = stringResource(album.titleRes)
        AlbumFolderCard(
          title = title,
          count = album.count,
          icon = album.icon,
          coverUri = null,
          onClick = { onOpenSmartAlbum(album.filter, title) },
        )
      }

      items(customAlbums, key = { "custom_${it.albumId}" }) { custom ->
        AlbumFolderCard(
          title = custom.name,
          count = custom.itemCount,
          icon = Icons.Outlined.Folder,
          coverUri = custom.coverUri,
          onClick = { onOpenCustomAlbum(custom.albumId, custom.name) },
        )
      }

      item(span = { GridItemSpan(maxLineSpan) }) { Spacer(modifier = Modifier.height(16.dp)) }
    }
  }

  if (showCreateDialog) {
    AlertDialog(
      onDismissRequest = { showCreateDialog = false },
      title = { Text(stringResource(R.string.albums_new_album)) },
      text = {
        OutlinedTextField(
          value = newAlbumName,
          onValueChange = { newAlbumName = it },
          label = { Text(stringResource(R.string.albums_new_album_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth().testTag("new_album_name_input"),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (newAlbumName.isNotBlank()) {
              onCreateAlbum(newAlbumName.trim())
              newAlbumName = ""
              showCreateDialog = false
            }
          }
        ) {
          Text(stringResource(R.string.action_create))
        }
      },
      dismissButton = {
        TextButton(onClick = { showCreateDialog = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}

@Composable
private fun AlbumFolderCard(
  title: String,
  count: Int,
  icon: ImageVector,
  coverUri: String?,
  onClick: () -> Unit,
) {
  Card(
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier =
      Modifier.fillMaxWidth()
        .clip(MaterialTheme.shapes.large)
        .clickable(onClick = onClick)
        .minimumInteractiveComponentSize(),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (coverUri != null) {
        AsyncImage(
          model = coverUri,
          contentDescription = title,
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxWidth().height(92.dp).clip(MaterialTheme.shapes.medium),
        )
      } else {
        Surface(
          shape = MaterialTheme.shapes.medium,
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
          modifier = Modifier.size(48.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = icon,
              contentDescription = title,
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = stringResource(R.string.album_item_count, count),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
