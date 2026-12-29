package app.stickerhub.data.saf

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class SafEntry(
    val docId: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val lastModified: Long
) {
    val isDirectory: Boolean
        get() = mimeType == DocumentsContract.Document.MIME_TYPE_DIR
}

data class CreatedSafFile(
    val docId: String,
    val uri: Uri,
    val actualName: String
)

/**
 * Low-level SAF operations built strictly on DocumentsContract + ContentResolver.query.
 * Never uses DocumentFile.listFiles(). Includes directory docId cache and mutexes to avoid
 * duplicate folder creation during concurrent downloads.
 */
class SafFileSystem(private val context: Context) {

    private val resolver get() = context.contentResolver

    // Cache key: "$treeUri|$parentDocId|${childName.lowercase}" -> childDocId
    private val dirCache = ConcurrentHashMap<String, String>()
    private val dirCreateMutex = Mutex()

    fun clearDirCache() {
        dirCache.clear()
    }

    fun getRootDocId(treeUri: Uri): String = DocumentsContract.getTreeDocumentId(treeUri)

    fun buildDocumentUri(treeUri: Uri, docId: String): Uri =
        DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)

    /**
     * Lists direct children of [dirDocId]. Returns null if the provider fails or throws,
     * allowing callers to distinguish enumeration failure from an empty directory.
     */
    suspend fun listChildren(treeUri: Uri, dirDocId: String): List<SafEntry>? = withContext(Dispatchers.IO) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, dirDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
        try {
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val result = ArrayList<SafEntry>(cursor.count.coerceAtLeast(0))
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    val size = if (cursor.isNull(3)) 0L else cursor.getLong(3)
                    val modified = if (cursor.isNull(4)) 0L else cursor.getLong(4)
                    result.add(SafEntry(docId, name, mime, size, modified))
                }
                result
            }
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun findChild(treeUri: Uri, dirDocId: String, name: String): SafEntry? {
        val children = listChildren(treeUri, dirDocId) ?: return null
        return children.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    suspend fun ensureDir(treeUri: Uri, parentDocId: String, name: String): String = withContext(Dispatchers.IO) {
        val cacheKey = dirCacheKey(treeUri, parentDocId, name)
        dirCache[cacheKey]?.let { cached ->
            if (exists(buildDocumentUri(treeUri, cached))) {
                return@withContext cached
            } else {
                dirCache.remove(cacheKey)
            }
        }

        dirCreateMutex.withLock {
            dirCache[cacheKey]?.let { cached ->
                if (exists(buildDocumentUri(treeUri, cached))) {
                    return@withLock cached
                } else {
                    dirCache.remove(cacheKey)
                }
            }

            val existing = findChild(treeUri, parentDocId, name)
            if (existing != null && existing.isDirectory) {
                dirCache[cacheKey] = existing.docId
                return@withLock existing.docId
            }

            val parentUri = buildDocumentUri(treeUri, parentDocId)
            val createdUri = DocumentsContract.createDocument(
                resolver,
                parentUri,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name
            ) ?: throw IOException("Failed to create SAF directory: $name")

            val createdDocId = DocumentsContract.getDocumentId(createdUri)
            dirCache[cacheKey] = createdDocId
            createdDocId
        }
    }

    suspend fun ensurePath(treeUri: Uri, parentDocId: String, segments: List<String>): String {
        var current = parentDocId
        for (segment in segments) {
            current = ensureDir(treeUri, current, segment)
        }
        return current
    }

    /**
     * Creates a document with exact [mime] so the provider does not append duplicate extensions.
     * Queries back the actual display name assigned by the provider in case of collision renaming.
     */
    suspend fun createFile(
        treeUri: Uri,
        dirDocId: String,
        name: String,
        mime: String
    ): CreatedSafFile = withContext(Dispatchers.IO) {
        val parentUri = buildDocumentUri(treeUri, dirDocId)
        val createdUri = DocumentsContract.createDocument(resolver, parentUri, mime, name)
            ?: throw IOException("Failed to create SAF file: $name")
        val docId = DocumentsContract.getDocumentId(createdUri)
        val actualName = queryDisplayName(createdUri) ?: name
        CreatedSafFile(docId = docId, uri = createdUri, actualName = actualName)
    }

    fun openInput(uri: Uri): InputStream? = resolver.openInputStream(uri)

    fun openOutput(uri: Uri, truncate: Boolean): OutputStream? {
        val mode = if (truncate) "wt" else "w"
        return try {
            resolver.openOutputStream(uri, mode)
        } catch (_: Throwable) {
            if (truncate) null else throw IOException("Cannot open output stream for $uri")
        }
    }

    suspend fun delete(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            val deleted = DocumentsContract.deleteDocument(resolver, uri)
            if (deleted) {
                // Invalidate dir cache conservatively
                val docId = runCatching { DocumentsContract.getDocumentId(uri) }.getOrNull()
                if (docId != null) {
                    dirCache.entries.removeIf { it.value == docId }
                }
            }
            deleted
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun exists(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        try {
            resolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null
            )?.use { it.moveToFirst() } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    fun queryMetadata(uri: Uri): Pair<Long, Long> {
        return try {
            resolver.query(
                uri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_SIZE,
                    DocumentsContract.Document.COLUMN_LAST_MODIFIED
                ),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val size = if (c.isNull(0)) 0L else c.getLong(0)
                    val modified = if (c.isNull(1)) System.currentTimeMillis() else c.getLong(1)
                    size to modified
                } else {
                    0L to System.currentTimeMillis()
                }
            } ?: (0L to System.currentTimeMillis())
        } catch (_: Throwable) {
            0L to System.currentTimeMillis()
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            resolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun dirCacheKey(treeUri: Uri, parentDocId: String, name: String): String =
        "$treeUri|$parentDocId|${name.lowercase(Locale.ROOT)}"
}
