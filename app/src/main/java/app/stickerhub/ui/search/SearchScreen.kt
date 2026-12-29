package app.stickerhub.ui.search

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stickerhub.R
import app.stickerhub.data.repository.StickerRepository
import app.stickerhub.domain.MediaKind
import app.stickerhub.ui.browse.toCellMinWidth
import app.stickerhub.ui.common.ConfirmDialog
import app.stickerhub.ui.common.EmptyState
import app.stickerhub.ui.common.ItemActionSheet
import app.stickerhub.ui.common.LargeFileWarningDialog
import app.stickerhub.ui.common.StickerThumbnail
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.viewer.InfoSheet

@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    onOpenFolder: (folderId: Long) -> Unit,
    onOpenViewer: (folderId: Long?, query: String, kind: String?, favoritesOnly: Boolean, index: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val keyboard = LocalSoftwareKeyboardController.current
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(
                message = msg.resolve(context),
                duration = SnackbarDuration.Short
            )
        }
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
                    .statusBarsPadding()
            ) {
                // Apple HIG rounded search field with tonal fill and accessible focus ring
                OutlinedTextField(
                    value = state.query,
                    onValueChange = viewModel::updateQuery,
                    placeholder = {
                        Text(
                            text = stringResource(R.string.search_placeholder),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    trailingIcon = {
                        if (state.query.isNotEmpty()) {
                            IconButton(
                                onClick = { viewModel.updateQuery("") },
                                modifier = Modifier.size(Dimens.MinTouchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.action_clear)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            viewModel.submitSearch()
                            keyboard?.hide()
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Dimens.Space16, vertical = Dimens.Space8)
                )

                // Scope & MediaKind filter chips
                LazyRow(
                    contentPadding = PaddingValues(horizontal = Dimens.Space16, vertical = Dimens.Space4),
                    horizontalArrangement = Arrangement.spacedBy(Dimens.Space8)
                ) {
                    if (state.scopeFolder != null) {
                        item(key = "scope_toggle") {
                            FilterChip(
                                selected = state.useCurrentFolderScope,
                                onClick = { viewModel.setUseCurrentFolderScope(!state.useCurrentFolderScope) },
                                label = {
                                    Text(
                                        text = if (state.useCurrentFolderScope) {
                                            state.scopeFolder!!.name
                                        } else {
                                            stringResource(R.string.search_scope_current)
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }

                    item(key = "filter_favorites") {
                        FilterChip(
                            selected = state.favoritesOnly,
                            onClick = viewModel::toggleFavoritesFilter,
                            leadingIcon = {
                                Icon(
                                    imageVector = if (state.favoritesOnly) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text(stringResource(R.string.search_filter_favorite)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                selectedLeadingIconColor = MaterialTheme.colorScheme.error
                            )
                        )
                    }

                    val kindFilters = listOf(
                        null to R.string.search_filter_all,
                        MediaKind.IMAGE to R.string.search_filter_image,
                        MediaKind.GIF to R.string.search_filter_gif,
                        MediaKind.VIDEO to R.string.search_filter_video
                    )
                    kindFilters.forEach { (kind, labelRes) ->
                        item(key = "kind_${kind?.name ?: "ALL"}") {
                            FilterChip(
                                selected = state.selectedKind == kind,
                                onClick = { viewModel.setSelectedKind(kind) },
                                label = { Text(stringResource(labelRes)) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            )
                        }
                    }
                }

                HorizontalDivider(
                    thickness = Dimens.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                !state.hasActiveFilterOrQuery -> {
                    if (state.settings.recentSearches.isEmpty()) {
                        EmptyState(
                            icon = Icons.Rounded.Search,
                            title = stringResource(R.string.search_idle_title),
                            description = stringResource(R.string.search_idle_body),
                            modifier = Modifier.align(Alignment.Center)
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(Dimens.Space16)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.search_recent_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(onClick = viewModel::clearRecentSearches) {
                                    Text(stringResource(R.string.search_clear_recent))
                                }
                            }
                            Spacer(modifier = Modifier.height(Dimens.Space4))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(Dimens.RadiusCard))
                                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            ) {
                                state.settings.recentSearches.forEachIndexed { idx, recent ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = Dimens.MinTouchTarget)
                                            .clickable { viewModel.selectRecentSearch(recent) }
                                            .padding(start = Dimens.Space16, end = Dimens.Space8),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.History,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(Dimens.Space12))
                                        Text(
                                            text = recent,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        IconButton(
                                            onClick = { viewModel.removeRecentSearch(recent) },
                                            modifier = Modifier.size(Dimens.MinTouchTarget)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.action_delete),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    if (idx < state.settings.recentSearches.lastIndex) {
                                        HorizontalDivider(
                                            thickness = Dimens.Hairline,
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            modifier = Modifier.padding(horizontal = Dimens.Space16)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                state.folders.isEmpty() && state.files.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Rounded.SearchOff,
                        title = stringResource(R.string.search_empty_title),
                        description = stringResource(R.string.search_empty_body),
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                else -> {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = state.settings.thumbSize.toCellMinWidth()),
                        contentPadding = PaddingValues(
                            start = Dimens.Space12,
                            end = Dimens.Space12,
                            top = Dimens.Space8,
                            bottom = Dimens.Space24
                        ),
                        horizontalArrangement = Arrangement.spacedBy(Dimens.Space8),
                        verticalArrangement = Arrangement.spacedBy(Dimens.Space8),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (state.isTruncated) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = stringResource(
                                        R.string.search_limit_notice,
                                        StickerRepository.SEARCH_LIMIT
                                    ),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(Dimens.RadiusThumbnail))
                                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                        .padding(Dimens.Space12)
                                )
                            }
                        }

                        if (state.folders.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = stringResource(R.string.browse_folders_section),
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(
                                            start = Dimens.Space4,
                                            bottom = Dimens.Space8
                                        )
                                    )
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(Dimens.RadiusCard))
                                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                    ) {
                                        state.folders.forEachIndexed { idx, folder ->
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .heightIn(min = Dimens.MinTouchTarget)
                                                    .clickable {
                                                        viewModel.submitSearch()
                                                        onOpenFolder(folder.id)
                                                    }
                                                    .padding(
                                                        horizontal = Dimens.Space16,
                                                        vertical = Dimens.Space12
                                                    ),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Folder,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Spacer(modifier = Modifier.width(Dimens.Space12))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = folder.name,
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = folder.relPath,
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.Rounded.ChevronRight,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
                                                )
                                            }
                                            if (idx < state.folders.lastIndex) {
                                                HorizontalDivider(
                                                    thickness = Dimens.Hairline,
                                                    color = MaterialTheme.colorScheme.outlineVariant,
                                                    modifier = Modifier.padding(horizontal = Dimens.Space16)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(Dimens.Space8))
                                }
                            }
                        }

                        if (state.files.isNotEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Text(
                                    text = stringResource(R.string.browse_stickers_section),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(
                                        start = Dimens.Space4,
                                        top = Dimens.Space4,
                                        bottom = Dimens.Space4
                                    )
                                )
                            }

                            itemsIndexed(
                                items = state.files,
                                key = { _, file -> file.id }
                            ) { index, file ->
                                val uri = viewModel.buildUri(file.docId)
                                if (uri != null) {
                                    val kind = runCatching { MediaKind.valueOf(file.kind) }
                                        .getOrDefault(MediaKind.IMAGE)
                                    StickerThumbnail(
                                        uri = uri,
                                        fileName = file.name,
                                        kind = kind,
                                        previewBg = state.settings.previewBg,
                                        animateGif = state.settings.gridAnimateGif,
                                        selectionMode = false,
                                        isSelected = false,
                                        isFavorite = file.isFavorite,
                                        onToggleFavorite = { viewModel.toggleFavorite(file.id) },
                                        onClick = {
                                            viewModel.submitSearch()
                                            onOpenViewer(
                                                state.activeScopeFolderId,
                                                state.query,
                                                state.selectedKind?.name,
                                                state.favoritesOnly,
                                                index
                                            )
                                        },
                                        onLongClick = { viewModel.openActionSheet(file) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    state.actionSheetFile?.let { file ->
        ItemActionSheet(
            file = file,
            socialApps = state.socialApps,
            showInFolderOption = true,
            onDismiss = viewModel::closeActionSheet,
            onCopy = { viewModel.copyFile(file) },
            onShare = { pkg -> viewModel.requestShare(context, file, pkg) },
            onDelete = { viewModel.requestDeleteSingle(file) },
            onInfo = { viewModel.openInfoSheet(file) },
            onSelect = { onOpenFolder(file.folderId) },
            onShowInFolder = { onOpenFolder(file.folderId) }
        )
    }

    state.infoSheetData?.let { info ->
        InfoSheet(
            info = info,
            onDismiss = viewModel::closeInfoSheet
        )
    }

    state.pendingLargeShare?.let { req ->
        LargeFileWarningDialog(
            warningKind = req.warningKind,
            onConfirm = { viewModel.confirmPendingLargeShare(context) },
            onDismiss = viewModel::dismissPendingLargeShare
        )
    }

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
}
