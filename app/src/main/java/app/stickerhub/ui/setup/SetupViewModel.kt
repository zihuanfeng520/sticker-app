package app.stickerhub.ui.setup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.stickerhub.AppContainer
import app.stickerhub.R
import app.stickerhub.data.saf.RootValidationResult
import app.stickerhub.ui.common.UiText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class SetupUiState(
    val isScanning: Boolean = false,
    val scannedFiles: Int = 0,
    val error: UiText? = null,
    val completed: Boolean = false
)

class SetupViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _uiState = MutableStateFlow(SetupUiState())
    val uiState: StateFlow<SetupUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            container.mediaScanner.progress.collect { progress ->
                _uiState.update { state ->
                    if (state.isScanning) {
                        state.copy(scannedFiles = progress.scannedFiles)
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun onFolderPicked(uri: Uri?) {
        if (uri == null) return
        viewModelScope.launch {
            _uiState.update { it.copy(error = null) }
            when (container.rootFolderStore.selectAndSaveRoot(uri)) {
                is RootValidationResult.Valid -> {
                    _uiState.update { it.copy(isScanning = true, scannedFiles = 0) }
                    container.stickerRepository.rescan(isRootFolderChange = true)
                    _uiState.update { it.copy(isScanning = false, completed = true) }
                }
                RootValidationResult.InvalidLocation -> {
                    _uiState.update {
                        it.copy(error = UiText.StringResText(R.string.setup_error_invalid_root))
                    }
                }
                RootValidationResult.NotWritable -> {
                    _uiState.update {
                        it.copy(error = UiText.StringResText(R.string.setup_error_not_writable))
                    }
                }
                RootValidationResult.PermissionLost -> {
                    _uiState.update {
                        it.copy(error = UiText.StringResText(R.string.setup_error_permission_lost))
                    }
                }
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return SetupViewModel(container) as T
                }
            }
    }
}
