package app.stickerhub.data.repository

import android.net.Uri
import androidx.sqlite.db.SimpleSQLiteQuery
import app.stickerhub.data.db.AppDatabase
import app.stickerhub.data.db.FolderEntity
import app.stickerhub.data.db.FolderWithPreview
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.data.db.RepoEntity
import app.stickerhub.data.db.SyncRecordEntity
import app.stickerhub.data.saf.MediaScanner
import app.stickerhub.data.saf.RootFolderStore
import app.stickerhub.data.saf.SafFileSystem
import app.stickerhub.data.saf.ScanProgress
import app.stickerhub.data.settings.SortOrder
import app.stickerhub.domain.MediaKind
import app.stickerhub.domain.NaturalSort
import app.stickerhub.domain.SearchNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

data class FolderContents(
    val currentFolder: FolderEntity?,
    val subfolders: List<FolderWithPreview>,
    val files: List<MediaFileEntity>,
    val rootTreeUri: Uri?
)

data class SearchResultData(
    val folders: List<FolderEntity>,
    val files: List<MediaFileEntity>,
    val isTruncated: Boolean
)

data class MediaFileDetailInfo(
    val file: MediaFileEntity,
    val repo: RepoEntity?,
    val syncRecord: SyncRecordEntity?
)

class StickerRepository(
    private val database: AppDatabase,
    private val saf: SafFileSystem,
    private val rootFolderStore: RootFolderStore,
    private val mediaScanner: MediaScanner
) {
    private val folderDao = database.folderDao()
    private val mediaDao = database.mediaFileDao()
    private val repoDao = database.repoDao()
    private val syncRecordDao = database.syncRecordDao()

    val scanProgress: StateFlow<ScanProgress> = mediaScanner.progress

    fun observeRootTreeUri(): Flow<Uri?> = rootFolderStore.rootFolderFlow.map { it?.treeUri }

    suspend fun getRootTreeUri(): Uri? = rootFolderStore.getTreeUri()

    fun buildDocumentUri(treeUri: Uri, docId: String): Uri = saf.buildDocumentUri(treeUri, docId)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeFolder(folderId: Long?, sortOrder: SortOrder): Flow<FolderContents> {
        val folderFlow: Flow<FolderEntity?> = if (folderId == null || folderId <= 0L) {
            folderDao.observeRoot()
        } else {
            folderDao.observeById(folderId)
        }

        return combine(folderFlow, observeRootTreeUri()) { folder, treeUri ->
            folder to treeUri
        }.flatMapLatest { (folder, treeUri) ->
            if (folder == null) {
                flowOf(FolderContents(null, emptyList(), emptyList(), treeUri))
            } else {
                combine(
                    folderDao.observeChildrenWithPreview(folder.id),
                    mediaDao.observeByFolder(folder.id)
                ) { subfolders, files ->
                    val sortedFolders = sortFolders(subfolders, sortOrder)
                    val sortedFiles = sortFiles(files, sortOrder)
                    FolderContents(
                        currentFolder = folder,
                        subfolders = sortedFolders,
                        files = sortedFiles,
                        rootTreeUri = treeUri
                    )
                }
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observeBreadcrumb(folderId: Long?): Flow<List<FolderEntity>> {
        if (folderId == null || folderId <= 0L) {
            return folderDao.observeRoot().map { root -> listOfNotNull(root) }
        }
        return folderDao.observeById(folderId).flatMapLatest { target ->
            flow {
                if (target == null) {
                    emit(emptyList())
                    return@flow
                }
                val chain = ArrayList<FolderEntity>()
                var cur: FolderEntity? = target
                val visited = HashSet<Long>()
                while (cur != null && visited.add(cur.id)) {
                    chain.add(cur)
                    val pid = cur.parentId
                    cur = if (pid != null) folderDao.getById(pid) else null
                }
                chain.reverse()
                emit(chain)
            }
        }
    }

    fun search(
        query: String,
        scopeFolderRelPath: String?,
        kind: MediaKind?,
        favoritesOnly: Boolean = false
    ): Flow<SearchResultData> {
        val tokens = SearchNormalizer.tokenize(query)
        val hasFilter = kind != null || favoritesOnly
        if (tokens.isEmpty() && !hasFilter) {
            return flowOf(SearchResultData(emptyList(), emptyList(), isTruncated = false))
        }
        val normQuery = SearchNormalizer.normalize(query)

        val foldersFlow: Flow<List<FolderEntity>> = if (tokens.isNotEmpty() && !favoritesOnly && kind == null) {
            val folderSql = buildSearchQuery(
                table = "folder",
                tokens = tokens,
                scopeRelPath = scopeFolderRelPath,
                kind = null,
                favoritesOnly = false,
                excludeRoot = true
            )
            folderDao.searchFolders(folderSql)
        } else {
            flowOf(emptyList())
        }

        val fileSql = buildSearchQuery(
            table = "media_file",
            tokens = tokens,
            scopeRelPath = scopeFolderRelPath,
            kind = kind,
            favoritesOnly = favoritesOnly,
            excludeRoot = false
        )

        return combine(
            foldersFlow,
            mediaDao.searchFiles(fileSql)
        ) { rawFolders, rawFiles ->
            val truncated = rawFiles.size > SEARCH_LIMIT || rawFolders.size > SEARCH_LIMIT
            val folders = rawFolders
                .take(SEARCH_LIMIT)
                .sortedWith(
                    compareByDescending<FolderEntity> { normQuery.isNotEmpty() && it.nameNorm.startsWith(normQuery) }
                        .thenComparator { a, b -> NaturalSort.compare(a.name, b.name) }
                )
            val files = rawFiles
                .take(SEARCH_LIMIT)
                .sortedWith(
                    compareByDescending<MediaFileEntity> { normQuery.isNotEmpty() && it.nameNorm.startsWith(normQuery) }
                        .thenComparator { a, b -> NaturalSort.compare(a.name, b.name) }
                )
            SearchResultData(folders = folders, files = files, isTruncated = truncated)
        }
    }

    suspend fun toggleFavorite(fileId: Long) = withContext(Dispatchers.IO) {
        mediaDao.toggleFavorite(fileId)
    }

    suspend fun getFolderFilesSorted(folderId: Long, sortOrder: SortOrder): List<MediaFileEntity> =
        withContext(Dispatchers.IO) {
            val targetId = if (folderId <= 0L) {
                folderDao.getRoot()?.id ?: return@withContext emptyList()
            } else {
                folderId
            }
            sortFiles(mediaDao.getByFolder(targetId), sortOrder)
        }

    suspend fun searchFilesOnce(
        query: String,
        scopeFolderRelPath: String?,
        kind: MediaKind?,
        favoritesOnly: Boolean = false
    ): List<MediaFileEntity> = withContext(Dispatchers.IO) {
        val tokens = SearchNormalizer.tokenize(query)
        if (tokens.isEmpty() && kind == null && !favoritesOnly) return@withContext emptyList()
        val normQuery = SearchNormalizer.normalize(query)
        val sql = buildSearchQuery(
            table = "media_file",
            tokens = tokens,
            scopeRelPath = scopeFolderRelPath,
            kind = kind,
            favoritesOnly = favoritesOnly,
            excludeRoot = false
        )
        mediaDao.searchFilesOnce(sql)
            .take(SEARCH_LIMIT)
            .sortedWith(
                compareByDescending<MediaFileEntity> { normQuery.isNotEmpty() && it.nameNorm.startsWith(normQuery) }
                    .thenComparator { a, b -> NaturalSort.compare(a.name, b.name) }
            )
    }

    suspend fun getFolderById(folderId: Long): FolderEntity? = withContext(Dispatchers.IO) {
        folderDao.getById(folderId)
    }

    suspend fun getFileDetailInfo(file: MediaFileEntity): MediaFileDetailInfo = withContext(Dispatchers.IO) {
        val syncRecord = syncRecordDao.findByLocalRelPath(file.relPath)
        val repo = syncRecord?.let { repoDao.getById(it.repoId) }
            ?: folderDao.getById(file.folderId)?.repoId?.let { repoDao.getById(it) }
        MediaFileDetailInfo(file = file, repo = repo, syncRecord = syncRecord)
    }

    suspend fun deleteFiles(fileIds: Collection<Long>): Int = withContext(Dispatchers.IO) {
        if (fileIds.isEmpty()) return@withContext 0
        val treeUri = rootFolderStore.getTreeUri() ?: return@withContext 0
        val files = mediaDao.getByIds(fileIds.toList())
        val now = System.currentTimeMillis()
        val deletedIds = ArrayList<Long>(files.size)
        val deletedRelPaths = ArrayList<String>(files.size)

        for (file in files) {
            val uri = saf.buildDocumentUri(treeUri, file.docId)
            val removed = saf.delete(uri) || !saf.exists(uri)
            if (removed) {
                deletedIds.add(file.id)
                deletedRelPaths.add(file.relPath)
            }
        }

        if (deletedIds.isNotEmpty()) {
            deletedIds.chunked(500).forEach { mediaDao.deleteByIds(it) }
            deletedRelPaths.chunked(500).forEach {
                syncRecordDao.markUserDeletedByLocalRelPaths(it, now)
            }
        }
        deletedIds.size
    }

    suspend fun countFilesInFolderRecursive(folderRelPath: String): Int = withContext(Dispatchers.IO) {
        mediaDao.countUnderRelPath(folderRelPath)
    }

    suspend fun isRepoRootFolder(folder: FolderEntity): Boolean = withContext(Dispatchers.IO) {
        val repoId = folder.repoId ?: return@withContext false
        val root = folderDao.getRoot() ?: return@withContext false
        folder.parentId == root.id && repoDao.getById(repoId) != null
    }

    suspend fun deleteFolder(folderId: Long, alsoRemoveRepo: Boolean): Boolean = withContext(Dispatchers.IO) {
        val treeUri = rootFolderStore.getTreeUri() ?: return@withContext false
        val folder = folderDao.getById(folderId) ?: return@withContext false
        if (folder.relPath.isEmpty()) return@withContext false // Never delete root itself

        val folderUri = saf.buildDocumentUri(treeUri, folder.docId)
        val deleted = saf.delete(folderUri) || !saf.exists(folderUri)
        if (!deleted) return@withContext false

        val now = System.currentTimeMillis()
        mediaDao.deleteUnderRelPath(folder.relPath)
        folderDao.deleteSubtreeByRelPath(folder.relPath)

        val repoId = folder.repoId
        if (alsoRemoveRepo && repoId != null) {
            syncRecordDao.deleteByRepo(repoId)
            repoDao.deleteById(repoId)
        } else {
            syncRecordDao.markUserDeletedByPrefix(folder.relPath, now)
        }
        true
    }

    suspend fun rescan(isRootFolderChange: Boolean = false): Boolean =
        mediaScanner.scan(isRootFolderChange = isRootFolderChange)

    suspend fun quickScanFolder(folderId: Long?): Boolean =
        mediaScanner.scanSingleFolder(folderId)

    private fun buildSearchQuery(
        table: String,
        tokens: List<String>,
        scopeRelPath: String?,
        kind: MediaKind?,
        favoritesOnly: Boolean,
        excludeRoot: Boolean
    ): SimpleSQLiteQuery {
        val whereClauses = ArrayList<String>()
        val args = ArrayList<Any>()

        if (excludeRoot) {
            whereClauses.add("relPath != ''")
        }

        if (!scopeRelPath.isNullOrEmpty()) {
            val escapedScope = SearchNormalizer.escapeLike(scopeRelPath)
            whereClauses.add("relPath LIKE ? ESCAPE '\\'")
            args.add("$escapedScope/%")
        }

        if (kind != null) {
            whereClauses.add("kind = ?")
            args.add(kind.name)
        }

        if (favoritesOnly) {
            whereClauses.add("isFavorite = 1")
        }

        for (token in tokens) {
            val escaped = SearchNormalizer.escapeLike(token)
            whereClauses.add("nameNorm LIKE ? ESCAPE '\\'")
            args.add("%$escaped%")
        }

        val wherePart = if (whereClauses.isEmpty()) "1 = 1" else whereClauses.joinToString(" AND ")
        val sql = "SELECT * FROM $table WHERE $wherePart LIMIT ${SEARCH_LIMIT + 1}"
        return SimpleSQLiteQuery(sql, args.toTypedArray())
    }

    private fun sortFolders(folders: List<FolderWithPreview>, sortOrder: SortOrder): List<FolderWithPreview> {
        return when (sortOrder) {
            SortOrder.NAME_ASC -> folders.sortedWith { a, b -> NaturalSort.compare(a.name, b.name) }
            SortOrder.NAME_DESC -> folders.sortedWith { a, b -> NaturalSort.compare(b.name, a.name) }
            SortOrder.DATE_DESC -> folders.sortedWith(
                compareByDescending<FolderWithPreview> { it.lastScanAt }
                    .thenComparator { a, b -> NaturalSort.compare(a.name, b.name) }
            )
            SortOrder.DATE_ASC -> folders.sortedWith(
                compareBy<FolderWithPreview> { it.lastScanAt }
                    .thenComparator { a, b -> NaturalSort.compare(a.name, b.name) }
            )
        }
    }

    private fun sortFiles(files: List<MediaFileEntity>, sortOrder: SortOrder): List<MediaFileEntity> {
        return when (sortOrder) {
            SortOrder.NAME_ASC -> files.sortedWith { a, b -> NaturalSort.compare(a.name, b.name) }
            SortOrder.NAME_DESC -> files.sortedWith { a, b -> NaturalSort.compare(b.name, a.name) }
            SortOrder.DATE_DESC -> files.sortedWith(
                compareByDescending<MediaFileEntity> { it.lastModified }
                    .thenComparator { a, b -> NaturalSort.compare(a.name, b.name) }
            )
            SortOrder.DATE_ASC -> files.sortedWith(
                compareBy<MediaFileEntity> { it.lastModified }
                    .thenComparator { a, b -> NaturalSort.compare(a.name, b.name) }
            )
        }
    }

    companion object {
        const val SEARCH_LIMIT = 2000
    }
}
