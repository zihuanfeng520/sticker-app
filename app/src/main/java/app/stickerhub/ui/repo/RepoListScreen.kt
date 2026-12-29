package app.stickerhub.ui.repo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stickerhub.R
import app.stickerhub.data.db.RepoSyncStatus
import app.stickerhub.data.sync.SyncPhase
import app.stickerhub.ui.common.EmptyState
import app.stickerhub.ui.common.Formatters
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.tabularNums

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoListScreen(
    viewModel: RepoListViewModel,
    onAddRepo: () -> Unit,
    onOpenDetail: (repoId: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Text(
                            text = stringResource(R.string.repos_title),
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        if (state.items.isNotEmpty()) {
                            IconButton(
                                onClick = viewModel::syncAll,
                                modifier = Modifier.size(Dimens.MinTouchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Sync,
                                    contentDescription = stringResource(R.string.action_sync_all)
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
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddRepo,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(Dimens.RadiusCard)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.action_add_repo)
                )
            }
        }
    ) { innerPadding ->
        if (state.items.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                EmptyState(
                    icon = Icons.Rounded.CloudOff,
                    title = stringResource(R.string.repos_empty_title),
                    description = stringResource(R.string.repos_empty_body),
                    actionLabel = stringResource(R.string.action_add_repo),
                    onAction = onAddRepo
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(
                    start = Dimens.Space16,
                    end = Dimens.Space16,
                    top = Dimens.Space16,
                    bottom = 88.dp
                ),
                verticalArrangement = Arrangement.spacedBy(Dimens.Space12)
            ) {
                items(state.items, key = { it.repo.id }) { item ->
                    RepoCard(
                        item = item,
                        onClick = { onOpenDetail(item.repo.id) },
                        onQuickSync = { viewModel.syncRepo(item.repo.id) }
                    )
                }
            }
        }
    }
}

@Composable
private fun RepoCard(
    item: RepoListItemState,
    onClick: () -> Unit,
    onQuickSync: () -> Unit
) {
    val repo = item.repo
    val progress = item.progress

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Dimens.RadiusCard))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(onClick = onClick)
            .padding(Dimens.Space16)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = repo.folderName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${repo.owner}/${repo.repoName}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!progress.isRunning) {
                IconButton(
                    onClick = onQuickSync,
                    modifier = Modifier.size(Dimens.MinTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Sync,
                        contentDescription = stringResource(R.string.action_sync_now),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            )
        }

        Spacer(modifier = Modifier.height(Dimens.Space8))

        if (progress.isRunning) {
            val phaseLabel = when {
                progress.phase == SyncPhase.DOWNLOADING && progress.total > 0 -> {
                    stringResource(
                        R.string.repo_sync_progress_count,
                        progress.completed,
                        progress.total
                    )
                }
                progress.phase == SyncPhase.LISTING -> {
                    stringResource(R.string.repo_sync_progress_listing)
                }
                else -> stringResource(R.string.repo_sync_progress_preparing)
            }
            Text(
                text = phaseLabel,
                style = MaterialTheme.typography.bodySmall.tabularNums(),
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(6.dp))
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
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                val timeText = repo.lastSyncAt?.let {
                    stringResource(R.string.repo_last_synced, Formatters.formatTimestamp(it))
                } ?: stringResource(R.string.repo_never_synced)
                Text(
                    text = timeText,
                    style = MaterialTheme.typography.bodySmall.tabularNums(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                val (statusText, statusColor) = when (repo.lastSyncStatus) {
                    RepoSyncStatus.OK -> stringResource(R.string.repo_sync_status_ok) to MaterialTheme.colorScheme.primary
                    RepoSyncStatus.FAILED -> stringResource(R.string.repo_sync_status_failed) to MaterialTheme.colorScheme.error
                    RepoSyncStatus.CANCELLED -> stringResource(R.string.repo_sync_status_cancelled) to MaterialTheme.colorScheme.onSurfaceVariant
                    RepoSyncStatus.SYNCING -> stringResource(R.string.repo_sync_status_syncing) to MaterialTheme.colorScheme.primary
                    else -> "" to MaterialTheme.colorScheme.onSurfaceVariant
                }
                if (statusText.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(Dimens.Space8))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium,
                        color = statusColor
                    )
                }
            }
        }
    }
}
