package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.compose.LazyPagingItems
import com.example.R
import com.example.data.local.MediaItemEntity
import com.example.data.repository.AlbumFilterType
import com.example.ui.components.DateGroupedMediaGrid
import com.example.ui.components.LuminaTopBar
import com.example.ui.components.SelectionContextualBar

@Composable
fun AlbumDetailScreen(
  title: String,
  filter: AlbumFilterType,
  pagingItems: LazyPagingItems<MediaItemEntity>,
  gridColumns: Int,
  selectedIds: Set<Long>,
  onChangeGridColumns: (Int) -> Unit,
  onMediaClick: (MediaItemEntity) -> Unit,
  onMediaLongClick: (MediaItemEntity) -> Unit,
  onClearSelection: () -> Unit,
  onShareSelection: () -> Unit,
  onFavoriteSelection: () -> Unit,
  onAddToAlbum: () -> Unit,
  onCopyToFolder: () -> Unit,
  onMoveToVault: () -> Unit,
  onTrashOrRestore: () -> Unit,
  onDeleteForever: () -> Unit,
  onShowSelectionInfo: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler { onBack() }
  val isTrash = filter == AlbumFilterType.TRASH

  Surface(
    modifier = Modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    Column(
      modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      LuminaTopBar(
        title = title,
        subtitle = stringResource(R.string.album_item_count, pagingItems.itemCount),
        onBackClick = onBack,
        modifier = Modifier.widthIn(max = 880.dp),
      )

      if (isTrash) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceContainerLow,
          shape = MaterialTheme.shapes.medium,
          modifier = Modifier.widthIn(max = 880.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
        ) {
          Text(
            text = stringResource(R.string.trash_notice),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp),
          )
        }
      }

      if (selectedIds.isNotEmpty()) {
        SelectionContextualBar(
          selectedCount = selectedIds.size,
          isTrashView = isTrash,
          onClearSelection = onClearSelection,
          onShare = onShareSelection,
          onFavorite = onFavoriteSelection,
          onAddToAlbum = onAddToAlbum,
          onCopyToFolder = onCopyToFolder,
          onMoveToVault = onMoveToVault,
          onTrashOrRestore = onTrashOrRestore,
          onDeleteForever = onDeleteForever,
          onShowInfo = onShowSelectionInfo,
        )
      }

      if (pagingItems.itemCount == 0) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          Text(
            text = stringResource(R.string.photos_empty_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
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
}
