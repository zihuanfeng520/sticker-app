package app.stickerhub.ui.search

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.stickerhub.AppContainer
import app.stickerhub.R
import app.stickerhub.data.db.FolderEntity
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.data.repository.MediaFileDetailInfo
import app.stickerhub.data.repository.SearchResultData
import app.stickerhub.data.settings.AppSettings
import app.stickerhub.domain.MediaKind
import app.stickerhub.share.LargeFileWarningKind
import app.stickerhub.share.SocialAppShortcut
import app.stickerhub.ui.browse.PendingShareRequest
import app.stickerhub.ui.common.UiText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SearchUiState(
    val query: String = "",
    val scopeFolder: FolderEntity? = null,
    val useCurrentFolderScope: Boolean = false,
    val selectedKind: MediaKind? = null,
    val favoritesOnly: Boolean = false,
    val folders: List<FolderEntity> = emptyList(),
    val files: List<MediaFileEntity> = emptyList(),
    val isTruncated: Boolean = false,
    val rootTreeUri: Uri? = null,
    val settings: AppSettings = AppSettings(),
    val socialApps: List<SocialAppShortcut> = emptyList(),
    val actionSheetFile: MediaFileEntity? = null,
    val infoSheetData: MediaFileDetailInfo? = null,
    val deleteSingleFile: MediaFileEntity? = null,
    val pendingLargeShare: PendingShareRequest? = null
) {
    val activeScopeFolderId: Long?
        get() = if (useCurrentFolderScope) scopeFolder?.id else null

    val hasActiveFilterOrQuery: Boolean
        get() = query.isNotBlank() || selectedKind != null || favoritesOnly
}

