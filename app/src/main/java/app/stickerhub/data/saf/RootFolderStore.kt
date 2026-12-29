package app.stickerhub.data.saf

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

private val Context.rootFolderDataStore: DataStore<Preferences> by preferencesDataStore(name = "stickerhub_root_folder")

data class RootFolderInfo(
    val treeUri: Uri,
    val displayPath: String
)

sealed interface RootValidationResult {
    data class Valid(val info: RootFolderInfo) : RootValidationResult
    data object InvalidLocation : RootValidationResult
    data object NotWritable : RootValidationResult
    data object PermissionLost : RootValidationResult
}

class RootFolderStore(private val context: Context) {

    private val dataStore = context.rootFolderDataStore

    private object Keys {
        val TREE_URI = stringPreferencesKey("root_tree_uri")
        val DISPLAY_PATH = stringPreferencesKey("root_display_path")
    }

    val rootFolderFlow: Flow<RootFolderInfo?> = dataStore.data.map { prefs ->
        val rawUri = prefs[Keys.TREE_URI] ?: return@map null
        val display = prefs[Keys.DISPLAY_PATH] ?: formatDisplayPath(Uri.parse(rawUri))
        RootFolderInfo(Uri.parse(rawUri), display)
    }

    suspend fun getRootFolder(): RootFolderInfo? = rootFolderFlow.first()

    suspend fun getTreeUri(): Uri? = getRootFolder()?.treeUri

    suspend fun isCurrentRootValid(): Boolean {
        val info = getRootFolder() ?: return false
        return validate(info.treeUri, requirePersisted = true) is RootValidationResult.Valid
    }

    suspend fun selectAndSaveRoot(newTreeUri: Uri): RootValidationResult = withContext(Dispatchers.IO) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        try {
            context.contentResolver.takePersistableUriPermission(newTreeUri, flags)
        } catch (_: SecurityException) {
            return@withContext RootValidationResult.PermissionLost
        }

        val validation = validate(newTreeUri, requirePersisted = true)
        if (validation !is RootValidationResult.Valid) {
            // Release newly granted permission if folder is rejected
            runCatching { context.contentResolver.releasePersistableUriPermission(newTreeUri, flags) }
            return@withContext validation
        }

        val previousUri = getTreeUri()
        dataStore.edit { prefs ->
            prefs[Keys.TREE_URI] = newTreeUri.toString()
            prefs[Keys.DISPLAY_PATH] = validation.info.displayPath
        }

        if (previousUri != null && previousUri != newTreeUri) {
            runCatching {
                context.contentResolver.releasePersistableUriPermission(previousUri, flags)
            }
        }

        validation
    }

    suspend fun validate(treeUri: Uri, requirePersisted: Boolean = true): RootValidationResult =
        withContext(Dispatchers.IO) {
            if (requirePersisted) {
                val hasPerm = context.contentResolver.persistedUriPermissions.any { perm ->
                    perm.uri == treeUri && perm.isReadPermission && perm.isWritePermission
                }
                if (!hasPerm) return@withContext RootValidationResult.PermissionLost
            }

            val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
                ?: return@withContext RootValidationResult.InvalidLocation

            if (isForbiddenRootDocId(treeUri, treeDocId)) {
                return@withContext RootValidationResult.InvalidLocation
            }

            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE,
                DocumentsContract.Document.COLUMN_FLAGS
            )

            try {
                context.contentResolver.query(docUri, projection, null, null, null)?.use { cursor ->
                    if (!cursor.moveToFirst()) return@withContext RootValidationResult.PermissionLost
                    val mime = cursor.getString(2) ?: ""
                    val flags = cursor.getInt(3)
                    if (mime != DocumentsContract.Document.MIME_TYPE_DIR) {
                        return@withContext RootValidationResult.NotWritable
                    }
                    val supportsCreate = (flags and DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE) != 0
                    if (!supportsCreate) {
                        return@withContext RootValidationResult.NotWritable
                    }
                    val displayName = cursor.getString(1)
                    val displayPath = formatDisplayPath(treeUri, displayName)
                    RootValidationResult.Valid(RootFolderInfo(treeUri, displayPath))
                } ?: RootValidationResult.PermissionLost
            } catch (_: SecurityException) {
                RootValidationResult.PermissionLost
            } catch (_: Throwable) {
                RootValidationResult.NotWritable
            }
        }

    private fun isForbiddenRootDocId(treeUri: Uri, treeDocId: String): Boolean {
        val authority = treeUri.authority ?: ""
        val normalized = treeDocId.trim().trimEnd('/')

        // Downloads provider root
        if (authority == "com.android.providers.downloads.documents" &&
            (normalized.equals("downloads", ignoreCase = true) ||
                normalized.equals("msd", ignoreCase = true) ||
                normalized.isEmpty())
        ) {
            return true
        }

        // External storage root, Download root, Android/data, Android/obb
        if (authority == "com.android.externalstorage.documents") {
            val colonIdx = normalized.indexOf(':')
            if (colonIdx < 0) return true
            val relative = normalized.substring(colonIdx + 1).trim('/')
            if (relative.isEmpty()) return true // e.g. "primary:" or "SDCARD:"
            val lower = relative.lowercase()
            if (lower == "download" || lower == "downloads") return true
            if (lower == "android/data" || lower.startsWith("android/data/")) return true
            if (lower == "android/obb" || lower.startsWith("android/obb/")) return true
        }

        return false
    }

    private fun formatDisplayPath(treeUri: Uri, fallbackName: String? = null): String {
        val docId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }.getOrNull()
        if (!docId.isNullOrBlank()) {
            val colon = docId.indexOf(':')
            if (colon >= 0 && colon + 1 < docId.length) {
                val rel = docId.substring(colon + 1)
                if (rel.isNotBlank()) return rel
            }
        }
        return fallbackName ?: treeUri.lastPathSegment ?: treeUri.toString()
    }

    companion object {
        fun initialPicturesUri(): Uri {
            return Uri.parse("content://com.android.externalstorage.documents/document/primary%3APictures")
        }
    }
}
