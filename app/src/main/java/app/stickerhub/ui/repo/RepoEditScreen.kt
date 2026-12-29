package app.stickerhub.ui.repo

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stickerhub.R
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.LocalReducedMotion
import app.stickerhub.ui.theme.Motion

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepoEditScreen(
    viewModel: RepoEditViewModel,
    onNavigateBack: () -> Unit,
    onSaved: (repoId: Long) -> Unit
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = LocalReducedMotion.current
    var tokenVisible by remember { mutableStateOf(false) }

    // Short horizontal shake on validation/connection error (Spec 8.1.F)
    val shakeOffset = remember { Animatable(0f) }
    LaunchedEffect(state.errorShakeTick) {
        if (state.errorShakeTick > 0 && !reducedMotion) {
            val stepMs = Motion.ErrorShakeMs / 4
            shakeOffset.animateTo(-10f, tween(stepMs))
            shakeOffset.animateTo(10f, tween(stepMs))
            shakeOffset.animateTo(-5f, tween(stepMs))
            shakeOffset.animateTo(0f, tween(stepMs))
        }
    }

    LaunchedEffect(Unit) {
        viewModel.savedRepoId.collect { savedId ->
            onSaved(savedId)
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                            text = stringResource(
                                if (state.isEditMode) R.string.repo_edit_title else R.string.repo_edit_add_title
                            ),
                            style = MaterialTheme.typography.titleLarge
                        )
                    }
                )
                HorizontalDivider(
                    thickness = Dimens.Hairline,
                    color = MaterialTheme.colorScheme.outlineVariant
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(Dimens.Space16)
                .graphicsLayer { translationX = shakeOffset.value },
            verticalArrangement = Arrangement.spacedBy(Dimens.Space16)
        ) {
            // Filled tonal fields with bottom indicator line (Spec 8.1.A accessibility)
            val fieldColors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                focusedIndicatorColor = MaterialTheme.colorScheme.primary,
                unfocusedIndicatorColor = MaterialTheme.colorScheme.outline
            )

            TextField(
                value = state.url,
                onValueChange = viewModel::updateUrl,
                label = { Text(stringResource(R.string.repo_field_url)) },
                placeholder = { Text(stringResource(R.string.repo_field_url_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(topStart = Dimens.RadiusThumbnail, topEnd = Dimens.RadiusThumbnail),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            TextField(
                value = state.branch,
                onValueChange = viewModel::updateBranch,
                label = { Text(stringResource(R.string.repo_field_branch)) },
                placeholder = { Text(stringResource(R.string.repo_field_branch_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(topStart = Dimens.RadiusThumbnail, topEnd = Dimens.RadiusThumbnail),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            TextField(
                value = state.folderName,
                onValueChange = viewModel::updateFolderName,
                label = { Text(stringResource(R.string.repo_field_folder)) },
                placeholder = { Text(stringResource(R.string.repo_field_folder_hint)) },
                singleLine = true,
                shape = RoundedCornerShape(topStart = Dimens.RadiusThumbnail, topEnd = Dimens.RadiusThumbnail),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            TextField(
                value = state.token,
                onValueChange = viewModel::updateToken,
                label = { Text(stringResource(R.string.repo_field_token)) },
                placeholder = {
                    Text(
                        stringResource(
                            if (state.hasExistingToken) R.string.repo_field_token_keep_hint
                            else R.string.repo_field_token_hint
                        )
                    )
                },
                singleLine = true,
                visualTransformation = if (tokenVisible) {
                    VisualTransformation.None
                } else {
                    PasswordVisualTransformation()
                },
                trailingIcon = {
                    IconButton(
                        onClick = { tokenVisible = !tokenVisible },
                        modifier = Modifier.size(Dimens.MinTouchTarget)
                    ) {
                        Icon(
                            imageVector = if (tokenVisible) {
                                Icons.Rounded.VisibilityOff
                            } else {
                                Icons.Rounded.Visibility
                            },
                            contentDescription = stringResource(
                                if (tokenVisible) R.string.repo_token_hide else R.string.repo_token_show
                            )
                        )
                    }
                },
                shape = RoundedCornerShape(topStart = Dimens.RadiusThumbnail, topEnd = Dimens.RadiusThumbnail),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )

            state.error?.let { err ->
                FeedbackBanner(
                    text = err.asString(),
                    isError = true
                )
            }

            state.testMessage?.let { msg ->
                FeedbackBanner(
                    text = msg.asString(),
                    isError = !state.testSucceeded
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Dimens.Space12)
            ) {
                FilledTonalButton(
                    onClick = viewModel::testConnection,
                    enabled = !state.isTesting && !state.isSaving,
                    shape = RoundedCornerShape(Dimens.RadiusButton),
                    modifier = Modifier
                        .weight(1f)
                        .height(Dimens.MinTouchTarget)
                ) {
                    if (state.isTesting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                        Spacer(modifier = Modifier.width(Dimens.Space8))
                        Text(stringResource(R.string.repo_testing))
                    } else {
                        Text(stringResource(R.string.repo_test_connection))
                    }
                }

                // Single primary emphasized action on the screen
                Button(
                    onClick = viewModel::save,
                    enabled = !state.isSaving && !state.isTesting,
                    shape = RoundedCornerShape(Dimens.RadiusButton),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(Dimens.MinTouchTarget)
                ) {
                    Text(stringResource(R.string.action_save))
                }
            }
        }
    }
}

@Composable
private fun FeedbackBanner(
    text: String,
    isError: Boolean
) {
    val container = if (isError) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.primaryContainer
    }
    val content = if (isError) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onPrimaryContainer
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Dimens.RadiusThumbnail))
            .background(container)
            .padding(Dimens.Space12),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (isError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircleOutline,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(Dimens.Space12))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = content
        )
    }
}
