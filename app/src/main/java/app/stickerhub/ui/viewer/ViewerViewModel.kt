package app.stickerhub.ui.viewer

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.stickerhub.AppContainer
import app.stickerhub.R
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.data.repository.MediaFileDetailInfo
import app.stickerhub.domain.MediaKind
import app.stickerhub.share.LargeFileWarningKind
import app.stickerhub.share.SocialAppShortcut
import app.stickerhub.ui.browse.PendingShareRequest
import app.stickerhub.ui.common.UiText
import app.stickerhub.ui.navigation.Routes
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ViewerUiState(
    val files: List<MediaFileEntity> = emptyList(),
    val initialIndex: Int = 0,
    val rootTreeUri: Uri? = null,
    val isLoaded: Boolean = false,
    val socialApps: List<SocialAppShortcut> = emptyList(),
    val infoSheetData: MediaFileDetailInfo? = null,
    val deleteTarget: MediaFileEntity? = null,
    val pendingLargeShare: PendingShareRequest? = null
)

class ViewerViewModel(
    private val container: AppContainer,
    private val source: String,
    private val folderId: Long?,
    private val query: String?,
    private val kindName: String?,
    private val favoritesOnly: Boolean,
    private val requestedIndex: Int
) : ViewModel() {

    private val _uiState = MutableStateFlow(ViewerUiState())
    val uiState: StateFlow<ViewerUiState> = _uiState.asStateFlow()

    private val _snackbarMessage = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<UiText> = _snackbarMessage.asSharedFlow()

    init {
        viewModelScope.launch {
            val treeUri = container.stickerRepository.getRootTreeUri()
            val settings = container.settingsStore.settingsFlow.first()
            val files = if (source == Routes.VIEWER_SOURCE_SEARCH) {
                val scopeRelPath = folderId?.let { container.stickerRepository.getFolderById(it)?.relPath }
                val kind = kindName?.takeIf { it.isNotBlank() }?.let {
                    runCatching { MediaKind.valueOf(it) }.getOrNull()
                }
                container.stickerRepository.searchFilesOnce(
                    query = query.orEmpty(),
                    scopeFolderRelPath = scopeRelPath,
                    kind = kind,
                    favoritesOnly = favoritesOnly
                )
            } else {
                container.stickerRepository.getFolderFilesSorted(folderId ?: 0L, settings.sortOrder)
            }

            val safeIndex = if (files.isEmpty()) 0 else requestedIndex.coerceIn(0, files.lastIndex)
            val apps = container.shareHelper.queryInstalledSocialApps()
            _uiState.value = ViewerUiState(
                files = files,
                initialIndex = safeIndex,
                rootTreeUri = treeUri,
                isLoaded = true,
                socialApps = apps
            )
        }
    }

    fun buildUri(docId: String): Uri? {
        val tree = _uiState.value.rootTreeUri ?: return null
        return container.stickerRepository.buildDocumentUri(tree, docId)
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

    fun toggleFavorite(file: MediaFileEntity) {
        viewModelScope.launch {
            container.stickerRepository.toggleFavorite(file.id)
            _uiState.update { state ->
                state.copy(
                    files = state.files.map { item ->
                        if (item.id == file.id) item.copy(isFavorite = !item.isFavorite) else item
                    }
                )
            }
        }
    }

    fun requestShare(activityContext: Context, file: MediaFileEntity, targetPackage: String? = null) {
        val warning = container.shareHelper.checkLargeFileWarning(listOf(file))
        if (warning != LargeFileWarningKind.NONE) {
            _uiState.update {
                it.copy(pendingLargeShare = PendingShareRequest(listOf(file), targetPackage, warning))
            }
        } else {
            viewModelScope.launch {
                container.shareHelper.shareSingle(activityContext, file, targetPackage)
            }
        }
    }

    fun confirmPendingLargeShare(activityContext: Context) {
        val pending = _uiState.value.pendingLargeShare ?: return
        _uiState.update { it.copy(pendingLargeShare = null) }
        viewModelScope.launch {
            container.shareHelper.shareMultiple(activityContext, pending.files, pending.targetPackage)
        }
    }

    fun dismissPendingLargeShare() {
        _uiState.update { it.copy(pendingLargeShare = null) }
    }

    fun openWithOtherApp(activityContext: Context, file: MediaFileEntity) {
        viewModelScope.launch {
            val launched = container.shareHelper.openWithOtherApp(activityContext, file)
            if (!launched) {
                _snackbarMessage.tryEmit(UiText.StringResText(R.string.share_open_with_failed))
            }
        }
    }

    fun openInfo(file: MediaFileEntity) {
        viewModelScope.launch {
            val info = container.stickerRepository.getFileDetailInfo(file)
            _uiState.update { it.copy(infoSheetData = info) }
        }
    }

    fun closeInfo() {
        _uiState.update { it.copy(infoSheetData = null) }
    }

    fun requestDelete(file: MediaFileEntity) {
        _uiState.update { it.copy(deleteTarget = file) }
    }

    fun dismissDelete() {
        _uiState.update { it.copy(deleteTarget = null) }
    }

    fun confirmDelete(onEmptyAfterDelete: () -> Unit) {
        val target = _uiState.value.deleteTarget ?: return
        _uiState.update { it.copy(deleteTarget = null) }
        viewModelScope.launch {
            val deleted = container.stickerRepository.deleteFiles(listOf(target.id))
            if (deleted > 0) {
                val remaining = _uiState.value.files.filterNot { it.id == target.id }
                _uiState.update { it.copy(files = remaining) }
                _snackbarMessage.tryEmit(UiText.StringResText(R.string.browse_deleted_count, listOf(deleted)))
                if (remaining.isEmpty()) {
                    onEmptyAfterDelete()
                }
            }
        }
    }

    companion object {
        fun factory(
            container: AppContainer,
            source: String,
            folderId: Long?,
            query: String?,
            kindName: String?,
            favoritesOnly: Boolean,
            index: Int
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ViewerViewModel(container, source, folderId, query, kindName, favoritesOnly, index) as T
            }
        }
    }
}
