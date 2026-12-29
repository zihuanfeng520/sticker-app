package app.stickerhub.ui.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stickerhub.R
import app.stickerhub.domain.MediaKind
import app.stickerhub.ui.common.ConfirmDialog
import app.stickerhub.ui.common.LargeFileWarningDialog
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.LocalReducedMotion
import app.stickerhub.ui.theme.Motion
import app.stickerhub.ui.theme.ViewerBackground
import app.stickerhub.ui.theme.ViewerOnBackground
import app.stickerhub.ui.theme.ViewerOnBackgroundSecondary
import app.stickerhub.ui.theme.ViewerScrim
import app.stickerhub.ui.theme.tabularNums
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun ViewerScreen(
    viewModel: ViewerViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reducedMotion = LocalReducedMotion.current
    val snackbarHostState = remember { SnackbarHostState() }

    var chromeVisible by remember { mutableStateOf(true) }
    var menuExpanded by remember { mutableStateOf(false) }
    var isCurrentPageZoomed by remember { mutableStateOf(false) }

    // 1:1 finger-tracked drag-to-dismiss state (Spec Section 8.1.F)
    val dragOffsetY = remember { Animatable(0f) }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(
                message = msg.resolve(context),
                duration = SnackbarDuration.Short
            )
        }
    }

    if (!state.isLoaded) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ViewerBackground)
        )
        return
    }

    if (state.files.isEmpty()) {
        LaunchedEffect(Unit) { onNavigateBack() }
        return
    }

    val pagerState = rememberPagerState(
        initialPage = state.initialIndex.coerceIn(0, state.files.lastIndex),
        pageCount = { state.files.size }
    )

    val currentIndex = pagerState.currentPage.coerceIn(0, state.files.lastIndex)
    val currentFile = state.files[currentIndex]

    LaunchedEffect(currentIndex) {
        isCurrentPageZoomed = false
    }

    val dismissThresholdPx = 220f
    val dragFraction = (abs(dragOffsetY.value) / 600f).coerceIn(0f, 1f)
    val bgAlpha = (1f - dragFraction * 0.7f).coerceIn(0.25f, 1f)
    val contentScale = (1f - dragFraction * 0.14f).coerceIn(0.86f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ViewerBackground.copy(alpha = bgAlpha))
            .pointerInput(isCurrentPageZoomed) {
                if (isCurrentPageZoomed) return@pointerInput
                detectVerticalDragGestures(
                    onVerticalDrag = { _, dragAmount ->
                        val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                        scope.launch { dragOffsetY.snapTo(next) }
                    },
                    onDragEnd = {
                        if (dragOffsetY.value > dismissThresholdPx) {
                            onNavigateBack()
                        } else {
                            scope.launch {
                                dragOffsetY.animateTo(
                                    targetValue = 0f,
                                    animationSpec = Motion.pressReleaseSpring(reducedMotion)
                                )
                            }
                        }
                    },
                    onDragCancel = {
                        scope.launch {
                            dragOffsetY.animateTo(
                                targetValue = 0f,
                                animationSpec = Motion.pressReleaseSpring(reducedMotion)
                            )
                        }
                    }
                )
            }
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isCurrentPageZoomed,
            key = { idx -> state.files[idx].id },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    translationY = dragOffsetY.value
                    scaleX = contentScale
                    scaleY = contentScale
                }
        ) { page ->
            val file = state.files[page]
            val uri = viewModel.buildUri(file.docId)
            val kind = runCatching { MediaKind.valueOf(file.kind) }.getOrDefault(MediaKind.IMAGE)
            if (uri != null) {
                if (kind == MediaKind.VIDEO) {
                    VideoPage(
                        uri = uri,
                        isActivePage = page == pagerState.currentPage,
                        onSingleTap = { chromeVisible = !chromeVisible },
                        onOpenWithOtherApp = { viewModel.openWithOtherApp(context, file) }
                    )
                } else {
                    ImagePage(
                        uri = uri,
                        fileName = file.name,
                        onSingleTap = { chromeVisible = !chromeVisible },
                        onZoomStateChanged = { zoomed ->
                            if (page == pagerState.currentPage) {
                                isCurrentPageZoomed = zoomed
                            }
                        },
                        onOpenWithOtherApp = { viewModel.openWithOtherApp(context, file) }
                    )
                }
            }
        }

        // Top overlay bar (fixed dark scrim + light foreground)
        AnimatedVisibility(
            visible = chromeVisible && dragOffsetY.value == 0f,
            enter = fadeIn(Motion.textFadeTween(reducedMotion)),
            exit = fadeOut(Motion.textFadeTween(reducedMotion)),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ViewerScrim)
                    .statusBarsPadding()
                    .padding(horizontal = Dimens.Space8, vertical = Dimens.Space8),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier.size(Dimens.MinTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = ViewerOnBackground
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = Dimens.Space8)
                ) {
                    Text(
                        text = currentFile.name,
                        style = MaterialTheme.typography.titleSmall,
                        color = ViewerOnBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(
                            R.string.viewer_page_counter,
                            currentIndex + 1,
                            state.files.size
                        ),
                        style = MaterialTheme.typography.bodySmall.tabularNums(),
                        color = ViewerOnBackgroundSecondary
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(Dimens.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = stringResource(R.string.action_more),
                            tint = ViewerOnBackground
                        )
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_copy)) },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                            onClick = {
                                menuExpanded = false
                                viewModel.copyFile(currentFile)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_share)) },
                            leadingIcon = { Icon(Icons.Rounded.Share, null) },
                            onClick = {
                                menuExpanded = false
                                viewModel.requestShare(context, currentFile)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_info)) },
                            leadingIcon = { Icon(Icons.Rounded.Info, null) },
                            onClick = {
                                menuExpanded = false
                                viewModel.openInfo(currentFile)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_open_with)) },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, null) },
                            onClick = {
                                menuExpanded = false
                                viewModel.openWithOtherApp(context, currentFile)
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(R.string.action_delete),
                                    color = MaterialTheme.colorScheme.error
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                viewModel.requestDelete(currentFile)
                            }
                        )
                    }
                }
            }
        }

        // Bottom quick-action bar
        AnimatedVisibility(
            visible = chromeVisible && dragOffsetY.value == 0f,
            enter = fadeIn(Motion.textFadeTween(reducedMotion)),
            exit = fadeOut(Motion.textFadeTween(reducedMotion)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(ViewerScrim)
                    .navigationBarsPadding()
                    .padding(horizontal = Dimens.Space16, vertical = Dimens.Space8),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewerActionButton(
                    icon = if (currentFile.isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = stringResource(
                        if (currentFile.isFavorite) R.string.action_favorited else R.string.action_favorite
                    ),
                    tint = if (currentFile.isFavorite) Color(0xFFFF453A) else ViewerOnBackground,
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        viewModel.toggleFavorite(currentFile)
                    }
                )
                ViewerActionButton(
                    icon = Icons.Rounded.ContentCopy,
                    label = stringResource(R.string.action_copy),
                    onClick = { viewModel.copyFile(currentFile) }
                )
                ViewerActionButton(
                    icon = Icons.Rounded.Share,
                    label = stringResource(R.string.action_share),
                    onClick = { viewModel.requestShare(context, currentFile) }
                )
                ViewerActionButton(
                    icon = Icons.Rounded.Info,
                    label = stringResource(R.string.action_info),
                    onClick = { viewModel.openInfo(currentFile) }
                )
                ViewerActionButton(
                    icon = Icons.Rounded.DeleteOutline,
                    label = stringResource(R.string.action_delete),
                    onClick = { viewModel.requestDelete(currentFile) }
                )
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 76.dp)
        )
    }

    state.infoSheetData?.let { info ->
        InfoSheet(
            info = info,
            onDismiss = viewModel::closeInfo
        )
    }

    state.pendingLargeShare?.let { req ->
        LargeFileWarningDialog(
            warningKind = req.warningKind,
            onConfirm = { viewModel.confirmPendingLargeShare(context) },
            onDismiss = viewModel::dismissPendingLargeShare
        )
    }

    state.deleteTarget?.let { target ->
        ConfirmDialog(
            title = stringResource(R.string.delete_single_title),
            message = stringResource(R.string.delete_single_message, target.name),
            confirmLabel = stringResource(R.string.action_delete),
            isDestructive = true,
            onConfirm = { viewModel.confirmDelete(onEmptyAfterDelete = onNavigateBack) },
            onDismiss = viewModel::dismissDelete
        )
    }
}

@Composable
private fun ViewerActionButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    tint: Color = ViewerOnBackground
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier.size(Dimens.MinTouchTarget)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tint
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = ViewerOnBackgroundSecondary
        )
        Spacer(modifier = Modifier.height(2.dp))
    }
}
