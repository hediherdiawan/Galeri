package com.example.ui.state

import android.app.Application
import android.content.IntentSender
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.example.LuminaApplication
import com.example.core.model.ThemeMode
import com.example.core.preferences.AppPreferences
import com.example.core.preferences.PreferencesRepository
import com.example.data.local.CustomAlbumWithSummary
import com.example.data.local.MediaItemEntity
import com.example.data.local.SearchHistoryEntity
import com.example.data.repository.AlbumFilterType
import com.example.data.repository.MediaExifDetails
import com.example.data.repository.MediaRepository
import com.example.data.repository.SmartAlbumCounts
import com.example.data.search.DictionaryAnalysis
import com.example.data.search.IndonesianSearchDictionary
import com.example.data.search.MediaIndexingWorker
import com.example.data.search.OnDeviceMediaIndexer
import com.example.data.search.SmartSearchEngine
import com.example.vault.VaultManager
import com.example.vault.VaultState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AlbumSelection(
  val filter: AlbumFilterType = AlbumFilterType.ALL,
  val customAlbumId: Long? = null,
  val title: String = "Photos",
)

data class MainUiState(
  val isPreferencesLoaded: Boolean = false,
  val preferences: AppPreferences = AppPreferences(),
  val hasMediaPermission: Boolean = false,
  val isSyncing: Boolean = false,
  val totalMediaCount: Int = 0,
  val indexedMediaCount: Int = 0,
  val smartAlbumCounts: SmartAlbumCounts = SmartAlbumCounts(),
  val customAlbums: List<CustomAlbumWithSummary> = emptyList(),
  val selectedMediaIds: Set<Long> = emptySet(),
  val searchQuery: String = "",
  val searchAnalysis: DictionaryAnalysis? = null,
  val searchResults: List<MediaItemEntity> = emptyList(),
  val searchHistory: List<SearchHistoryEntity> = emptyList(),
  val faceClusters: Map<String, List<MediaItemEntity>> = emptyMap(),
  val vaultState: VaultState = VaultState(),
  val statusMessage: String? = null,
  val pendingDeleteIntentSender: IntentSender? = null,
  val pendingDeleteIds: List<Long> = emptyList(),
)

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class MainViewModel(application: Application) : AndroidViewModel(application) {

  private val app = application as LuminaApplication
  private val mediaDao = app.database.mediaDao()
  private val preferencesRepository = PreferencesRepository(application.applicationContext)
  val mediaRepository = MediaRepository(application.applicationContext, mediaDao)
  val vaultManager: VaultManager = app.vaultManager

  private val dictionary: IndonesianSearchDictionary by lazy {
    IndonesianSearchDictionary.fromContext(application.applicationContext)
  }
  private val searchEngine: SmartSearchEngine by lazy { SmartSearchEngine(dictionary) }
  private val onDeviceIndexer: OnDeviceMediaIndexer by lazy {
    OnDeviceMediaIndexer(application.applicationContext, mediaDao, dictionary)
  }

  private val hasMediaPermissionFlow = MutableStateFlow(false)
  private val isSyncingFlow = MutableStateFlow(false)
  private val selectedIdsFlow = MutableStateFlow<Set<Long>>(emptySet())
  private val searchQueryFlow = MutableStateFlow("")
  private val searchAnalysisFlow = MutableStateFlow<DictionaryAnalysis?>(null)
  private val searchResultsFlow = MutableStateFlow<List<MediaItemEntity>>(emptyList())
  private val statusMessageFlow = MutableStateFlow<String?>(null)
  private val pendingDeleteFlow = MutableStateFlow<Pair<IntentSender?, List<Long>>>(null to emptyList())
  private val activeAlbumFlow = MutableStateFlow(AlbumSelection())

  val activePhotosPagingFlow: Flow<PagingData<MediaItemEntity>> =
    mediaRepository.pagedMedia(AlbumFilterType.ALL).cachedIn(viewModelScope)

  val albumDetailPagingFlow: Flow<PagingData<MediaItemEntity>> =
    activeAlbumFlow
      .flatMapLatest { sel -> mediaRepository.pagedMedia(sel.filter, sel.customAlbumId) }
      .cachedIn(viewModelScope)

  val activeAlbum: StateFlow<AlbumSelection> = activeAlbumFlow.asStateFlow()

  private val basePrefsAndLibraryFlow =
    combine(
      preferencesRepository.preferencesFlow,
      hasMediaPermissionFlow,
      isSyncingFlow,
      mediaRepository.observeTotalCount(),
      mediaRepository.observeIndexedCount(),
    ) { prefs, hasPerm, syncing, totalCount, indexedCount ->
      arrayOf<Any>(prefs, hasPerm, syncing, totalCount, indexedCount)
    }

  private val albumsAndSelectionFlow =
    combine(
      mediaRepository.observeSmartAlbumCounts(),
      mediaRepository.observeCustomAlbums(),
      selectedIdsFlow,
      mediaDao.observeSearchHistory(),
      mediaDao.observeMediaWithFaces(),
    ) { smartCounts, customAlbums, selectedIds, history, faceMedia ->
      arrayOf<Any>(smartCounts, customAlbums, selectedIds, history, faceMedia)
    }

  private val searchAndVaultFlow =
    combine(
      searchQueryFlow,
      searchAnalysisFlow,
      searchResultsFlow,
      vaultManager.state,
      statusMessageFlow,
      pendingDeleteFlow,
    ) { values -> values }

  @Suppress("UNCHECKED_CAST")
  val uiState: StateFlow<MainUiState> =
    combine(basePrefsAndLibraryFlow, albumsAndSelectionFlow, searchAndVaultFlow) {
        base,
        albums,
        sv ->
        val prefs = base[0] as AppPreferences
        val hasPerm = base[1] as Boolean
        val syncing = base[2] as Boolean
        val total = base[3] as Int
        val indexed = base[4] as Int

        val smartCounts = albums[0] as SmartAlbumCounts
        val customAlbums = albums[1] as List<CustomAlbumWithSummary>
        val selectedIds = albums[2] as Set<Long>
        val history = albums[3] as List<SearchHistoryEntity>
        val faceMedia = albums[4] as List<MediaItemEntity>

        val query = sv[0] as String
        val analysis = sv[1] as DictionaryAnalysis?
        val results = sv[2] as List<MediaItemEntity>
        val vault = sv[3] as VaultState
        val status = sv[4] as String?
        val pendingDel = sv[5] as Pair<IntentSender?, List<Long>>

        val clusters =
          if (prefs.faceGroupingConsent) {
            faceMedia
              .filter { it.faceSignature.isNotBlank() }
              .groupBy { it.faceSignature }
              .filterValues { it.isNotEmpty() }
          } else {
            emptyMap()
          }

        MainUiState(
          isPreferencesLoaded = true,
          preferences = prefs,
          hasMediaPermission = hasPerm,
          isSyncing = syncing,
          totalMediaCount = total,
          indexedMediaCount = indexed,
          smartAlbumCounts = smartCounts,
          customAlbums = customAlbums,
          selectedMediaIds = selectedIds,
          searchQuery = query,
          searchAnalysis = analysis,
          searchResults = results,
          searchHistory = history,
          faceClusters = clusters,
          vaultState = vault,
          statusMessage = status,
          pendingDeleteIntentSender = pendingDel.first,
          pendingDeleteIds = pendingDel.second,
        )
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = MainUiState(),
      )

  init {
    viewModelScope.launch {
      mediaRepository
        .observeMediaStoreChanges()
        .debounce(600)
        .collect {
          if (hasMediaPermissionFlow.value) {
            syncMediaLibrary()
          }
        }
    }
  }

  fun onPermissionStateChanged(granted: Boolean) {
    val wasGranted = hasMediaPermissionFlow.value
    hasMediaPermissionFlow.value = granted
    if (granted && !wasGranted) {
      syncMediaLibrary()
    }
  }

  fun syncMediaLibrary() {
    viewModelScope.launch {
      isSyncingFlow.value = true
      runCatching {
        mediaRepository.syncFromMediaStore()
        MediaIndexingWorker.enqueueBatteryFriendly(getApplication())
      }
      isSyncingFlow.value = false
    }
  }

  fun runImmediateIndexingBatch() {
    viewModelScope.launch {
      val consent = uiState.value.preferences.faceGroupingConsent
      val count = onDeviceIndexer.indexNextBatch(batchSize = 25, includeFaceGrouping = consent)
      if (count > 0 && searchQueryFlow.value.isNotBlank()) {
        runSmartSearch(searchQueryFlow.value)
      }
      statusMessageFlow.value =
        if (count > 0) "Indexed $count items on device" else "All items are already indexed"
    }
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch { preferencesRepository.setThemeMode(mode) }
  }

  fun setDynamicColor(enabled: Boolean) {
    viewModelScope.launch { preferencesRepository.setDynamicColor(enabled) }
  }

  fun completeOnboarding() {
    viewModelScope.launch { preferencesRepository.setHasSeenOnboarding(true) }
  }

  fun setGridColumns(columns: Int) {
    viewModelScope.launch { preferencesRepository.setGridColumns(columns) }
  }

  fun setFaceGroupingConsent(enabled: Boolean) {
    viewModelScope.launch {
      preferencesRepository.setFaceGroupingConsent(enabled)
      if (enabled) {
        MediaIndexingWorker.enqueueBatteryFriendly(getApplication())
      }
    }
  }

  fun openAlbum(filter: AlbumFilterType, title: String, customAlbumId: Long? = null) {
    activeAlbumFlow.value = AlbumSelection(filter = filter, customAlbumId = customAlbumId, title = title)
  }

  fun toggleMediaSelection(id: Long) {
    val cur = selectedIdsFlow.value.toMutableSet()
    if (!cur.add(id)) cur.remove(id)
    selectedIdsFlow.value = cur
  }

  fun clearSelection() {
    selectedIdsFlow.value = emptySet()
  }

  fun toggleFavoriteForIds(ids: List<Long>, favorite: Boolean) {
    viewModelScope.launch { mediaRepository.toggleFavorite(ids, favorite) }
  }

  fun moveToTrash(ids: List<Long>) {
    viewModelScope.launch {
      mediaRepository.moveToTrash(ids)
      selectedIdsFlow.value = emptySet()
      statusMessageFlow.value = "Moved ${ids.size} item(s) to Trash"
    }
  }

  fun restoreFromTrash(ids: List<Long>) {
    viewModelScope.launch {
      mediaRepository.restoreFromTrash(ids)
      selectedIdsFlow.value = emptySet()
      statusMessageFlow.value = "Restored ${ids.size} item(s)"
    }
  }

  fun requestPermanentDelete(items: List<MediaItemEntity>) {
    viewModelScope.launch {
      val uris = items.map { Uri.parse(it.contentUri) }
      val sender = mediaRepository.buildDeleteIntentSender(uris)
      if (sender != null) {
        pendingDeleteFlow.value = sender to items.map { it.id }
      } else {
        val count = mediaRepository.deletePermanentlyDirect(items)
        selectedIdsFlow.value = emptySet()
        statusMessageFlow.value = "Permanently deleted $count item(s)"
      }
    }
  }

  fun onPendingDeleteResult(confirmed: Boolean) {
    val ids = pendingDeleteFlow.value.second
    pendingDeleteFlow.value = null to emptyList()
    if (confirmed && ids.isNotEmpty()) {
      viewModelScope.launch {
        mediaRepository.removeFromIndexAfterExternalDelete(ids)
        selectedIdsFlow.value = emptySet()
        statusMessageFlow.value = "Removed ${ids.size} item(s)"
      }
    }
  }

  fun createCustomAlbum(name: String, attachSelected: Boolean = false) {
    viewModelScope.launch {
      val ids = if (attachSelected) selectedIdsFlow.value.toList() else emptyList()
      mediaRepository.createCustomAlbum(name, ids)
      if (attachSelected) selectedIdsFlow.value = emptySet()
      statusMessageFlow.value = "Album \"$name\" created"
    }
  }

  fun addSelectionToCustomAlbum(albumId: Long) {
    val ids = selectedIdsFlow.value.toList()
    if (ids.isEmpty()) return
    viewModelScope.launch {
      mediaRepository.addMediaToCustomAlbum(albumId, ids)
      selectedIdsFlow.value = emptySet()
      statusMessageFlow.value = "Added ${ids.size} item(s) to album"
    }
  }

  fun copySelectionToFolder(items: List<MediaItemEntity>, folderName: String) {
    viewModelScope.launch {
      val copied = mediaRepository.copyMediaToFolder(items, folderName)
      selectedIdsFlow.value = emptySet()
      statusMessageFlow.value = "Copied $copied item(s) to $folderName"
    }
  }

  suspend fun getSelectedMediaItems(): List<MediaItemEntity> {
    val ids = selectedIdsFlow.value.toList()
    return ids.mapNotNull { mediaRepository.getMediaById(it) }
  }

  suspend fun loadMediaById(id: Long): MediaItemEntity? = mediaRepository.getMediaById(id)

  suspend fun loadExifDetails(item: MediaItemEntity): MediaExifDetails =
    mediaRepository.readExifDetails(item)

  fun updatePlaybackPosition(id: Long, positionMs: Long) {
    viewModelScope.launch { mediaRepository.updatePlaybackPosition(id, positionMs) }
  }

  fun updateSearchQuery(query: String) {
    searchQueryFlow.value = query
    if (query.isBlank()) {
      searchAnalysisFlow.value = null
      searchResultsFlow.value = emptyList()
    } else {
      runSmartSearch(query)
    }
  }

  fun commitSearchQueryToHistory(query: String) {
    val clean = query.trim()
    if (clean.isEmpty()) return
    viewModelScope.launch {
      mediaDao.saveSearchQuery(SearchHistoryEntity(query = clean))
    }
  }

  fun clearSearchHistory() {
    viewModelScope.launch { mediaDao.clearSearchHistory() }
  }

  private fun runSmartSearch(query: String) {
    viewModelScope.launch(Dispatchers.Default) {
      val candidates = mediaDao.getRecentMedia(limit = 10000)
      val res = searchEngine.search(query, candidates)
      searchAnalysisFlow.value = res.analysis
      searchResultsFlow.value = res.matches
    }
  }

  // Vault operations
  fun setupVault(pin: String, enableBiometric: Boolean, onRecoveryCode: (String) -> Unit) {
    viewModelScope.launch {
      val code = vaultManager.setupVault(pin.toCharArray(), enableBiometric)
      onRecoveryCode(code)
    }
  }

  fun unlockVaultWithPassword(pin: String, onError: (String) -> Unit) {
    viewModelScope.launch {
      val res = vaultManager.unlockWithPassword(pin.toCharArray())
      res.onFailure { onError(it.message ?: "Unlock failed") }
    }
  }

  fun unlockVaultWithRecoveryCode(code: String, onError: (String) -> Unit) {
    viewModelScope.launch {
      val res = vaultManager.unlockWithRecoveryCode(code)
      res.onFailure { onError(it.message ?: "Invalid recovery code") }
    }
  }

  fun unlockVaultWithBiometric(onError: (String) -> Unit) {
    viewModelScope.launch {
      val res = vaultManager.unlockAfterBiometricSuccess()
      res.onFailure { onError(it.message ?: "Biometric unlock failed") }
    }
  }

  @Volatile private var suppressAutoLockNextStop: Boolean = false

  fun suppressAutoLockForSystemFlow() {
    suppressAutoLockNextStop = true
  }

  fun onActivityStarted() {
    suppressAutoLockNextStop = false
  }

  fun onActivityStopped(isChangingConfigurations: Boolean) {
    if (!isChangingConfigurations && !suppressAutoLockNextStop) {
      vaultManager.lock()
    }
  }

  fun lockVault() {
    vaultManager.lock()
  }

  fun moveItemsToVault(items: List<MediaItemEntity>) {
    if (!vaultManager.state.value.isUnlocked) {
      statusMessageFlow.value = "Unlock Vault first before hiding items"
      return
    }
    viewModelScope.launch {
      val res = vaultManager.importMediaIntoVault(items)
      res.onSuccess { imported ->
        selectedIdsFlow.value = emptySet()
        if (imported.isNotEmpty()) {
          // Verified encrypted copy exists -> now safely request removal of originals
          requestPermanentDelete(imported)
          statusMessageFlow.value = "Encrypted ${imported.size} item(s) in Vault"
        }
      }.onFailure { err ->
        statusMessageFlow.value = err.message ?: "Failed hiding items in Vault"
      }
    }
  }

  fun restoreVaultItem(vaultId: String) {
    viewModelScope.launch {
      val res = vaultManager.restoreItemToGallery(vaultId)
      res.onSuccess {
        syncMediaLibrary()
        statusMessageFlow.value = "Restored item to Pictures/Lumina Restored"
      }.onFailure { err ->
        statusMessageFlow.value = err.message ?: "Failed restoring item"
      }
    }
  }

  fun deleteVaultItem(vaultId: String) {
    viewModelScope.launch {
      vaultManager.deleteVaultItem(vaultId)
      statusMessageFlow.value = "Deleted item from Vault"
    }
  }

  fun exportVaultBackup(destUri: Uri) {
    viewModelScope.launch {
      val res = vaultManager.exportEncryptedBackup(destUri)
      res.onSuccess { count ->
        statusMessageFlow.value = "Exported encrypted backup ($count items)"
      }.onFailure {
        statusMessageFlow.value = "Backup export failed: ${it.message}"
      }
    }
  }

  fun importVaultBackup(srcUri: Uri) {
    viewModelScope.launch {
      val res = vaultManager.importEncryptedBackup(srcUri)
      res.onSuccess { count ->
        statusMessageFlow.value = "Restored encrypted backup ($count items). Please unlock Vault."
      }.onFailure {
        statusMessageFlow.value = "Backup import failed: ${it.message}"
      }
    }
  }

  suspend fun loadVaultThumb(vaultId: String): Bitmap? = vaultManager.loadThumbnailBitmap(vaultId)

  suspend fun loadVaultFullImage(vaultId: String): Bitmap? =
    vaultManager.loadFullImageBitmap(vaultId)

  fun clearStatusMessage() {
    statusMessageFlow.value = null
  }
}