@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val container: AppContainer,
    initialScopeFolderId: Long?
) : ViewModel() {

    private val queryFlow = MutableStateFlow("")
    private val scopeFolder = MutableStateFlow<FolderEntity?>(null)
    private val useCurrentFolderScope = MutableStateFlow(false)
    private val selectedKind = MutableStateFlow<MediaKind?>(null)
    private val favoritesOnly = MutableStateFlow(false)

    private val socialApps = MutableStateFlow<List<SocialAppShortcut>>(emptyList())
    private val actionSheetFile = MutableStateFlow<MediaFileEntity?>(null)
    private val infoSheetData = MutableStateFlow<MediaFileDetailInfo?>(null)
    private val deleteSingleFile = MutableStateFlow<MediaFileEntity?>(null)
    private val pendingLargeShare = MutableStateFlow<PendingShareRequest?>(null)

    private val _snackbarMessage = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<UiText> = _snackbarMessage.asSharedFlow()

    private val searchResultsFlow = combine(
        queryFlow.debounce(250L),
        scopeFolder,
        useCurrentFolderScope,
        selectedKind,
        favoritesOnly
    ) { q, folder, useScope, kind, favOnly ->
        SearchParams(
            query = q,
            scopeRelPath = if (useScope) folder?.relPath?.ifEmpty { null } else null,
            kind = kind,
            favoritesOnly = favOnly
        )
    }.flatMapLatest { params ->
        if (params.query.isBlank() && params.kind == null && !params.favoritesOnly) {
            flowOf(SearchResultData(emptyList(), emptyList(), isTruncated = false))
        } else {
            container.stickerRepository.search(
                query = params.query,
                scopeFolderRelPath = params.scopeRelPath,
                kind = params.kind,
                favoritesOnly = params.favoritesOnly
            )
        }
    }

    val uiState: StateFlow<SearchUiState> = combine(
        combine(queryFlow, scopeFolder, useCurrentFolderScope, selectedKind, favoritesOnly) { q, folder, useScope, kind, favOnly ->
            FilterTuple(q, folder, useScope, kind, favOnly)
        },
        searchResultsFlow,
        container.stickerRepository.observeRootTreeUri(),
        container.settingsStore.settingsFlow,
        combine(socialApps, actionSheetFile, infoSheetData, deleteSingleFile, pendingLargeShare) { apps, sheet, info, del, share ->
            ModalTuple(apps, sheet, info, del, share)
        }
    ) { filter, results, treeUri, settings, modal ->
        SearchUiState(
            query = filter.query,
            scopeFolder = filter.scopeFolder,
            useCurrentFolderScope = filter.useCurrentFolderScope,
            selectedKind = filter.selectedKind,
            favoritesOnly = filter.favoritesOnly,
            folders = results.folders,
            files = results.files,
            isTruncated = results.isTruncated,
            rootTreeUri = treeUri,
            settings = settings,
            socialApps = modal.socialApps,
            actionSheetFile = modal.actionSheetFile,
            infoSheetData = modal.infoSheetData,
            deleteSingleFile = modal.deleteSingleFile,
            pendingLargeShare = modal.pendingLargeShare
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SearchUiState()
    )

    init {
        viewModelScope.launch {
            socialApps.value = container.shareHelper.queryInstalledSocialApps()
        }
        if (initialScopeFolderId != null && initialScopeFolderId > 0L) {
            viewModelScope.launch {
                val folder = container.stickerRepository.getFolderById(initialScopeFolderId)
                if (folder != null && folder.relPath.isNotEmpty()) {
                    scopeFolder.value = folder
                }
            }
        }
    }

    fun updateQuery(newQuery: String) {
        queryFlow.value = newQuery
    }

    fun submitSearch() {
        val trimmed = queryFlow.value.trim()
        if (trimmed.isNotEmpty()) {
            viewModelScope.launch {
                container.settingsStore.addRecentSearch(trimmed)
            }
        }
    }

    fun selectRecentSearch(text: String) {
        queryFlow.value = text
        viewModelScope.launch {
            container.settingsStore.addRecentSearch(text)
        }
    }

    fun removeRecentSearch(text: String) {
        viewModelScope.launch {
            container.settingsStore.removeRecentSearch(text)
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch {
            container.settingsStore.clearRecentSearches()
        }
    }

    fun setUseCurrentFolderScope(enabled: Boolean) {
        useCurrentFolderScope.value = enabled
    }

    fun setSelectedKind(kind: MediaKind?) {
        selectedKind.value = kind
    }

    fun toggleFavoritesFilter() {
        favoritesOnly.value = !favoritesOnly.value
    }

    fun toggleFavorite(fileId: Long) {
        viewModelScope.launch {
            container.stickerRepository.toggleFavorite(fileId)
        }
    }

    fun buildUri(docId: String): Uri? {
        val tree = uiState.value.rootTreeUri ?: return null
        return container.stickerRepository.buildDocumentUri(tree, docId)
    }

    fun openActionSheet(file: MediaFileEntity) {
        actionSheetFile.value = file
    }

    fun closeActionSheet() {
        actionSheetFile.value = null
    }

    fun openInfoSheet(file: MediaFileEntity) {
        viewModelScope.launch {
            infoSheetData.value = container.stickerRepository.getFileDetailInfo(file)
        }
    }

    fun closeInfoSheet() {
        infoSheetData.value = null
    }

    fun copyFile(file: MediaFileEntity) {
        viewModelScope.launch {
            val ok = container.clipboardHelper.copy(file)
            _snackbarMessage.tryEmit(
                UiText.StringResText(
                    if (ok) R.string.clipboard_copied else R.string.clipboard_copy_failed
                )
            )
        }
    }

    fun requestShare(activityContext: Context, file: MediaFileEntity, targetPackage: String?) {
        val warning = container.shareHelper.checkLargeFileWarning(listOf(file))
        if (warning != LargeFileWarningKind.NONE) {
            pendingLargeShare.value = PendingShareRequest(listOf(file), targetPackage, warning)
        } else {
            viewModelScope.launch {
                container.shareHelper.shareSingle(activityContext, file, targetPackage)
            }
        }
    }

    fun confirmPendingLargeShare(activityContext: Context) {
        val pending = pendingLargeShare.value ?: return
        pendingLargeShare.value = null
        viewModelScope.launch {
            container.shareHelper.shareMultiple(activityContext, pending.files, pending.targetPackage)
        }
    }

    fun dismissPendingLargeShare() {
        pendingLargeShare.value = null
    }

    fun requestDeleteSingle(file: MediaFileEntity) {
        deleteSingleFile.value = file
    }

    fun dismissDeleteSingle() {
        deleteSingleFile.value = null
    }

    fun confirmDeleteSingle() {
        val target = deleteSingleFile.value ?: return
        deleteSingleFile.value = null
        viewModelScope.launch {
            val count = container.stickerRepository.deleteFiles(listOf(target.id))
            if (count > 0) {
                _snackbarMessage.tryEmit(UiText.StringResText(R.string.browse_deleted_count, listOf(count)))
            }
        }
    }

    private data class SearchParams(
        val query: String,
        val scopeRelPath: String?,
        val kind: MediaKind?,
        val favoritesOnly: Boolean
    )

    private data class FilterTuple(
        val query: String,
        val scopeFolder: FolderEntity?,
        val useCurrentFolderScope: Boolean,
        val selectedKind: MediaKind?,
        val favoritesOnly: Boolean
    )

    private data class ModalTuple(
        val socialApps: List<SocialAppShortcut>,
        val actionSheetFile: MediaFileEntity?,
        val infoSheetData: MediaFileDetailInfo?,
        val deleteSingleFile: MediaFileEntity?,
        val pendingLargeShare: PendingShareRequest?
    )

    companion object {
        fun factory(container: AppContainer, scopeFolderId: Long?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SearchViewModel(container, scopeFolderId) as T
                }
            }
    }
}
