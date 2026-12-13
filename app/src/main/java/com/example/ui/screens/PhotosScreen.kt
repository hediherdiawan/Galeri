package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.ui.components.DateGroupedMediaGrid
import com.example.ui.components.LuminaTopBar
import com.example.ui.components.MediaPermissionGate
import com.example.ui.components.SelectionContextualBar

@Composable
fun PhotosScreen(
  pagingItems: LazyPagingItems<MediaItemEntity>,
  hasPermission: Boolean,
  isSyncing: Boolean,
  totalCount: Int,
  gridColumns: Int,
  selectedIds: Set<Long>,
  onRequestPermission: () -> Unit,
  onPickViaPhotoPicker: () -> Unit,
  onChangeGridColumns: (Int) -> Unit,
  onMediaClick: (MediaItemEntity) -> Unit,
  onMediaLongClick: (MediaItemEntity) -> Unit,
  onClearSelection: () -> Unit,
  onShareSelection: () -> Unit,
  onFavoriteSelection: () -> Unit,
  onAddToAlbum: () -> Unit,
  onCopyToFolder: () -> Unit,
  onMoveToVault: () -> Unit,
  onMoveToTrash: () -> Unit,
  onShowSelectionInfo: () -> Unit,
  onOpenSettings: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.fillMaxSize(),
    horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    LuminaTopBar(
      title = stringResource(R.string.photos_title),
      subtitle =
        if (hasPermission) stringResource(R.string.photos_subtitle_count, totalCount)
        else null,
      onSettingsClick = onOpenSettings,
      modifier = Modifier.widthIn(max = 880.dp),
    )

    if (isSyncing) {
      LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
    }

    if (!hasPermission) {
      MediaPermissionGate(
        onRequestPermission = onRequestPermission,
        onPickViaPhotoPicker = onPickViaPhotoPicker,
        modifier = Modifier.widthIn(max = 600.dp),
      )
      return
    }

    if (selectedIds.isNotEmpty()) {
      SelectionContextualBar(
        selectedCount = selectedIds.size,
        isTrashView = false,
        onClearSelection = onClearSelection,
        onShare = onShareSelection,
        onFavorite = onFavoriteSelection,
        onAddToAlbum = onAddToAlbum,
        onCopyToFolder = onCopyToFolder,
        onMoveToVault = onMoveToVault,
        onTrashOrRestore = onMoveToTrash,
        onDeleteForever = {},
        onShowInfo = onShowSelectionInfo,
      )
    } else {
      Row(
        modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.End,
      ) {
        AssistChip(
          onClick = { onChangeGridColumns(if (gridColumns >= 5) 2 else gridColumns + 1) },
          label = { Text(stringResource(R.string.photos_grid_columns_fmt, gridColumns)) },
        )
      }
    }

    if (pagingItems.itemCount == 0 && !isSyncing) {
      Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center,
      ) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
          modifier = Modifier.widthIn(max = 420.dp),
        ) {
          Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.size(72.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Outlined.PhotoLibrary,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(34.dp),
              )
            }
          }
          Text(
            text = stringResource(R.string.photos_empty_title),
            style = MaterialTheme.typography.headlineSmall,
          )
          Text(
            text = stringResource(R.string.photos_empty_desc),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    } else {
      DateGroupedMediaGrid(
        pagingItems = pagingItems,
        columnCount = gridColumns,
        selectedIds = selectedIds,
        onChangeColumns = onChangeGridColumns,
        onMediaClick = onMediaClick,
        onMediaLongClick = onMediaLongClick,
        modifier = Modifier.widthIn(max = 880.dp),
      )
    }
  }
}
