package app.stickerhub.ui.repo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.stickerhub.AppContainer
import app.stickerhub.R
import app.stickerhub.data.db.RepoEntity
import app.stickerhub.data.db.RepoRecordStats
import app.stickerhub.data.db.SyncRecordEntity
import app.stickerhub.data.repository.RepoTestResult
import app.stickerhub.data.repository.SaveRepoResult
import app.stickerhub.data.sync.RepoSyncUiProgress
import app.stickerhub.domain.RepoUrlParseResult
import app.stickerhub.domain.RepoUrlParser
import app.stickerhub.ui.common.UiText
import app.stickerhub.ui.common.toUiText
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

// ---- Repo List ----

data class RepoListItemState(
    val repo: RepoEntity,
    val progress: RepoSyncUiProgress
)

data class RepoListUiState(
    val items: List<RepoListItemState> = emptyList()
)

class RepoListViewModel(
    private val container: AppContainer
) : ViewModel() {

    val uiState: StateFlow<RepoListUiState> = combine(
        container.repoRepository.observeAll(),
        container.syncScheduler.observeAllRunning()
    ) { repos, progressMap ->
        RepoListUiState(
            items = repos.map { repo ->
                RepoListItemState(
                    repo = repo,
                    progress = progressMap[repo.id] ?: RepoSyncUiProgress(isRunning = false)
                )
            }
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RepoListUiState()
    )

    fun syncAll() {
        viewModelScope.launch {
            container.syncScheduler.syncAll()
        }
    }

    fun syncRepo(repoId: Long) {
        viewModelScope.launch {
            container.syncScheduler.syncNow(repoId)
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return RepoListViewModel(container) as T
                }
            }
    }
}

// ---- Repo Edit ----

data class RepoEditUiState(
    val isEditMode: Boolean = false,
    val url: String = "",
    val branch: String = "",
    val folderName: String = "",
    val folderManuallyEdited: Boolean = false,
    val token: String = "",
    val hasExistingToken: Boolean = false,
    val isTesting: Boolean = false,
    val testMessage: UiText? = null,
    val testSucceeded: Boolean = false,
    val isSaving: Boolean = false,
    val error: UiText? = null,
    val errorShakeTick: Int = 0
)

class RepoEditViewModel(
    private val container: AppContainer,
    private val editingRepoId: Long?
) : ViewModel() {

    private val _uiState = MutableStateFlow(RepoEditUiState(isEditMode = editingRepoId != null))
    val uiState: StateFlow<RepoEditUiState> = _uiState.asStateFlow()

    private val _savedRepoId = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val savedRepoId: SharedFlow<Long> = _savedRepoId.asSharedFlow()

    init {
        if (editingRepoId != null) {
            viewModelScope.launch {
                val repo = container.repoRepository.getById(editingRepoId)
                if (repo != null) {
                    _uiState.update {
                        it.copy(
                            isEditMode = true,
                            url = repo.url,
                            branch = repo.branch.orEmpty(),
                            folderName = repo.folderName,
                            folderManuallyEdited = true,
                            hasExistingToken = !repo.tokenEnc.isNullOrBlank()
                        )
                    }
                }
            }
        }
    }

    fun updateUrl(value: String) {
        _uiState.update { state ->
            val parsed = RepoUrlParser.parse(value)
            val autoFolder = if (!state.folderManuallyEdited && parsed is RepoUrlParseResult.Valid) {
                parsed.repo
            } else {
                state.folderName
            }
            val autoBranch = if (state.branch.isBlank() && parsed is RepoUrlParseResult.Valid && !parsed.branch.isNullOrBlank()) {
                parsed.branch
            } else {
                state.branch
            }
            state.copy(
                url = value,
                folderName = autoFolder,
                branch = autoBranch,
                error = null,
                testMessage = null
            )
        }
    }

    fun updateBranch(value: String) {
        _uiState.update { it.copy(branch = value, error = null) }
    }

    fun updateFolderName(value: String) {
        _uiState.update {
            it.copy(folderName = value, folderManuallyEdited = true, error = null)
        }
    }

    fun updateToken(value: String) {
        _uiState.update { it.copy(token = value, error = null, testMessage = null) }
    }

    fun testConnection() {
        val state = _uiState.value
        val parsed = RepoUrlParser.parse(state.url)
        if (parsed !is RepoUrlParseResult.Valid) {
            triggerError(UiText.StringResText(R.string.repo_error_url_invalid))
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isTesting = true, testMessage = null, error = null) }
            when (val res = container.repoRepository.testConnection(state.url, state.token, editingRepoId)) {
                is RepoTestResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isTesting = false,
                            testSucceeded = true,
                            testMessage = UiText.StringResText(
                                R.string.repo_test_success,
                                listOf(res.defaultBranch)
                            )
                        )
                    }
                }
                is RepoTestResult.Failure -> {
                    _uiState.update {
                        it.copy(
                            isTesting = false,
                            testSucceeded = false,
                            testMessage = res.error.toUiText(),
                            errorShakeTick = it.errorShakeTick + 1
                        )
                    }
                }
            }
        }
    }

    fun save() {
        val state = _uiState.value
        if (RepoUrlParser.parse(state.url) !is RepoUrlParseResult.Valid) {
            triggerError(UiText.StringResText(R.string.repo_error_url_invalid))
            return
        }
        if (state.folderName.trim().isEmpty()) {
            triggerError(UiText.StringResText(R.string.repo_error_folder_empty))
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true, error = null) }
            when (
                val res = container.repoRepository.saveRepo(
                    existingRepoId = editingRepoId,
                    rawUrl = state.url,
                    branchInput = state.branch,
                    folderNameInput = state.folderName,
                    plainTokenInput = state.token
                )
            ) {
                is SaveRepoResult.Saved -> {
                    _uiState.update { it.copy(isSaving = false) }
                    _savedRepoId.tryEmit(res.repoId)
                }
                SaveRepoResult.InvalidUrl -> {
                    _uiState.update { it.copy(isSaving = false) }
                    triggerError(UiText.StringResText(R.string.repo_error_url_invalid))
                }
                SaveRepoResult.EmptyFolderName -> {
                    _uiState.update { it.copy(isSaving = false) }
                    triggerError(UiText.StringResText(R.string.repo_error_folder_empty))
                }
                SaveRepoResult.DuplicateFolderName -> {
                    _uiState.update { it.copy(isSaving = false) }
                    triggerError(UiText.StringResText(R.string.repo_error_folder_duplicate))
                }
                is SaveRepoResult.Failure -> {
                    _uiState.update { it.copy(isSaving = false) }
                    triggerError(res.error.toUiText())
                }
            }
        }
    }

    private fun triggerError(msg: UiText) {
        _uiState.update {
            it.copy(error = msg, errorShakeTick = it.errorShakeTick + 1)
        }
    }

    companion object {
        fun factory(container: AppContainer, repoId: Long?): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return RepoEditViewModel(container, repoId) as T
                }
            }
    }
}

