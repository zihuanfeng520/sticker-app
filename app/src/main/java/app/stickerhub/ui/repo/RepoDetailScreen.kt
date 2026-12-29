package app.stickerhub.ui.repo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stickerhub.R
import app.stickerhub.data.sync.SyncPhase
import app.stickerhub.domain.AppError
import app.stickerhub.ui.common.ConfirmDialog
import app.stickerhub.ui.common.Formatters
import app.stickerhub.ui.common.toUiText
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.tabularNums

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoDetailScreen(
    viewModel: RepoDetailViewModel,
    onNavigateBack: () -> Unit,
    onEditRepo: (repoId: Long) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showRemoveConfirm by remember { mutableStateOf(false) }
    var removeWithFiles by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg.resolve(context), duration = SnackbarDuration.Short)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.removed.collect {
            onNavigateBack()
        }
    }

    val repo = state.repo

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    navigationIcon = {
                        IconButton(
                            onClick = onNavigateBack,
                            modifier = Modifier.size(Dimens.MinTouchTarget)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.action_back)
                            )
                        }
                    },
                    title = {
                        Text(
                            text = repo?.folderName ?: stringResource(R.string.repo_detail_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    actions = {
                        if (repo != null) {
                            IconButton(
                                onClick = { onEditRepo(repo.id) },
                                modifier = Modifier.size(Dimens.MinTouchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = stringResource(R.string.action_edit)
                                )
                            }
                            IconButton(
                                onClick = { showRemoveConfirm = true },
                                modifier = Modifier.size(Dimens.MinTouchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.repo_detail_remove),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                )
                HorizontalDivider(
                    thickness = Dimens.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }
    ) { innerPadding ->
        if (repo == null) return@Scaffold

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(Dimens.Space16),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space16)
        ) {
            if (state.isTokenMissing) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Dimens.RadiusCard))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(Dimens.Space16),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Spacer(modifier = Modifier.width(Dimens.Space12))
                    Text(
                        text = stringResource(R.string.repo_detail_token_missing_banner),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Repo metadata card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dimens.RadiusCard))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(Dimens.Space16),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space8)
            ) {
                Text(
                    text = "${repo.owner}/${repo.repoName}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(
                        R.string.repo_detail_branch,
                        repo.branch ?: stringResource(R.string.repo_detail_branch_default)
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.repo_detail_folder, repo.folderName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = repo.lastSyncAt?.let {
                        stringResource(R.string.repo_last_synced, Formatters.formatTimestamp(it))
                    } ?: stringResource(R.string.repo_never_synced),
                    style = MaterialTheme.typography.bodySmall.tabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (repo.lastError != null && !state.progress.isRunning) {
                    Spacer(modifier = Modifier.height(Dimens.Space4))
                    val err = AppError.fromCode(repo.lastError, repo.lastErrorMeta)
                    Text(
                        text = err.toUiText().asString(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Spacer(modifier = Modifier.height(Dimens.Space8))

                if (state.progress.isRunning) {
                    val progress = state.progress
                    val progressText = when {
                        progress.phase == SyncPhase.DOWNLOADING && progress.total > 0 ->
                            stringResource(R.string.repo_sync_progress_count, progress.completed, progress.total)
                        progress.phase == SyncPhase.LISTING ->
                            stringResource(R.string.repo_sync_progress_listing)
                        else -> stringResource(R.string.repo_sync_progress_preparing)
                    }
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.labelLarge.tabularNums(),
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (progress.total > 0) {
                        LinearProgressIndicator(
                            progress = { (progress.completed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                        )
                    }
                    Spacer(modifier = Modifier.height(Dimens.Space8))
                    FilledTonalButton(
                        onClick = viewModel::cancelSync,
                        shape = RoundedCornerShape(Dimens.RadiusButton),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Dimens.MinTouchTarget)
                    ) {
                        Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(Dimens.Space8))
                        Text(stringResource(R.string.action_stop_sync))
                    }
                } else {
                    Button(
                        onClick = viewModel::syncNow,
                        shape = RoundedCornerShape(Dimens.RadiusButton),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Dimens.MinTouchTarget)
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(Dimens.Space8))
                        Text(stringResource(R.string.action_sync_now))
                    }
                }
            }

            // Stats card
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dimens.RadiusCard))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(Dimens.Space16),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space8)
            ) {
                Text(
                    text = stringResource(R.string.repo_detail_summary_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (repo.lastSyncAt != null) {
                    Text(
                        text = stringResource(
                            R.string.repo_detail_last_result,
                            repo.lastAdded,
                            repo.lastUpdated,
                            repo.lastSkipped,
                            repo.lastFailed
                        ),
                        style = MaterialTheme.typography.bodyMedium.tabularNums(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = stringResource(R.string.repo_detail_synced_count, state.stats.syncedCount),
                    style = MaterialTheme.typography.bodyMedium.tabularNums(),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.repo_detail_remote_removed, state.stats.remoteRemovedCount),
                    style = MaterialTheme.typography.bodyMedium.tabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.repo_detail_user_deleted, state.stats.userDeletedCount),
                    style = MaterialTheme.typography.bodyMedium.tabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.repo_detail_failed_count, state.stats.failedCount),
                    style = MaterialTheme.typography.bodyMedium.tabularNums(),
                    color = if (state.stats.failedCount > 0) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )

                if (state.stats.userDeletedCount > 0) {
                    Spacer(modifier = Modifier.height(Dimens.Space4))
                    FilledTonalButton(
                        onClick = { showRestoreConfirm = true },
                        shape = RoundedCornerShape(Dimens.RadiusButton),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(Dimens.MinTouchTarget)
                    ) {
                        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(Dimens.Space8))
                        Text(stringResource(R.string.repo_detail_restore_deleted))
                    }
                }
            }

            // Failed files list
            if (state.failedRecords.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Dimens.RadiusCard))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(Dimens.Space16)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.repo_detail_failed_section),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = viewModel::retryAllFailed) {
                            Text(stringResource(R.string.repo_detail_retry_failed))
                        }
                    }

                    Spacer(modifier = Modifier.height(Dimens.Space4))

                    state.failedRecords.forEachIndexed { idx, record ->
                        val errText = AppError.fromCode(record.lastError).toUiText().asString()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = Dimens.MinTouchTarget)
                                .padding(vertical = Dimens.Space8),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = record.remotePath,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = errText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            IconButton(
                                onClick = { viewModel.retrySingleFailed(record.remotePath) },
                                modifier = Modifier.size(Dimens.MinTouchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_retry),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        if (idx < state.failedRecords.lastIndex) {
                            HorizontalDivider(
                                thickness = Dimens.Hairline,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRestoreConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.repo_detail_restore_confirm_title),
            message = stringResource(
                R.string.repo_detail_restore_confirm_message,
                state.stats.userDeletedCount
            ),
            confirmLabel = stringResource(R.string.action_confirm),
            onConfirm = {
                showRestoreConfirm = false
                viewModel.restoreDeleted()
            },
            onDismiss = { showRestoreConfirm = false }
        )
    }

    if (showRemoveConfirm && repo != null) {
        ConfirmDialog(
            title = stringResource(R.string.repo_detail_remove_title),
            message = stringResource(R.string.repo_detail_remove_message, repo.folderName),
            confirmLabel = stringResource(R.string.action_delete),
            isDestructive = true,
            checkboxLabel = stringResource(R.string.repo_detail_remove_with_files),
            checkboxChecked = removeWithFiles,
            onCheckboxChange = { removeWithFiles = it },
            onConfirm = {
                showRemoveConfirm = false
                viewModel.removeRepo(deleteFiles = removeWithFiles)
            },
            onDismiss = { showRemoveConfirm = false }
        )
    }
}
