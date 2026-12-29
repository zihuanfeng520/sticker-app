package app.stickerhub.ui.settings

import android.content.Intent
import android.os.Build
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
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
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.stickerhub.BuildConfig
import app.stickerhub.R
import app.stickerhub.data.saf.RootFolderStore
import app.stickerhub.data.settings.AutoSyncInterval
import app.stickerhub.data.settings.PreviewBg
import app.stickerhub.data.settings.SortOrder
import app.stickerhub.data.settings.SyncMode
import app.stickerhub.data.settings.ThemeMode
import app.stickerhub.data.settings.ThumbSize
import app.stickerhub.ui.common.Formatters
import app.stickerhub.ui.common.UpdateAvailableDialog
import app.stickerhub.ui.common.openUpdateDownloadUrl
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.tabularNums

private enum class SettingsDialogKind {
    THEME,
    THUMB_SIZE,
    PREVIEW_BG,
    SORT_ORDER,
    SYNC_MODE,
    AUTO_SYNC,
    LANGUAGE
}

private enum class AppLanguageOption(val tag: String) {
    SYSTEM(""),
    ZH_TW("zh-TW"),
    ZH_CN("zh-CN"),
    EN("en"),
    JA("ja")
}

private fun currentAppLanguage(): AppLanguageOption {
    val locales = AppCompatDelegate.getApplicationLocales()
    if (locales.isEmpty) return AppLanguageOption.SYSTEM
    val tag = locales.toLanguageTags()
    return when {
        tag.startsWith("zh-CN", ignoreCase = true) || tag.startsWith("zh-Hans", ignoreCase = true) -> AppLanguageOption.ZH_CN
        tag.startsWith("zh", ignoreCase = true) -> AppLanguageOption.ZH_TW
        tag.startsWith("en", ignoreCase = true) -> AppLanguageOption.EN
        tag.startsWith("ja", ignoreCase = true) -> AppLanguageOption.JA
        else -> AppLanguageOption.SYSTEM
    }
}

