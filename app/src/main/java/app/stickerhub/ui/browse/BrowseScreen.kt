package app.stickerhub.ui.browse

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stickerhub.R
import app.stickerhub.data.settings.SortOrder
import app.stickerhub.ui.common.ConfirmDialog
import app.stickerhub.ui.common.EmptyState
import app.stickerhub.ui.common.ItemActionSheet
import app.stickerhub.ui.common.LargeFileWarningDialog
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.tabularNums
import app.stickerhub.ui.viewer.InfoSheet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BrowseScreen(
    viewModel: BrowseViewModel,
    onOpenSearch: (folderId: Long?) -> Unit,
    onOpenViewer: (folderId: Long, index: Int) -> Unit,
    onOpenRepos: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var sortMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { uiText ->
            snackbarHostState.showSnackbar(
                message = uiText.resolve(context),
                duration = SnackbarDuration.Short
            )
        }
    }

    // Predictive back: exit selection first, then pop up a folder level
    BackHandler(enabled = state.isSelectionMode || !state.isAtRoot) {
        viewModel.navigateUp()
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
            ) {
                if (state.isSelectionMode) {
                    SelectionTopBar(
                        selectedCount = state.selectedIds.size,
                        onClearSelection = viewModel::clearSelection,
                        onSelectAll = viewModel::selectAll,
                        onShareSelected = {
                            val selectedFiles = state.files.filter { it.id in state.selectedIds }
                            viewModel.requestShare(context, selectedFiles, targetPackage = null)
                        },
                        onDeleteSelected = viewModel::requestDeleteSelected
                    )
                } else {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.surface,
                            titleContentColor = MaterialTheme.colorScheme.onSurface,
                            actionIconContentColor = MaterialTheme.colorScheme.onSurface
                        ),
                        title = {
                            Text(
                                text = state.currentFolder?.name?.ifEmpty {
                                    stringResource(R.string.app_name)
                                } ?: stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge
                            )
                        },
                        actions = {
                            Box {
                                IconButton(
                                    onClick = { sortMenuExpanded = true },
                                    modifier = Modifier.size(Dimens.MinTouchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = stringResource(R.string.browse_sort_title)
                                    )
                                }
                                SortDropdownMenu(
                                    expanded = sortMenuExpanded,
                                    currentOrder = state.settings.sortOrder,
                                    onSelect = { order ->
                                        sortMenuExpanded = false
                                        viewModel.setSortOrder(order)
                                    },
                                    onDismiss = { sortMenuExpanded = false }
                                )
                            }
                            IconButton(
                                onClick = { onOpenSearch(state.currentFolder?.id) },
                                modifier = Modifier.size(Dimens.MinTouchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = stringResource(R.string.nav_search)
                                )
                            }
                            IconButton(
                                onClick = viewModel::syncAllRepos,
                                modifier = Modifier.size(Dimens.MinTouchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = stringResource(R.string.action_sync_all)
                                )
                            }
                        }
                    )
                }

                if (state.breadcrumb.size > 1) {
                    Breadcrumb(
                        segments = state.breadcrumb,
                        onSegmentClick = viewModel::openFolder
                    )
                }

                AnimatedVisibility(
                    visible = state.scanProgress.isScanning,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Dimens.Space16, vertical = Dimens.Space4),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.browse_scanning_progress,
                                    state.scanProgress.scannedFiles
                                ),
                                style = MaterialTheme.typography.bodySmall.tabularNums(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    }
                }

                HorizontalDivider(
                    thickness = Dimens.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = state.scanProgress.isScanning,
            onRefresh = viewModel::refresh,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (state.subfolders.isEmpty() && state.files.isEmpty() && !state.scanProgress.isScanning) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        icon = Icons.Rounded.PhotoLibrary,
                        title = stringResource(R.string.browse_empty_title),
                        description = if (state.isAtRoot) {
                            stringResource(R.string.browse_empty_body)
                        } else {
                            stringResource(R.string.browse_empty_subfolder)
                        },
                        actionLabel = if (state.isAtRoot) stringResource(R.string.browse_go_repos) else null,
                        onAction = if (state.isAtRoot) onOpenRepos else null
                    )
                }
            } else {
                StickerGrid(
                    subfolders = state.subfolders,
                    files = state.files,
                    thumbSize = state.settings.thumbSize,
                    previewBg = state.settings.previewBg,
                    animateGif = state.settings.gridAnimateGif,
                    selectionMode = state.isSelectionMode,
                    selectedIds = state.selectedIds,
                    resolveUri = viewModel::buildUri,
                    onFolderClick = { folder -> viewModel.openFolder(folder.id) },
                    onFolderLongClick = viewModel::requestDeleteFolder,
                    onFileClick = { index, file ->
                        if (state.isSelectionMode) {
                            viewModel.toggleSelection(file.id)
                        } else {
                            val folderId = state.currentFolder?.id ?: 0L
                            onOpenViewer(folderId, index)
                        }
                    },
                    onFileLongClick = { file ->
                        if (state.isSelectionMode) {
                            viewModel.toggleSelection(file.id)
                        } else {
                            viewModel.openActionSheet(file)
                        }
                    },
                    onToggleFavorite = { file -> viewModel.toggleFavorite(file.id) }
                )
            }
        }
    }

    // Long-press action sheet
    state.actionSheetFile?.let { file ->
        ItemActionSheet(
            file = file,
            socialApps = state.socialApps,
            showInFolderOption = false,
            onDismiss = viewModel::closeActionSheet,
            onCopy = { viewModel.copyFile(file) },
            onShare = { pkg -> viewModel.requestShare(context, listOf(file), pkg) },
            onDelete = { viewModel.requestDeleteSingle(file) },
            onInfo = { viewModel.openInfoSheet(file) },
            onSelect = { viewModel.enterSelectionWith(file.id) }
        )
    }

    // Info sheet
    state.infoSheetData?.let { info ->
        InfoSheet(
            info = info,
            onDismiss = viewModel::closeInfoSheet
        )
    }

    // Large file share warning
    state.pendingLargeShare?.let { req ->
        LargeFileWarningDialog(
            warningKind = req.warningKind,
            onConfirm = { viewModel.confirmPendingLargeShare(context) },
            onDismiss = viewModel::dismissPendingLargeShare
        )
    }

    // Single file delete confirmation
    state.deleteSingleFile?.let { file ->
        ConfirmDialog(
            title = stringResource(R.string.delete_single_title),
            message = stringResource(R.string.delete_single_message, file.name),
            confirmLabel = stringResource(R.string.action_delete),
            isDestructive = true,
            onConfirm = viewModel::confirmDeleteSingle,
            onDismiss = viewModel::dismissDeleteSingle
        )
    }

    // Multi-select delete confirmation
    if (state.showDeleteSelectedConfirm) {
        val count = state.selectedIds.size
        ConfirmDialog(
            title = pluralStringResource(R.plurals.delete_files_title, count, count),
            message = pluralStringResource(R.plurals.delete_files_message, count, count),
            confirmLabel = stringResource(R.string.action_delete),
            isDestructive = true,
            onConfirm = viewModel::confirmDeleteSelected,
            onDismiss = viewModel::dismissDeleteSelected
        )
    }

    // Folder delete confirmation
    state.folderDeletePrompt?.let { prompt ->
        var removeRepoChecked by remember(prompt.folder.id) { mutableStateOf(false) }
        ConfirmDialog(
            title = stringResource(R.string.delete_folder_title),
            message = stringResource(
                R.string.delete_folder_message,
                prompt.folder.name,
                prompt.recursiveFileCount
            ),
            confirmLabel = stringResource(R.string.action_delete),
            isDestructive = true,
            checkboxLabel = if (prompt.isRepoRoot) {
                stringResource(R.string.delete_repo_folder_checkbox)
            } else {
                null
            },
            checkboxChecked = removeRepoChecked,
            onCheckboxChange = { removeRepoChecked = it },
            onConfirm = { viewModel.confirmDeleteFolder(alsoRemoveRepo = removeRepoChecked) },
            onDismiss = viewModel::dismissDeleteFolder
        )
    }
}

@Composable
private fun SortDropdownMenu(
    expanded: Boolean,
    currentOrder: SortOrder,
    onSelect: (SortOrder) -> Unit,
    onDismiss: () -> Unit
) {
    val items = listOf(
        SortOrder.NAME_ASC to R.string.sort_name_asc,
        SortOrder.NAME_DESC to R.string.sort_name_desc,
        SortOrder.DATE_DESC to R.string.sort_date_desc,
        SortOrder.DATE_ASC to R.string.sort_date_asc
    )
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        items.forEach { (order, labelRes) ->
            DropdownMenuItem(
                text = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (order == currentOrder) {
                            Spacer(modifier = Modifier.width(Dimens.Space8))
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                onClick = { onSelect(order) }
            )
        }
    }
}
