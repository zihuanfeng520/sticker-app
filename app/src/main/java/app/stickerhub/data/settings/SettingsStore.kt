package app.stickerhub.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "stickerhub_settings")

enum class SortOrder {
    NAME_ASC,
    NAME_DESC,
    DATE_DESC,
    DATE_ASC
}

enum class ThumbSize {
    SMALL,
    MEDIUM,
    LARGE
}

enum class PreviewBg {
    CHECKER,
    AUTO,
    LIGHT,
    DARK
}

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK
}

enum class AutoSyncInterval(val hours: Long) {
    OFF(0L),
    HOURS_12(12L),
    HOURS_24(24L)
}

enum class SyncMode {
    /** Additive only: download new/updated stickers, keep local files if removed remotely. */
    KEEP_LOCAL,
    /** Exact mirror: match current repository contents (add missing, remove remotely-deleted). */
    MIRROR
}

data class AppSettings(
    val sortOrder: SortOrder = SortOrder.NAME_ASC,
    val thumbSize: ThumbSize = ThumbSize.MEDIUM,
    val previewBg: PreviewBg = PreviewBg.CHECKER,
    val gridAnimateGif: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val wifiOnly: Boolean = false,
    val autoSyncInterval: AutoSyncInterval = AutoSyncInterval.OFF,
    val syncMode: SyncMode = SyncMode.KEEP_LOCAL,
    val mirrorDeleteUntracked: Boolean = false,
    val syncOnLaunch: Boolean = false,
    val autoCheckAppUpdate: Boolean = true,
    val recentSearches: List<String> = emptyList()
)

class SettingsStore(private val context: Context) {

    private val dataStore = context.settingsDataStore

    private object Keys {
        val SORT_ORDER = stringPreferencesKey("sort_order")
        val THUMB_SIZE = stringPreferencesKey("thumb_size")
        val PREVIEW_BG = stringPreferencesKey("preview_bg")
        val GRID_ANIMATE_GIF = booleanPreferencesKey("grid_animate_gif")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val AUTO_SYNC = stringPreferencesKey("auto_sync")
        val SYNC_MODE = stringPreferencesKey("sync_mode")
        val MIRROR_DELETE_UNTRACKED = booleanPreferencesKey("mirror_delete_untracked")
        val SYNC_ON_LAUNCH = booleanPreferencesKey("sync_on_launch")
        val AUTO_CHECK_APP_UPDATE = booleanPreferencesKey("auto_check_app_update")
        val RECENT_SEARCHES = stringPreferencesKey("recent_searches")
    }

    val settingsFlow: Flow<AppSettings> = dataStore.data.map { prefs ->
        AppSettings(
            sortOrder = prefs[Keys.SORT_ORDER]?.let { parseEnum(it, SortOrder.NAME_ASC) } ?: SortOrder.NAME_ASC,
            thumbSize = prefs[Keys.THUMB_SIZE]?.let { parseEnum(it, ThumbSize.MEDIUM) } ?: ThumbSize.MEDIUM,
            previewBg = prefs[Keys.PREVIEW_BG]?.let { parseEnum(it, PreviewBg.CHECKER) } ?: PreviewBg.CHECKER,
            gridAnimateGif = prefs[Keys.GRID_ANIMATE_GIF] ?: false,
            themeMode = prefs[Keys.THEME_MODE]?.let { parseEnum(it, ThemeMode.SYSTEM) } ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            autoSyncInterval = prefs[Keys.AUTO_SYNC]?.let { parseEnum(it, AutoSyncInterval.OFF) } ?: AutoSyncInterval.OFF,
            syncMode = prefs[Keys.SYNC_MODE]?.let { parseEnum(it, SyncMode.KEEP_LOCAL) } ?: SyncMode.KEEP_LOCAL,
            mirrorDeleteUntracked = prefs[Keys.MIRROR_DELETE_UNTRACKED] ?: false,
            syncOnLaunch = prefs[Keys.SYNC_ON_LAUNCH] ?: false,
            autoCheckAppUpdate = prefs[Keys.AUTO_CHECK_APP_UPDATE] ?: true,
            recentSearches = decodeRecentSearches(prefs[Keys.RECENT_SEARCHES])
        )
    }

    suspend fun setSortOrder(order: SortOrder) {
        dataStore.edit { it[Keys.SORT_ORDER] = order.name }
    }

    suspend fun setThumbSize(size: ThumbSize) {
        dataStore.edit { it[Keys.THUMB_SIZE] = size.name }
    }

    suspend fun setPreviewBg(bg: PreviewBg) {
        dataStore.edit { it[Keys.PREVIEW_BG] = bg.name }
    }

    suspend fun setGridAnimateGif(enabled: Boolean) {
        dataStore.edit { it[Keys.GRID_ANIMATE_GIF] = enabled }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setWifiOnly(enabled: Boolean) {
        dataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun setAutoSyncInterval(interval: AutoSyncInterval) {
        dataStore.edit { it[Keys.AUTO_SYNC] = interval.name }
    }

    suspend fun setSyncMode(mode: SyncMode) {
        dataStore.edit { it[Keys.SYNC_MODE] = mode.name }
    }

    suspend fun setMirrorDeleteUntracked(enabled: Boolean) {
        dataStore.edit { it[Keys.MIRROR_DELETE_UNTRACKED] = enabled }
    }

    suspend fun setSyncOnLaunch(enabled: Boolean) {
        dataStore.edit { it[Keys.SYNC_ON_LAUNCH] = enabled }
    }

    suspend fun setAutoCheckAppUpdate(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_CHECK_APP_UPDATE] = enabled }
    }

    suspend fun addRecentSearch(query: String) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return
        dataStore.edit { prefs ->
            val current = decodeRecentSearches(prefs[Keys.RECENT_SEARCHES]).toMutableList()
            current.removeAll { it.equals(trimmed, ignoreCase = true) }
            current.add(0, trimmed)
            val capped = current.take(MAX_RECENT_SEARCHES)
            prefs[Keys.RECENT_SEARCHES] = Json.encodeToString(capped)
        }
    }

    suspend fun removeRecentSearch(query: String) {
        dataStore.edit { prefs ->
            val current = decodeRecentSearches(prefs[Keys.RECENT_SEARCHES]).toMutableList()
            current.removeAll { it == query }
            prefs[Keys.RECENT_SEARCHES] = Json.encodeToString(current)
        }
    }

    suspend fun clearRecentSearches() {
        dataStore.edit { prefs ->
            prefs.remove(Keys.RECENT_SEARCHES)
        }
    }

    private fun decodeRecentSearches(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { Json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
    }

    private inline fun <reified T : Enum<T>> parseEnum(value: String, fallback: T): T =
        runCatching { enumValueOf<T>(value) }.getOrDefault(fallback)

    companion object {
        private const val MAX_RECENT_SEARCHES = 10
    }
}