private fun applyAppLanguage(option: AppLanguageOption) {
    val locales = if (option.tag.isEmpty()) {
        LocaleListCompat.getEmptyLocaleList()
    } else {
        LocaleListCompat.forLanguageTags(option.tag)
    }
    AppCompatDelegate.setApplicationLocales(locales)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    modifier: Modifier = Modifier
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    var activeDialog by remember { mutableStateOf<SettingsDialogKind?>(null) }

    LaunchedEffect(Unit) {
        viewModel.refreshCacheSize()
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg.resolve(context), duration = SnackbarDuration.Short)
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        viewModel.onNewRootFolderPicked(result.data?.data)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = {
                        Text(
                            text = stringResource(R.string.settings_title),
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
                .verticalScroll(rememberScrollState())
                .padding(Dimens.Space16),
            verticalArrangement = Arrangement.spacedBy(Dimens.Space24)
        ) {
            // Storage & Index
            SettingsSection(title = stringResource(R.string.settings_section_storage)) {
                SettingsRow(
                    title = stringResource(R.string.settings_root_folder),
                    subtitle = state.rootFolder?.displayPath ?: "-",
                    trailingText = stringResource(R.string.settings_root_folder_change),
                    onClick = {
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                            addFlags(
                                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                putExtra(
                                    DocumentsContract.EXTRA_INITIAL_URI,
                                    RootFolderStore.initialPicturesUri()
                                )
                            }
                        }
                        folderPicker.launch(intent)
                    }
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_rescan),
                    subtitle = stringResource(R.string.settings_rescan_summary),
                    onClick = viewModel::triggerRescan
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_clear_cache),
                    subtitle = stringResource(
                        R.string.settings_cache_size,
                        Formatters.formatFileSize(state.cacheSizeBytes)
                    ),
                    tabularSubtitle = true,
                    onClick = viewModel::clearCache
                )
            }

            // Appearance & Browsing
            SettingsSection(title = stringResource(R.string.settings_section_appearance)) {
                SettingsRow(
                    title = stringResource(R.string.settings_theme),
                    subtitle = themeLabel(state.settings.themeMode),
                    showChevron = true,
                    onClick = { activeDialog = SettingsDialogKind.THEME }
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_dynamic_color),
                        subtitle = stringResource(R.string.settings_dynamic_color_summary),
                        checked = state.settings.dynamicColor,
                        onCheckedChange = viewModel::setDynamicColor
                    )
                }
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_thumb_size),
                    subtitle = thumbSizeLabel(state.settings.thumbSize),
                    showChevron = true,
                    onClick = { activeDialog = SettingsDialogKind.THUMB_SIZE }
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_preview_bg),
                    subtitle = previewBgLabel(state.settings.previewBg),
                    showChevron = true,
                    onClick = { activeDialog = SettingsDialogKind.PREVIEW_BG }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_grid_animate_gif),
                    subtitle = stringResource(R.string.settings_grid_animate_gif_summary),
                    checked = state.settings.gridAnimateGif,
                    onCheckedChange = viewModel::setGridAnimateGif
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_default_sort),
                    subtitle = sortOrderLabel(state.settings.sortOrder),
                    showChevron = true,
                    onClick = { activeDialog = SettingsDialogKind.SORT_ORDER }
                )
            }

            // Sync
            SettingsSection(title = stringResource(R.string.settings_section_sync)) {
                SettingsRow(
                    title = stringResource(R.string.settings_sync_mode),
                    subtitle = syncModeLabel(state.settings.syncMode),
                    showChevron = true,
                    onClick = { activeDialog = SettingsDialogKind.SYNC_MODE }
                )
                if (state.settings.syncMode == SyncMode.MIRROR) {
                    SettingsDivider()
                    SettingsSwitchRow(
                        title = stringResource(R.string.settings_mirror_delete_untracked),
                        subtitle = stringResource(R.string.settings_mirror_delete_untracked_summary),
                        checked = state.settings.mirrorDeleteUntracked,
                        onCheckedChange = viewModel::setMirrorDeleteUntracked
                    )
                }
                SettingsDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_sync_on_launch),
                    subtitle = stringResource(R.string.settings_sync_on_launch_summary),
                    checked = state.settings.syncOnLaunch,
                    onCheckedChange = viewModel::setSyncOnLaunch
                )
                SettingsDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_wifi_only),
                    subtitle = stringResource(R.string.settings_wifi_only_summary),
                    checked = state.settings.wifiOnly,
                    onCheckedChange = viewModel::setWifiOnly
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_auto_sync),
                    subtitle = autoSyncLabel(state.settings.autoSyncInterval),
                    showChevron = true,
                    onClick = { activeDialog = SettingsDialogKind.AUTO_SYNC }
                )
            }

            // System & About
            SettingsSection(title = stringResource(R.string.settings_section_other)) {
                val activeLanguage = currentAppLanguage()
                SettingsRow(
                    title = stringResource(R.string.settings_language),
                    subtitle = languageLabel(activeLanguage),
                    showChevron = true,
                    onClick = { activeDialog = SettingsDialogKind.LANGUAGE }
                )
                SettingsDivider()
                SettingsSwitchRow(
                    title = stringResource(R.string.settings_auto_check_update),
                    subtitle = stringResource(R.string.settings_auto_check_update_summary),
                    checked = state.settings.autoCheckAppUpdate,
                    onCheckedChange = viewModel::setAutoCheckAppUpdate
                )
                SettingsDivider()
                SettingsRow(
                    title = stringResource(R.string.settings_check_update_now),
                    subtitle = if (state.isCheckingUpdate) {
                        stringResource(R.string.update_checking)
                    } else {
                        stringResource(R.string.settings_version, BuildConfig.VERSION_NAME)
                    },
                    tabularSubtitle = !state.isCheckingUpdate,
                    showChevron = !state.isCheckingUpdate,
                    enabled = !state.isCheckingUpdate,
                    onClick = viewModel::checkForUpdatesNow
                )
            }

            Spacer(modifier = Modifier.height(Dimens.Space16))
        }
    }

    when (activeDialog) {
        SettingsDialogKind.THEME -> {
            SingleChoiceDialog(
                title = stringResource(R.string.settings_theme),
                options = ThemeMode.entries.map { it to themeLabel(it) },
                selected = state.settings.themeMode,
                onSelect = {
                    viewModel.setThemeMode(it)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
        SettingsDialogKind.THUMB_SIZE -> {
            SingleChoiceDialog(
                title = stringResource(R.string.settings_thumb_size),
                options = ThumbSize.entries.map { it to thumbSizeLabel(it) },
                selected = state.settings.thumbSize,
                onSelect = {
                    viewModel.setThumbSize(it)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
        SettingsDialogKind.PREVIEW_BG -> {
            SingleChoiceDialog(
                title = stringResource(R.string.settings_preview_bg),
                options = PreviewBg.entries.map { it to previewBgLabel(it) },
                selected = state.settings.previewBg,
                onSelect = {
                    viewModel.setPreviewBg(it)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
        SettingsDialogKind.SORT_ORDER -> {
            SingleChoiceDialog(
                title = stringResource(R.string.settings_default_sort),
                options = SortOrder.entries.map { it to sortOrderLabel(it) },
                selected = state.settings.sortOrder,
                onSelect = {
                    viewModel.setSortOrder(it)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
        SettingsDialogKind.SYNC_MODE -> {
            SingleChoiceDescriptionDialog(
                title = stringResource(R.string.settings_sync_mode),
                options = listOf(
                    Triple(
                        SyncMode.KEEP_LOCAL,
                        stringResource(R.string.settings_sync_mode_keep_local),
                        stringResource(R.string.settings_sync_mode_keep_local_desc)
                    ),
                    Triple(
                        SyncMode.MIRROR,
                        stringResource(R.string.settings_sync_mode_mirror),
                        stringResource(R.string.settings_sync_mode_mirror_desc)
                    )
                ),
                selected = state.settings.syncMode,
                onSelect = {
                    viewModel.setSyncMode(it)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
        SettingsDialogKind.AUTO_SYNC -> {
            SingleChoiceDialog(
                title = stringResource(R.string.settings_auto_sync),
                options = AutoSyncInterval.entries.map { it to autoSyncLabel(it) },
                selected = state.settings.autoSyncInterval,
                onSelect = {
                    viewModel.setAutoSyncInterval(it)
                    activeDialog = null
                },
                onDismiss = { activeDialog = null }
            )
        }
        SettingsDialogKind.LANGUAGE -> {
            SingleChoiceDialog(
                title = stringResource(R.string.settings_language),
                options = AppLanguageOption.entries.map { it to languageLabel(it) },
                selected = currentAppLanguage(),
                onSelect = {
                    activeDialog = null
                    applyAppLanguage(it)
                },
                onDismiss = { activeDialog = null }
            )
        }
        null -> Unit
    }

    state.availableUpdate?.let { info ->
        UpdateAvailableDialog(
            info = info,
            onDownload = {
                viewModel.dismissUpdateDialog()
                openUpdateDownloadUrl(context, info)
            },
            onDismiss = viewModel::dismissUpdateDialog
        )
    }
}

@Composable
private fun SettingsSection(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Dimens.Space8, bottom = Dimens.Space8)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Dimens.RadiusCard))
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
            content = content
        )
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailingText: String? = null,
    showChevron: Boolean = false,
    enabled: Boolean = true,
    tabularSubtitle: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = Dimens.Space16, vertical = Dimens.Space12),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = if (tabularSubtitle) {
                    MaterialTheme.typography.bodySmall.tabularNums()
                } else {
                    MaterialTheme.typography.bodySmall
                },
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (trailingText != null) {
            Spacer(modifier = Modifier.width(Dimens.Space12))
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelLarge,
                color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showChevron) {
            Spacer(modifier = Modifier.width(Dimens.Space8))
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f)
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = Dimens.Space16, vertical = Dimens.Space12),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(Dimens.Space12))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsDivider() {
    HorizontalDivider(
        thickness = Dimens.Hairline,
        color = MaterialTheme.colorScheme.outlineVariant,
        modifier = Modifier.padding(horizontal = Dimens.Space16)
    )
}

@Composable
private fun <T> SingleChoiceDialog(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(Dimens.RadiusCard),
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column {
                options.forEach { (value, label) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = Dimens.MinTouchTarget)
                            .clickable { onSelect(value) }
                            .padding(vertical = Dimens.Space4),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = value == selected,
                            onClick = { onSelect(value) }
                        )
                        Spacer(modifier = Modifier.width(Dimens.Space8))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun <T> SingleChoiceDescriptionDialog(
    title: String,
    options: List<Triple<T, String, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(Dimens.RadiusCard),
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Dimens.Space8)) {
                options.forEach { (value, label, description) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = Dimens.MinTouchTarget)
                            .clickable { onSelect(value) }
                            .padding(vertical = Dimens.Space4),
                        verticalAlignment = Alignment.Top
                    ) {
                        RadioButton(
                            selected = value == selected,
                            onClick = { onSelect(value) }
                        )
                        Spacer(modifier = Modifier.width(Dimens.Space8))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_close))
            }
        }
    )
}

@Composable
private fun syncModeLabel(mode: SyncMode): String = when (mode) {
    SyncMode.KEEP_LOCAL -> stringResource(R.string.settings_sync_mode_keep_local)
    SyncMode.MIRROR -> stringResource(R.string.settings_sync_mode_mirror)
}

@Composable
private fun themeLabel(mode: ThemeMode): String = when (mode) {
    ThemeMode.SYSTEM -> stringResource(R.string.settings_theme_system)
    ThemeMode.LIGHT -> stringResource(R.string.settings_theme_light)
    ThemeMode.DARK -> stringResource(R.string.settings_theme_dark)
}

@Composable
private fun thumbSizeLabel(size: ThumbSize): String = when (size) {
    ThumbSize.SMALL -> stringResource(R.string.settings_thumb_small)
    ThumbSize.MEDIUM -> stringResource(R.string.settings_thumb_medium)
    ThumbSize.LARGE -> stringResource(R.string.settings_thumb_large)
}

@Composable
private fun previewBgLabel(bg: PreviewBg): String = when (bg) {
    PreviewBg.CHECKER -> stringResource(R.string.settings_preview_bg_checker)
    PreviewBg.AUTO -> stringResource(R.string.settings_preview_bg_auto)
    PreviewBg.LIGHT -> stringResource(R.string.settings_preview_bg_light)
    PreviewBg.DARK -> stringResource(R.string.settings_preview_bg_dark)
}

@Composable
private fun sortOrderLabel(order: SortOrder): String = when (order) {
    SortOrder.NAME_ASC -> stringResource(R.string.sort_name_asc)
    SortOrder.NAME_DESC -> stringResource(R.string.sort_name_desc)
    SortOrder.DATE_DESC -> stringResource(R.string.sort_date_desc)
    SortOrder.DATE_ASC -> stringResource(R.string.sort_date_asc)
}

@Composable
private fun autoSyncLabel(interval: AutoSyncInterval): String = when (interval) {
    AutoSyncInterval.OFF -> stringResource(R.string.settings_auto_sync_off)
    AutoSyncInterval.HOURS_12 -> stringResource(R.string.settings_auto_sync_12h)
    AutoSyncInterval.HOURS_24 -> stringResource(R.string.settings_auto_sync_24h)
}

@Composable
private fun languageLabel(option: AppLanguageOption): String = when (option) {
    AppLanguageOption.SYSTEM -> stringResource(R.string.settings_language_system)
    AppLanguageOption.ZH_TW -> stringResource(R.string.settings_language_zh_tw)
    AppLanguageOption.ZH_CN -> stringResource(R.string.settings_language_zh_cn)
    AppLanguageOption.EN -> stringResource(R.string.settings_language_en)
    AppLanguageOption.JA -> stringResource(R.string.settings_language_ja)
}
