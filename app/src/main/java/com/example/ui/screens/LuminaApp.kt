package com.example.ui.screens

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.paging.compose.collectAsLazyPagingItems
import com.example.R
import com.example.core.navigation.BottomNavTab
import com.example.core.navigation.LuminaRoutes
import com.example.data.local.MediaItemEntity
import com.example.data.repository.AlbumFilterType
import com.example.data.repository.MediaExifDetails
import com.example.ui.components.LuminaBottomBar
import com.example.ui.components.LuminaNavigationRail
import com.example.ui.components.MediaInfoSheet
import com.example.ui.components.hasMediaAccessPermission
import com.example.ui.components.requiredMediaPermissions
import com.example.ui.state.MainViewModel
import com.example.vault.VaultItem
import kotlinx.coroutines.launch

@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun LuminaApp(
  viewModel: MainViewModel,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  if (!uiState.isPreferencesLoaded) return

  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  val navController = rememberNavController()
  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route

  // Keep permission state fresh
  LaunchedEffect(Unit) {
    viewModel.onPermissionStateChanged(hasMediaAccessPermission(context))
  }

  val permissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestMultiplePermissions(),
      onResult = {
        viewModel.onPermissionStateChanged(hasMediaAccessPermission(context))
      },
    )

  val deleteSenderLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.StartIntentSenderForResult(),
      onResult = { res -> viewModel.onPendingDeleteResult(res.resultCode == Activity.RESULT_OK) },
    )

  val photoPickerViewerLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia(),
      onResult = { uri ->
        if (uri != null) {
          val mime = context.contentResolver.getType(uri) ?: "image/jpeg"
          if (mime.startsWith("video/")) {
            val encUri = Uri.encode(uri.toString())
            navController.navigate("video_player?uri=$encUri&title=Video&vault=false&id=-1&pos=0")
          } else {
            val encUri = Uri.encode(uri.toString())
            navController.navigate("editor?uri=$encUri")
          }
        }
      },
    )

  LaunchedEffect(uiState.pendingDeleteIntentSender) {
    val sender = uiState.pendingDeleteIntentSender ?: return@LaunchedEffect
    deleteSenderLauncher.launch(IntentSenderRequest.Builder(sender).build())
  }

  LaunchedEffect(uiState.statusMessage) {
    val msg = uiState.statusMessage ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearStatusMessage()
  }

  val allPhotosPaging = viewModel.activePhotosPagingFlow.collectAsLazyPagingItems()
  val albumDetailPaging = viewModel.albumDetailPagingFlow.collectAsLazyPagingItems()
  val activeAlbum by viewModel.activeAlbum.collectAsStateWithLifecycle()

  var infoSheetTarget by remember { mutableStateOf<Pair<MediaItemEntity, MediaExifDetails?>?>(null) }
  var showAddToAlbumDialog by remember { mutableStateOf(false) }
  var showCopyFolderDialog by remember { mutableStateOf(false) }
  var copyFolderInput by remember { mutableStateOf("Lumina Copy") }
  var activeVaultPhoto by remember { mutableStateOf<VaultItem?>(null) }

  val shareItems: (List<MediaItemEntity>) -> Unit = { items ->
    if (items.isNotEmpty()) {
      val uris = ArrayList(items.map { Uri.parse(it.contentUri) })
      val intent =
        if (uris.size == 1) {
          Intent(Intent.ACTION_SEND).apply {
            type = items.first().mimeType
            putExtra(Intent.EXTRA_STREAM, uris.first())
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        } else {
          Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "*/*"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        }
      context.startActivity(Intent.createChooser(intent, context.getString(R.string.action_share)))
    }
  }

  val openMedia: (MediaItemEntity) -> Unit = { item ->
    if (uiState.selectedMediaIds.isNotEmpty()) {
      viewModel.toggleMediaSelection(item.id)
    } else if (item.isVideo) {
      val encUri = Uri.encode(item.contentUri)
      val encTitle = Uri.encode(item.displayName)
      navController.navigate(
        "video_player?uri=$encUri&title=$encTitle&vault=false&id=${item.id}&pos=${item.playbackPositionMs}"
      )
    } else {
      navController.navigate("viewer/${item.id}")
    }
  }

  val startDestination =
    if (uiState.preferences.hasSeenOnboarding) LuminaRoutes.PHOTOS
    else LuminaRoutes.ONBOARDING

  val isTopLevelRoute =
    currentRoute in
      setOf(
        LuminaRoutes.PHOTOS,
        LuminaRoutes.ALBUMS,
        LuminaRoutes.SEARCH,
        LuminaRoutes.VAULT,
      )

  val navigateToTab: (BottomNavTab) -> Unit = { tab ->
    viewModel.clearSelection()
    navController.navigate(tab.route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  val openSettings = { navController.navigate(LuminaRoutes.SETTINGS) { launchSingleTop = true } }

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useNavigationRail = maxWidth >= 600.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets.safeDrawing,
      snackbarHost = { SnackbarHost(snackbarHostState) },
      bottomBar = {
        if (isTopLevelRoute && !useNavigationRail) {
          LuminaBottomBar(currentRoute = currentRoute, onSelectTab = navigateToTab)
        }
      },
    ) { innerPadding ->
      Row(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
        if (isTopLevelRoute && useNavigationRail) {
          LuminaNavigationRail(currentRoute = currentRoute, onSelectTab = navigateToTab)
        }

        NavHost(
          navController = navController,
          startDestination = startDestination,
          modifier = Modifier.weight(1f).fillMaxSize(),
        ) {
          composable(LuminaRoutes.ONBOARDING) {
            val canGoBack = navController.previousBackStackEntry != null
            OnboardingScreen(
              canNavigateBack = canGoBack,
              onBack = { navController.popBackStack() },
              onFinish = {
                viewModel.completeOnboarding()
                if (canGoBack) {
                  navController.popBackStack()
                } else {
                  navController.navigate(LuminaRoutes.PHOTOS) {
                    popUpTo(LuminaRoutes.ONBOARDING) { inclusive = true }
                    launchSingleTop = true
                  }
                }
              },
            )
          }

          composable(LuminaRoutes.PHOTOS) {
            PhotosScreen(
              pagingItems = allPhotosPaging,
              hasPermission = uiState.hasMediaPermission,
              isSyncing = uiState.isSyncing,
              totalCount = uiState.totalMediaCount,
              gridColumns = uiState.preferences.gridColumns,
              selectedIds = uiState.selectedMediaIds,
              onRequestPermission = { permissionLauncher.launch(requiredMediaPermissions()) },
              onPickViaPhotoPicker = {
                photoPickerViewerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
              },
              onChangeGridColumns = viewModel::setGridColumns,
              onMediaClick = openMedia,
              onMediaLongClick = { viewModel.toggleMediaSelection(it.id) },
              onClearSelection = viewModel::clearSelection,
              onShareSelection = {
                scope.launch { shareItems(viewModel.getSelectedMediaItems()) }
              },
              onFavoriteSelection = {
                viewModel.toggleFavoriteForIds(uiState.selectedMediaIds.toList(), true)
                viewModel.clearSelection()
              },
              onAddToAlbum = { showAddToAlbumDialog = true },
              onCopyToFolder = { showCopyFolderDialog = true },
              onMoveToVault = {
                scope.launch {
                  val selected = viewModel.getSelectedMediaItems()
                  if (!uiState.vaultState.isUnlocked) {
                    Toast.makeText(context, "Unlock Vault tab first", Toast.LENGTH_SHORT).show()
                  } else {
                    viewModel.moveItemsToVault(selected)
                  }
                }
              },
              onMoveToTrash = { viewModel.moveToTrash(uiState.selectedMediaIds.toList()) },
              onShowSelectionInfo = {
                scope.launch {
                  val first = viewModel.getSelectedMediaItems().firstOrNull() ?: return@launch
                  val exif = viewModel.loadExifDetails(first)
                  infoSheetTarget = first to exif
                }
              },
              onOpenSettings = openSettings,
            )
          }

          composable(LuminaRoutes.ALBUMS) {
            AlbumsScreen(
              hasPermission = uiState.hasMediaPermission,
              smartCounts = uiState.smartAlbumCounts,
              customAlbums = uiState.customAlbums,
              onRequestPermission = { permissionLauncher.launch(requiredMediaPermissions()) },
              onPickViaPhotoPicker = {
                photoPickerViewerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                )
              },
              onOpenSmartAlbum = { filter, title ->
                viewModel.openAlbum(filter, title)
                navController.navigate("album_detail")
              },
              onOpenCustomAlbum = { id, title ->
                viewModel.openAlbum(AlbumFilterType.CUSTOM, title, id)
                navController.navigate("album_detail")
              },
              onCreateAlbum = { name -> viewModel.createCustomAlbum(name) },
              onOpenSettings = openSettings,
            )
          }

          composable("album_detail") {
            AlbumDetailScreen(
              title = activeAlbum.title,
              filter = activeAlbum.filter,
              pagingItems = albumDetailPaging,
              gridColumns = uiState.preferences.gridColumns,
              selectedIds = uiState.selectedMediaIds,
              onChangeGridColumns = viewModel::setGridColumns,
              onMediaClick = openMedia,
              onMediaLongClick = { viewModel.toggleMediaSelection(it.id) },
              onClearSelection = viewModel::clearSelection,
              onShareSelection = {
                scope.launch { shareItems(viewModel.getSelectedMediaItems()) }
              },
              onFavoriteSelection = {
                viewModel.toggleFavoriteForIds(uiState.selectedMediaIds.toList(), true)
                viewModel.clearSelection()
              },
              onAddToAlbum = { showAddToAlbumDialog = true },
              onCopyToFolder = { showCopyFolderDialog = true },
              onMoveToVault = {
                scope.launch { viewModel.moveItemsToVault(viewModel.getSelectedMediaItems()) }
              },
              onTrashOrRestore = {
                if (activeAlbum.filter == AlbumFilterType.TRASH) {
                  viewModel.restoreFromTrash(uiState.selectedMediaIds.toList())
                } else {
                  viewModel.moveToTrash(uiState.selectedMediaIds.toList())
                }
              },
              onDeleteForever = {
                scope.launch {
                  viewModel.requestPermanentDelete(viewModel.getSelectedMediaItems())
                }
              },
              onShowSelectionInfo = {
                scope.launch {
                  val first = viewModel.getSelectedMediaItems().firstOrNull() ?: return@launch
                  val exif = viewModel.loadExifDetails(first)
                  infoSheetTarget = first to exif
                }
              },
              onBack = {
                viewModel.clearSelection()
                navController.popBackStack()
              },
            )
          }

          composable(LuminaRoutes.SEARCH) {
            SearchScreen(
              query = uiState.searchQuery,
              analysis = uiState.searchAnalysis,
              results = uiState.searchResults,
              history = uiState.searchHistory,
              totalCount = uiState.totalMediaCount,
              indexedCount = uiState.indexedMediaCount,
              faceGroupingConsent = uiState.preferences.faceGroupingConsent,
              faceClusters = uiState.faceClusters,
              onQueryChange = viewModel::updateSearchQuery,
              onCommitSearch = viewModel::commitSearchQueryToHistory,
              onClearHistory = viewModel::clearSearchHistory,
              onRunIndexNow = viewModel::runImmediateIndexingBatch,
              onSetFaceGroupingConsent = viewModel::setFaceGroupingConsent,
              onMediaClick = openMedia,
              onOpenSettings = openSettings,
            )
          }

          composable(LuminaRoutes.VAULT) {
            VaultScreen(
              vaultState = uiState.vaultState,
              loadThumbnail = viewModel::loadVaultThumb,
              onSetupVault = viewModel::setupVault,
              onUnlockPassword = viewModel::unlockVaultWithPassword,
              onUnlockRecovery = viewModel::unlockVaultWithRecoveryCode,
              onUnlockBiometricSuccess = viewModel::unlockVaultWithBiometric,
              onLockVault = viewModel::lockVault,
              onImportPickedMedia = viewModel::moveItemsToVault,
              onOpenVaultPhoto = { item ->
                activeVaultPhoto = item
                navController.navigate("vault_photo_viewer")
              },
              onOpenVaultVideo = { item ->
                val encTitle = Uri.encode(item.displayName)
                val encUri = Uri.encode("vault://${item.id}")
                navController.navigate(
                  "video_player?uri=$encUri&title=$encTitle&vault=true&id=-1&pos=0"
                )
              },
              onRestoreToGallery = viewModel::restoreVaultItem,
              onDeleteVaultItem = viewModel::deleteVaultItem,
              onExportBackup = viewModel::exportVaultBackup,
              onImportBackup = viewModel::importVaultBackup,
              onSuppressAutoLock = viewModel::suppressAutoLockForSystemFlow,
              onOpenSettings = openSettings,
            )
          }

          composable("vault_photo_viewer") {
            val item = activeVaultPhoto
            if (item != null) {
              VaultPhotoViewerScreen(
                vaultItem = item,
                loadFullBitmap = viewModel::loadVaultFullImage,
                onRestoreToGallery = {
                  viewModel.restoreVaultItem(item.id)
                  navController.popBackStack()
                },
                onDelete = {
                  viewModel.deleteVaultItem(item.id)
                  navController.popBackStack()
                },
                onBack = { navController.popBackStack() },
              )
            }
          }

          composable(
            route = "viewer/{mediaId}",
            arguments = listOf(navArgument("mediaId") { type = NavType.LongType }),
          ) { entry ->
            val mediaId = entry.arguments?.getLong("mediaId") ?: -1L
            val itemFlow = remember(mediaId) { viewModel.mediaRepository.observeMediaById(mediaId) }
            val item by itemFlow.collectAsStateWithLifecycle(initialValue = null)
            val currentItem = item
            if (currentItem != null) {
              MediaViewerScreen(
                item = currentItem,
                onBack = { navController.popBackStack() },
                onEdit = {
                  val encUri = Uri.encode(currentItem.contentUri)
                  navController.navigate("editor?uri=$encUri")
                },
                onToggleFavorite = {
                  viewModel.toggleFavoriteForIds(listOf(currentItem.id), !currentItem.isFavorite)
                },
                onShare = { shareItems(listOf(currentItem)) },
                onMoveToVault = {
                  if (!uiState.vaultState.isUnlocked) {
                    Toast.makeText(context, "Unlock Vault tab first", Toast.LENGTH_SHORT).show()
                  } else {
                    viewModel.moveItemsToVault(listOf(currentItem))
                    navController.popBackStack()
                  }
                },
                onDelete = {
                  viewModel.moveToTrash(listOf(currentItem.id))
                  navController.popBackStack()
                },
                onShowInfo = {
                  scope.launch {
                    val exif = viewModel.loadExifDetails(currentItem)
                    infoSheetTarget = currentItem to exif
                  }
                },
              )
            }
          }

          composable(
            route = "video_player?uri={uri}&title={title}&vault={vault}&id={id}&pos={pos}",
            arguments =
              listOf(
                navArgument("uri") { type = NavType.StringType },
                navArgument("title") { type = NavType.StringType; defaultValue = "Video" },
                navArgument("vault") { type = NavType.BoolType; defaultValue = false },
                navArgument("id") { type = NavType.LongType; defaultValue = -1L },
                navArgument("pos") { type = NavType.LongType; defaultValue = 0L },
              ),
          ) { entry ->
            val uriStr = entry.arguments?.getString("uri") ?: ""
            val title = entry.arguments?.getString("title") ?: "Video"
            val isVault = entry.arguments?.getBoolean("vault") ?: false
            val mediaId = entry.arguments?.getLong("id") ?: -1L
            val initialPos = entry.arguments?.getLong("pos") ?: 0L
            VideoPlayerScreen(
              title = title,
              mediaUri = Uri.parse(uriStr),
              isVaultVideo = isVault,
              initialPositionMs = initialPos,
              vaultManager = viewModel.vaultManager,
              onSavePosition = { pos ->
                if (!isVault && mediaId > 0L) {
                  viewModel.updatePlaybackPosition(mediaId, pos)
                }
              },
              onBack = { navController.popBackStack() },
            )
          }

          composable(
            route = "editor?uri={uri}",
            arguments = listOf(navArgument("uri") { type = NavType.StringType }),
          ) { entry ->
            val uriStr = entry.arguments?.getString("uri") ?: ""
            PhotoEditorScreen(
              imageUri = Uri.parse(uriStr),
              onSavedCopy = {
                viewModel.syncMediaLibrary()
                navController.popBackStack()
              },
              onBack = { navController.popBackStack() },
            )
          }

          composable(LuminaRoutes.SETTINGS) {
            SettingsScreen(
              themeMode = uiState.preferences.themeMode,
              dynamicColor = uiState.preferences.dynamicColor,
              onSelectThemeMode = viewModel::setThemeMode,
              onToggleDynamicColor = viewModel::setDynamicColor,
              onOpenOnboarding = {
                navController.navigate(LuminaRoutes.ONBOARDING) { launchSingleTop = true }
              },
              onBack = { navController.popBackStack() },
            )
          }
        }
      }
    }
  }

  infoSheetTarget?.let { (item, exif) ->
    MediaInfoSheet(
      item = item,
      exif = exif,
      onDismiss = { infoSheetTarget = null },
    )
  }

  if (showAddToAlbumDialog) {
    var newName by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showAddToAlbumDialog = false },
      title = { Text(stringResource(R.string.action_add_to_album)) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          uiState.customAlbums.forEach { album ->
            Row(
              modifier =
                Modifier.fillMaxWidth()
                  .clickable {
                    viewModel.addSelectionToCustomAlbum(album.albumId)
                    showAddToAlbumDialog = false
                  }
                  .padding(vertical = 10.dp),
            ) {
              Text(text = album.name, style = MaterialTheme.typography.bodyLarge)
            }
          }
          OutlinedTextField(
            value = newName,
            onValueChange = { newName = it },
            label = { Text(stringResource(R.string.albums_new_album_hint)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (newName.isNotBlank()) {
              viewModel.createCustomAlbum(newName.trim(), attachSelected = true)
              showAddToAlbumDialog = false
            }
          }
        ) {
          Text(stringResource(R.string.action_create))
        }
      },
      dismissButton = {
        TextButton(onClick = { showAddToAlbumDialog = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }

  if (showCopyFolderDialog) {
    AlertDialog(
      onDismissRequest = { showCopyFolderDialog = false },
      title = { Text(stringResource(R.string.copy_to_folder_title)) },
      text = {
        OutlinedTextField(
          value = copyFolderInput,
          onValueChange = { copyFolderInput = it },
          label = { Text(stringResource(R.string.copy_to_folder_hint)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            showCopyFolderDialog = false
            scope.launch {
              viewModel.copySelectionToFolder(viewModel.getSelectedMediaItems(), copyFolderInput)
            }
          }
        ) {
          Text(stringResource(R.string.action_copy))
        }
      },
      dismissButton = {
        TextButton(onClick = { showCopyFolderDialog = false }) {
          Text(stringResource(R.string.action_cancel))
        }
      },
    )
  }
}