// ---- Repo Detail ----

data class RepoDetailUiState(
    val repo: RepoEntity? = null,
    val stats: RepoRecordStats = RepoRecordStats(0, 0, 0, 0, 0),
    val failedRecords: List<SyncRecordEntity> = emptyList(),
    val progress: RepoSyncUiProgress = RepoSyncUiProgress(),
    val isTokenMissing: Boolean = false
)

class RepoDetailViewModel(
    private val container: AppContainer,
    private val repoId: Long
) : ViewModel() {

    private val _snackbarMessage = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<UiText> = _snackbarMessage.asSharedFlow()

    private val _removed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val removed: SharedFlow<Unit> = _removed.asSharedFlow()

    val uiState: StateFlow<RepoDetailUiState> = combine(
        container.repoRepository.observeById(repoId),
        container.repoRepository.observeStats(repoId),
        container.repoRepository.observeFailedRecords(repoId),
        container.syncScheduler.observe(repoId)
    ) { repo, stats, failed, progress ->
        RepoDetailUiState(
            repo = repo,
            stats = stats ?: RepoRecordStats(0, 0, 0, 0, 0),
            failedRecords = failed,
            progress = progress,
            isTokenMissing = repo?.let { container.repoRepository.isTokenMissing(it) } ?: false
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = RepoDetailUiState()
    )

    fun syncNow() {
        viewModelScope.launch {
            container.syncScheduler.syncNow(repoId)
        }
    }

    fun cancelSync() {
        container.syncScheduler.cancel(repoId)
    }

    fun retryAllFailed() {
        viewModelScope.launch {
            container.repoRepository.retryFailed(repoId)
        }
    }

    fun retrySingleFailed(remotePath: String) {
        viewModelScope.launch {
            container.repoRepository.retryFailed(repoId, singleRemotePath = remotePath)
        }
    }

    fun restoreDeleted() {
        viewModelScope.launch {
            val count = container.repoRepository.restoreDeleted(repoId)
            _snackbarMessage.tryEmit(
                UiText.StringResText(R.string.repo_detail_restored_notice, listOf(count))
            )
        }
    }

    fun removeRepo(deleteFiles: Boolean) {
        viewModelScope.launch {
            container.repoRepository.removeRepo(repoId, deleteFiles = deleteFiles)
            _removed.tryEmit(Unit)
        }
    }

    companion object {
        fun factory(container: AppContainer, repoId: Long): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return RepoDetailViewModel(container, repoId) as T
                }
            }
    }
}
