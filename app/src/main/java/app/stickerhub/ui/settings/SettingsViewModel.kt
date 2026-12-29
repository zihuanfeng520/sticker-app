package app.stickerhub.ui.settings

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.stickerhub.AppContainer
import app.stickerhub.R
import app.stickerhub.data.github.AppUpdateCheckResult
import app.stickerhub.data.github.AppUpdateInfo
import app.stickerhub.data.saf.RootFolderInfo
import app.stickerhub.data.saf.RootValidationResult
import app.stickerhub.data.settings.AppSettings
import app.stickerhub.data.settings.AutoSyncInterval
import app.stickerhub.data.settings.PreviewBg
import app.stickerhub.data.settings.SortOrder
import app.stickerhub.data.settings.SyncMode
import app.stickerhub.data.settings.ThemeMode
import app.stickerhub.data.settings.ThumbSize
import app.stickerhub.ui.common.UiText
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val rootFolder: RootFolderInfo? = null,
    val cacheSizeBytes: Long = 0L,
    val isScanning: Boolean = false,
    val isCheckingUpdate: Boolean = false,
    val availableUpdate: AppUpdateInfo? = null
)

class SettingsViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val cacheSizeBytes = MutableStateFlow(0L)
    private val isCheckingUpdate = MutableStateFlow(false)
    private val availableUpdate = MutableStateFlow<AppUpdateInfo?>(null)

    private val _snackbarMessage = MutableSharedFlow<UiText>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<UiText> = _snackbarMessage.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        container.settingsStore.settingsFlow,
        container.rootFolderStore.rootFolderFlow,
        cacheSizeBytes,
        container.stickerRepository.scanProgress,
        combine(isCheckingUpdate, availableUpdate) { checking, update -> checking to update }
    ) { settings, root, cacheBytes, scan, (checking, update) ->
        SettingsUiState(
            settings = settings,
            rootFolder = root,
            cacheSizeBytes = cacheBytes,
            isScanning = scan.isScanning,
            isCheckingUpdate = checking,
            availableUpdate = update
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState()
    )

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            cacheSizeBytes.value = container.shareCache.calculateTotalCacheBytes()
        }
    }

    fun onNewRootFolderPicked(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            when (container.rootFolderStore.selectAndSaveRoot(uri)) {
                is RootValidationResult.Valid -> {
                    _snackbarMessage.tryEmit(UiText.StringResText(R.string.settings_rescan_started))
                    container.stickerRepository.rescan(isRootFolderChange = true)
                }
                RootValidationResult.InvalidLocation -> {
                    _snackbarMessage.tryEmit(UiText.StringResText(R.string.setup_error_invalid_root))
                }
                RootValidationResult.NotWritable -> {
                    _snackbarMessage.tryEmit(UiText.StringResText(R.string.setup_error_not_writable))
                }
                RootValidationResult.PermissionLost -> {
                    _snackbarMessage.tryEmit(UiText.StringResText(R.string.setup_error_permission_lost))
                }
            }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settingsStore.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { container.settingsStore.setDynamicColor(enabled) }
    }

    fun setThumbSize(size: ThumbSize) {
        viewModelScope.launch { container.settingsStore.setThumbSize(size) }
    }

    fun setPreviewBg(bg: PreviewBg) {
        viewModelScope.launch { container.settingsStore.setPreviewBg(bg) }
    }

    fun setGridAnimateGif(enabled: Boolean) {
        viewModelScope.launch { container.settingsStore.setGridAnimateGif(enabled) }
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { container.settingsStore.setSortOrder(order) }
    }

    fun setWifiOnly(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsStore.setWifiOnly(enabled)
            container.syncScheduler.updatePeriodicSchedule(
                interval = uiState.value.settings.autoSyncInterval,
                wifiOnly = enabled
            )
        }
    }

    fun setAutoSyncInterval(interval: AutoSyncInterval) {
        viewModelScope.launch {
            container.settingsStore.setAutoSyncInterval(interval)
            container.syncScheduler.updatePeriodicSchedule(
                interval = interval,
                wifiOnly = uiState.value.settings.wifiOnly
            )
        }
    }

    fun setSyncMode(mode: SyncMode) {
        viewModelScope.launch {
            container.settingsStore.setSyncMode(mode)
        }
    }

    fun setMirrorDeleteUntracked(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsStore.setMirrorDeleteUntracked(enabled)
        }
    }

    fun setSyncOnLaunch(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsStore.setSyncOnLaunch(enabled)
        }
    }

    fun setAutoCheckAppUpdate(enabled: Boolean) {
        viewModelScope.launch {
            container.settingsStore.setAutoCheckAppUpdate(enabled)
        }
    }

    fun checkForUpdatesNow() {
        if (isCheckingUpdate.value) return
        viewModelScope.launch {
            isCheckingUpdate.value = true
            when (val res = container.appUpdateChecker.checkLatestRelease()) {
                is AppUpdateCheckResult.UpdateAvailable -> {
                    availableUpdate.value = res.info
                }
                AppUpdateCheckResult.UpToDate -> {
                    _snackbarMessage.tryEmit(UiText.StringResText(R.string.update_up_to_date))
                }
                AppUpdateCheckResult.Error -> {
                    _snackbarMessage.tryEmit(UiText.StringResText(R.string.update_check_failed))
                }
            }
            isCheckingUpdate.value = false
        }
    }

    fun dismissUpdateDialog() {
        availableUpdate.value = null
    }

    fun clearCache() {
        viewModelScope.launch {
            container.shareCache.clearAllCaches()
            refreshCacheSize()
            _snackbarMessage.tryEmit(UiText.StringResText(R.string.settings_cache_cleared))
        }
    }

    fun triggerRescan() {
        viewModelScope.launch {
            _snackbarMessage.tryEmit(UiText.StringResText(R.string.settings_rescan_started))
            container.stickerRepository.rescan(isRootFolderChange = false)
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SettingsViewModel(container) as T
                }
            }
    }
}
