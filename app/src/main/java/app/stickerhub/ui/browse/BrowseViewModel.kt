package app.stickerhub.ui.browse

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.stickerhub.AppContainer
import app.stickerhub.R
import app.stickerhub.data.db.FolderEntity
import app.stickerhub.data.db.FolderWithPreview
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.data.repository.MediaFileDetailInfo
import app.stickerhub.data.saf.ScanProgress
import app.stickerhub.data.settings.AppSettings
import app.stickerhub.data.settings.SortOrder
import app.stickerhub.share.LargeFileWarningKind
import app.stickerhub.share.SocialAppShortcut
import app.stickerhub.ui.common.UiText
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FolderDeletePrompt(
    val folder: FolderWithPreview,
    val recursiveFileCount: Int,
    val isRepoRoot: Boolean
)

data class PendingShareRequest(
    val files: List<MediaFileEntity>,
    val targetPackage: String?,
    val warningKind: LargeFileWarningKind
)

data class BrowseUiState(
    val currentFolder: FolderEntity? = null,
    val breadcrumb: List<FolderEntity> = emptyList(),
    val subfolders: List<FolderWithPreview> = emptyList(),
    val files: List<MediaFileEntity> = emptyList(),
    val rootTreeUri: Uri? = null,
    val settings: AppSettings = AppSettings(),
    val scanProgress: ScanProgress = ScanProgress(),
    val selectedIds: Set<Long> = emptySet(),
    val socialApps: List<SocialAppShortcut> = emptyList(),
    val actionSheetFile: MediaFileEntity? = null,
    val infoSheetData: MediaFileDetailInfo? = null,
    val deleteSingleFile: MediaFileEntity? = null,
    val showDeleteSelectedConfirm: Boolean = false,
    val folderDeletePrompt: FolderDeletePrompt? = null,
    val pendingLargeShare: PendingShareRequest? = null
) {
    val isSelectionMode: Boolean get() = selectedIds.isNotEmpty()
    val isAtRoot: Boolean get() = currentFolder == null || currentFolder.parentId == null
}

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseViewModel(
    private val container: AppContainer,
    initialFolderId: Long?
) : ViewModel() {

    private val currentFolderId = MutableStateFlow(initialFolderId)
    private val selectedIds = MutableStateFlow<Set<Long>>(emptySet())
    private val socialApps = MutableStateFlow<List<SocialAppShortcut>>(emptyList())

    private val actionSheetFile = MutableStateFlow<MediaFileEntity?>(null)
    private val infoSheetData = MutableStateFlow<MediaFileDetailInfo?>(null)
    private val deleteSingleFile = MutableStateFlow<MediaFileEntity?>(null)
    private val showDeleteSelectedConfirm = MutableStateFlow(false)
    private val folderDeletePrompt = MutableStateFlow<FolderDeletePrompt?>(null)
    private val pendingLargeShare = MutableStateFlow<PendingShareRequest?>(null)

    private val _snackbarMessage = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<UiText> = _snackbarMessage.asSharedFlow()

    private val folderContentsFlow = combine(
        currentFolderId,
        container.settingsStore.settingsFlow
    ) { folderId, settings -> folderId to settings }
        .flatMapLatest { (folderId, settings) ->
            container.stickerRepository.observeFolder(folderId, settings.sortOrder)
        }

    private val breadcrumbFlow = currentFolderId.flatMapLatest { folderId ->
        container.stickerRepository.observeBreadcrumb(folderId)
    }

    private val modalStateFlow = combine(
        actionSheetFile,
        infoSheetData,
        deleteSingleFile,
        showDeleteSelectedConfirm,
        folderDeletePrompt
    ) { sheet, info, delSingle, delMulti, delFolder ->
        ModalTuple(sheet, info, delSingle, delMulti, delFolder)
    }

    val uiState: StateFlow<BrowseUiState> = combine(
        folderContentsFlow,
        breadcrumbFlow,
        container.settingsStore.settingsFlow,
        container.stickerRepository.scanProgress,
        combine(selectedIds, socialApps, modalStateFlow, pendingLargeShare) { sel, apps, modal, share ->
            ExtraTuple(sel, apps, modal, share)
        }
    ) { contents, breadcrumb, settings, scan, extra ->
        BrowseUiState(
            currentFolder = contents.currentFolder,
            breadcrumb = breadcrumb,
            subfolders = contents.subfolders,
            files = contents.files,
            rootTreeUri = contents.rootTreeUri,
            settings = settings,
            scanProgress = scan,
            selectedIds = extra.selectedIds,
            socialApps = extra.socialApps,
            actionSheetFile = extra.modal.actionSheetFile,
            infoSheetData = extra.modal.infoSheetData,
            deleteSingleFile = extra.modal.deleteSingleFile,
            showDeleteSelectedConfirm = extra.modal.showDeleteSelectedConfirm,
            folderDeletePrompt = extra.modal.folderDeletePrompt,
            pendingLargeShare = extra.pendingLargeShare
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BrowseUiState()
    )

    init {
        viewModelScope.launch {
            socialApps.value = container.shareHelper.queryInstalledSocialApps()
        }
        if (initialFolderId != null && initialFolderId > 0L) {
            viewModelScope.launch {
                container.stickerRepository.quickScanFolder(initialFolderId)
            }
        }
    }

    fun openFolder(folderId: Long?) {
        selectedIds.value = emptySet()
        currentFolderId.value = folderId
        // Lazy single-level quick scan (1 SAF query, millisecond refresh)
        viewModelScope.launch {
            container.stickerRepository.quickScanFolder(folderId)
        }
    }

    fun navigateUp(): Boolean {
        if (selectedIds.value.isNotEmpty()) {
            selectedIds.value = emptySet()
            return true
        }
        val current = uiState.value.currentFolder ?: return false
        val parentId = current.parentId ?: return false
        currentFolderId.value = parentId
        return true
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch {
            container.settingsStore.setSortOrder(order)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val current = uiState.value.currentFolder
            if (current == null || current.parentId == null) {
                container.stickerRepository.rescan(isRootFolderChange = false)
            } else {
                container.stickerRepository.quickScanFolder(current.id)
            }
        }
    }

    fun syncAllRepos() {
        viewModelScope.launch {
            container.syncScheduler.syncAll()
        }
    }

    fun buildUri(docId: String): Uri? {
        val tree = uiState.value.rootTreeUri ?: return null
        return container.stickerRepository.buildDocumentUri(tree, docId)
    }

    fun toggleSelection(fileId: Long) {
        selectedIds.update { cur ->
            if (fileId in cur) cur - fileId else cur + fileId
        }
    }

    fun enterSelectionWith(fileId: Long) {
        selectedIds.update { it + fileId }
    }

    fun selectAll() {
        selectedIds.value = uiState.value.files.map { it.id }.toSet()
    }

    fun clearSelection() {
        selectedIds.value = emptySet()
    }

    fun toggleFavorite(fileId: Long) {
        viewModelScope.launch {
            container.stickerRepository.toggleFavorite(fileId)
        }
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

    fun requestShare(activityContext: Context, files: List<MediaFileEntity>, targetPackage: String?) {
        if (files.isEmpty()) return
        val warning = container.shareHelper.checkLargeFileWarning(files)
        if (warning != LargeFileWarningKind.NONE) {
            pendingLargeShare.value = PendingShareRequest(files, targetPackage, warning)
        } else {
            executeShare(activityContext, files, targetPackage)
        }
    }

    fun confirmPendingLargeShare(activityContext: Context) {
        val pending = pendingLargeShare.value ?: return
        pendingLargeShare.value = null
        executeShare(activityContext, pending.files, pending.targetPackage)
    }

    fun dismissPendingLargeShare() {
        pendingLargeShare.value = null
    }

    private fun executeShare(activityContext: Context, files: List<MediaFileEntity>, targetPackage: String?) {
        viewModelScope.launch {
            container.shareHelper.shareMultiple(activityContext, files, targetPackage)
            clearSelection()
        }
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

    fun requestDeleteSelected() {
        if (selectedIds.value.isNotEmpty()) {
            showDeleteSelectedConfirm.value = true
        }
    }

    fun dismissDeleteSelected() {
        showDeleteSelectedConfirm.value = false
    }

    fun confirmDeleteSelected() {
        val ids = selectedIds.value
        showDeleteSelectedConfirm.value = false
        clearSelection()
        viewModelScope.launch {
            val count = container.stickerRepository.deleteFiles(ids)
            if (count > 0) {
                _snackbarMessage.tryEmit(UiText.StringResText(R.string.browse_deleted_count, listOf(count)))
            }
        }
    }

    fun requestDeleteFolder(folder: FolderWithPreview) {
        viewModelScope.launch {
            val entity = container.stickerRepository.getFolderById(folder.id) ?: return@launch
            val isRepoRoot = container.stickerRepository.isRepoRootFolder(entity)
            folderDeletePrompt.value = FolderDeletePrompt(
                folder = folder,
                recursiveFileCount = folder.recursiveFileCount,
                isRepoRoot = isRepoRoot
            )
        }
    }

    fun dismissDeleteFolder() {
        folderDeletePrompt.value = null
    }

    fun confirmDeleteFolder(alsoRemoveRepo: Boolean) {
        val prompt = folderDeletePrompt.value ?: return
        folderDeletePrompt.value = null
        viewModelScope.launch {
            val deleted = container.stickerRepository.deleteFolder(prompt.folder.id, alsoRemoveRepo)
            if (deleted) {
                _snackbarMessage.tryEmit(UiText.StringResText(R.string.browse_folder_deleted))
            }
        }
    }

    private data class ModalTuple(
        val actionSheetFile: MediaFileEntity?,
        val infoSheetData: MediaFileDetailInfo?,
        val deleteSingleFile: MediaFileEntity?,
        val showDeleteSelectedConfirm: Boolean,
        val folderDeletePrompt: FolderDeletePrompt?
    )

    private data class ExtraTuple(
        val selectedIds: Set<Long>,
        val socialApps: List<SocialAppShortcut>,
        val modal: ModalTuple,
        val pendingLargeShare: PendingShareRequest?
    )

    companion object {
        fun factory(container: AppContainer, initialFolderId: Long?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return BrowseViewModel(container, initialFolderId) as T
                }
            }
    }
}
