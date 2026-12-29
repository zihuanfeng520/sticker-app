package app.stickerhub.data.saf

import android.net.Uri
import app.stickerhub.data.db.AppDatabase
import app.stickerhub.data.db.FolderEntity
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.data.db.SyncRecordState
import app.stickerhub.domain.MediaTypes
import app.stickerhub.domain.SearchNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.ArrayDeque
import java.util.Locale

data class ScanProgress(
    val isScanning: Boolean = false,
    val scannedFiles: Int = 0,
    val scannedFolders: Int = 0
)

class MediaScanner(
    private val database: AppDatabase,
    private val saf: SafFileSystem,
    private val rootFolderStore: RootFolderStore
) {
    private val scanMutex = Mutex()
    private val _progress = MutableStateFlow(ScanProgress())
    val progress: StateFlow<ScanProgress> = _progress.asStateFlow()

    /**
     * Performs a BFS recursive scan of the root folder.
     * - If a directory fails to enumerate, its existing indexed descendants are NEVER removed.
     * - If [isRootFolderChange] is true (user picked a different root folder), existing folder/media
     *   rows are cleared and sync_record entries not found under the new root are reset to PENDING
     *   rather than USER_DELETED (Spec Section 6.1).
     */
    suspend fun scan(isRootFolderChange: Boolean = false): Boolean {
        if (!scanMutex.tryLock()) return false
        return try {
            withContext(Dispatchers.IO) {
                val rootInfo = rootFolderStore.getRootFolder() ?: return@withContext false
                val treeUri = rootInfo.treeUri
                if (rootFolderStore.validate(treeUri, requirePersisted = true) !is RootValidationResult.Valid) {
                    return@withContext false
                }

                _progress.value = ScanProgress(isScanning = true, scannedFiles = 0, scannedFolders = 0)
                saf.clearDirCache()

                val folderDao = database.folderDao()
                val mediaDao = database.mediaFileDao()
                val repoDao = database.repoDao()
                val syncRecordDao = database.syncRecordDao()

                if (isRootFolderChange) {
                    mediaDao.deleteAll()
                    folderDao.deleteAll()
                }

                val now = System.currentTimeMillis()
                val reposByFolderLower = repoDao.getAll()
                    .associateBy { it.folderName.lowercase(Locale.ROOT) }

                val existingFoldersByRelPath = folderDao.getAll().associateBy { it.relPath }.toMutableMap()

                val rootDocId = saf.getRootDocId(treeUri)
                val existingRoot = existingFoldersByRelPath[""]
                val rootId = if (existingRoot != null) {
                    folderDao.update(existingRoot.copy(docId = rootDocId, lastScanAt = now))
                    existingRoot.id
                } else {
                    val inserted = FolderEntity(
                        parentId = null,
                        docId = rootDocId,
                        name = "",
                        nameNorm = "",
                        relPath = "",
                        repoId = null,
                        lastScanAt = now
                    )
                    val id = folderDao.insert(inserted)
                    existingFoldersByRelPath[""] = inserted.copy(id = id)
                    id
                }

                data class QueueItem(
                    val folderId: Long,
                    val docId: String,
                    val relPath: String,
                    val repoId: Long?
                )

                val queue = ArrayDeque<QueueItem>()
                queue.add(QueueItem(rootId, rootDocId, "", null))

                val enumeratedFolderRelPaths = HashSet<String>()
                val failedFolderRelPaths = HashSet<String>()
                var scannedFilesCount = 0
                var scannedFoldersCount = 0

                while (queue.isNotEmpty()) {
                    val current = queue.removeFirst()
                    val children = saf.listChildren(treeUri, current.docId)
                    if (children == null) {
                        failedFolderRelPaths.add(current.relPath)
                        continue
                    }

                    enumeratedFolderRelPaths.add(current.relPath)
                    scannedFoldersCount++

                    val discoveredSubfolderRelPaths = HashSet<String>()
                    val discoveredFileRelPaths = HashSet<String>()
                    val filesToUpsert = ArrayList<MediaFileEntity>()

                    val existingFilesMap = mediaDao.getByFolder(current.folderId)
                        .associateBy { it.relPath }

                    for (entry in children) {
                        val childRelPath = if (current.relPath.isEmpty()) {
                            entry.name
                        } else {
                            "${current.relPath}/${entry.name}"
                        }

                        if (entry.isDirectory) {
                            discoveredSubfolderRelPaths.add(childRelPath)
                            val assignedRepoId = current.repoId
                                ?: if (current.relPath.isEmpty()) {
                                    reposByFolderLower[entry.name.lowercase(Locale.ROOT)]?.id
                                } else {
                                    null
                                }
                            val nameNorm = SearchNormalizer.normalize(entry.name)
                            val existingSub = existingFoldersByRelPath[childRelPath]
                            val subId = if (existingSub != null) {
                                if (existingSub.docId != entry.docId ||
                                    existingSub.parentId != current.folderId ||
                                    existingSub.name != entry.name ||
                                    existingSub.repoId != assignedRepoId
                                ) {
                                    folderDao.update(
                                        existingSub.copy(
                                            parentId = current.folderId,
                                            docId = entry.docId,
                                            name = entry.name,
                                            nameNorm = nameNorm,
                                            repoId = assignedRepoId,
                                            lastScanAt = now
                                        )
                                    )
                                }
                                existingSub.id
                            } else {
                                val entity = FolderEntity(
                                    parentId = current.folderId,
                                    docId = entry.docId,
                                    name = entry.name,
                                    nameNorm = nameNorm,
                                    relPath = childRelPath,
                                    repoId = assignedRepoId,
                                    lastScanAt = now
                                )
                                val newId = folderDao.insert(entity)
                                existingFoldersByRelPath[childRelPath] = entity.copy(id = newId)
                                newId
                            }

                            queue.add(QueueItem(subId, entry.docId, childRelPath, assignedRepoId))
                        } else {
                            val typeInfo = MediaTypes.fromFileName(entry.name) ?: continue
                            discoveredFileRelPaths.add(childRelPath)
                            scannedFilesCount++
                            val existingFile = existingFilesMap[childRelPath]
                            val entity = MediaFileEntity(
                                id = existingFile?.id ?: 0L,
                                folderId = current.folderId,
                                docId = entry.docId,
                                name = entry.name,
                                nameNorm = SearchNormalizer.normalize(entry.name),
                                relPath = childRelPath,
                                kind = typeInfo.kind.name,
                                mime = typeInfo.mime,
                                sizeBytes = entry.sizeBytes,
                                lastModified = entry.lastModified,
                                indexedAt = now,
                                isFavorite = existingFile?.isFavorite ?: false
                            )
                            filesToUpsert.add(entity)
                        }
                    }

                    if (filesToUpsert.isNotEmpty()) {
                        mediaDao.upsertAll(filesToUpsert)
                    }

                    // Remove files no longer in this successfully-enumerated folder
                    val staleFileIds = existingFilesMap.values
                        .filter { it.relPath !in discoveredFileRelPaths }
                        .map { it.id }
                    if (staleFileIds.isNotEmpty()) {
                        staleFileIds.chunked(500).forEach { mediaDao.deleteByIds(it) }
                    }

                    // Remove subfolders no longer in this successfully-enumerated folder
                    val existingSubfolders = folderDao.getChildren(current.folderId)
                    val staleSubfolders = existingSubfolders.filter { it.relPath !in discoveredSubfolderRelPaths }
                    for (staleFolder in staleSubfolders) {
                        folderDao.deleteSubtreeByRelPath(staleFolder.relPath)
                    }

                    if (scannedFilesCount % 25 == 0 || scannedFoldersCount % 5 == 0) {
                        _progress.value = ScanProgress(
                            isScanning = true,
                            scannedFiles = scannedFilesCount,
                            scannedFolders = scannedFoldersCount
                        )
                    }
                }

                // Reconcile sync_record with actual files on disk
                reconcileSyncRecords(
                    allPresentRelPaths = mediaDao.getAllRelPaths().toHashSet(),
                    enumeratedFolderRelPaths = enumeratedFolderRelPaths,
                    failedFolderRelPaths = failedFolderRelPaths,
                    isRootFolderChange = isRootFolderChange,
                    now = now
                )

                _progress.value = ScanProgress(
                    isScanning = false,
                    scannedFiles = scannedFilesCount,
                    scannedFolders = scannedFoldersCount
                )
                true
            }
        } finally {
            _progress.value = _progress.value.copy(isScanning = false)
            scanMutex.unlock()
        }
    }

    private suspend fun reconcileSyncRecords(
        allPresentRelPaths: Set<String>,
        enumeratedFolderRelPaths: Set<String>,
        failedFolderRelPaths: Set<String>,
        isRootFolderChange: Boolean,
        now: Long
    ) {
        val syncRecordDao = database.syncRecordDao()
        val syncedRecords = syncRecordDao.getAllSynced()
        if (syncedRecords.isEmpty()) return

        for (record in syncedRecords) {
            if (record.localRelPath in allPresentRelPaths) continue

            if (isRootFolderChange) {
                // Spec 6.1: Changing root folder resets missing synced files to PENDING
                syncRecordDao.upsert(
                    record.copy(
                        state = SyncRecordState.PENDING,
                        updatedAt = now
                    )
                )
                continue
            }

            // Spec 6.6: Only mark USER_DELETED if parent (or nearest ancestor) was successfully
            // enumerated and no ancestor failed enumeration.
            val parentPath = parentRelPathOf(record.localRelPath)
            val ancestorFailed = isUnderAnyFailedPath(record.localRelPath, failedFolderRelPaths)
            val parentOrAncestorEnumerated =
                parentPath in enumeratedFolderRelPaths ||
                    isAnyAncestorEnumeratedWithoutFailure(parentPath, enumeratedFolderRelPaths, failedFolderRelPaths)

            if (!ancestorFailed && parentOrAncestorEnumerated) {
                syncRecordDao.upsert(
                    record.copy(
                        state = SyncRecordState.USER_DELETED,
                        updatedAt = now
                    )
                )
            }
        }
    }

    private fun parentRelPathOf(relPath: String): String {
        val idx = relPath.lastIndexOf('/')
        return if (idx <= 0) "" else relPath.substring(0, idx)
    }

    private fun isUnderAnyFailedPath(relPath: String, failedPaths: Set<String>): Boolean {
        if ("" in failedPaths) return true
        var current = parentRelPathOf(relPath)
        while (true) {
            if (current in failedPaths) return true
            if (current.isEmpty()) break
            current = parentRelPathOf(current)
        }
        return false
    }

    private fun isAnyAncestorEnumeratedWithoutFailure(
        parentPath: String,
        enumeratedPaths: Set<String>,
        failedPaths: Set<String>
    ): Boolean {
        var current = parentPath
        while (true) {
            if (current in failedPaths) return false
            if (current in enumeratedPaths) return true
            if (current.isEmpty()) return false
            current = parentRelPathOf(current)
        }
    }
}
