package app.stickerhub.data.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import app.stickerhub.data.db.AppDatabase
import app.stickerhub.data.db.FolderEntity
import app.stickerhub.data.db.MediaFileEntity
import app.stickerhub.data.db.RepoEntity
import app.stickerhub.data.db.RepoSyncStatus
import app.stickerhub.data.db.SyncRecordEntity
import app.stickerhub.data.db.SyncRecordState
import app.stickerhub.data.github.CommitCheckResult
import app.stickerhub.data.github.CompareDiffResult
import app.stickerhub.data.github.GitHubClient
import app.stickerhub.data.github.GitHubCompareFile
import app.stickerhub.data.github.GitHubTreeEntry
import app.stickerhub.data.github.TokenCipher
import app.stickerhub.data.saf.RootFolderStore
import app.stickerhub.data.saf.RootValidationResult
import app.stickerhub.data.saf.SafFileSystem
import app.stickerhub.data.settings.SettingsStore
import app.stickerhub.data.settings.SyncMode
import app.stickerhub.domain.AppError
import app.stickerhub.domain.AppErrorException
import app.stickerhub.domain.FileNameSanitizer
import app.stickerhub.domain.MediaTypes
import app.stickerhub.domain.SearchNormalizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext

enum class SyncPhase {
    CHECKING,
    LISTING,
    DOWNLOADING,
    DONE
}

data class SyncProgressUpdate(
    val phase: SyncPhase,
    val completed: Int = 0,
    val total: Int = 0
)

data class SyncResult(
    val added: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
    val failed: Int = 0,
    val remoteRemoved: Int = 0,
    val upToDate: Boolean = false
)

class SyncEngine(
    private val context: Context,
    private val database: AppDatabase,
    private val rootFolderStore: RootFolderStore,
    private val saf: SafFileSystem,
    private val gitHubClient: GitHubClient,
    private val tokenCipher: TokenCipher,
    private val settingsStore: SettingsStore
) {
    private val dbWriteMutex = Mutex()

    suspend fun syncRepo(
        repoId: Long,
        onProgress: suspend (SyncProgressUpdate) -> Unit = {}
    ): SyncResult = withContext(Dispatchers.IO) {
        val repoDao = database.repoDao()
        val syncRecordDao = database.syncRecordDao()

        val repo = repoDao.getById(repoId) ?: throw AppErrorException(AppError.Unknown)

        // 1. Check root folder permission
        val rootInfo = rootFolderStore.getRootFolder()
            ?: throw AppErrorException(AppError.PermissionLost)
        val treeUri = rootInfo.treeUri
        if (rootFolderStore.validate(treeUri, requirePersisted = true) !is RootValidationResult.Valid) {
            throw AppErrorException(AppError.PermissionLost)
        }

        // 2. Check network & Wi-Fi preference
        val settings = settingsStore.settingsFlow.first()
        checkNetwork(wifiOnly = settings.wifiOnly)

        // 3. Decrypt token if present
        val token: String? = if (!repo.tokenEnc.isNullOrBlank()) {
            tokenCipher.decrypt(repo.tokenEnc) ?: throw AppErrorException(AppError.TokenMissing)
        } else {
            null
        }

        repoDao.updateSyncStatus(repoId, RepoSyncStatus.SYNCING, null, null)
        onProgress(SyncProgressUpdate(SyncPhase.CHECKING))

        val tempDir = File(context.cacheDir, "sync_tmp_$repoId").apply { mkdirs() }
        try {
            // 4. Resolve branch
            val branch = if (!repo.branch.isNullOrBlank()) {
                repo.branch
            } else {
                val meta = gitHubClient.getRepoMetadata(repo.owner, repo.repoName, token)
                meta.defaultBranch
            }

            // 5. Check latest commit SHA with ETag
            val syncMode = settings.syncMode
            val existingRecords = syncRecordDao.getByRepo(repoId)
            val hasUnfinished = when (syncMode) {
                SyncMode.KEEP_LOCAL -> existingRecords.any {
                    it.state == SyncRecordState.PENDING || it.state == SyncRecordState.FAILED
                }
                SyncMode.MIRROR -> existingRecords.any {
                    it.state == SyncRecordState.PENDING ||
                        it.state == SyncRecordState.FAILED ||
                        it.state == SyncRecordState.REMOTE_REMOVED ||
                        it.state == SyncRecordState.USER_DELETED
                }
            }

            val commitCheck = gitHubClient.getLatestCommitSha(
                owner = repo.owner,
                repo = repo.repoName,
                branch = branch,
                token = token,
                etag = if (hasUnfinished) null else repo.commitEtag
            )

            val now = System.currentTimeMillis()
            if (commitCheck is CommitCheckResult.NotModified && !hasUnfinished) {
                if (syncMode == SyncMode.MIRROR && settings.mirrorDeleteUntracked) {
                    val rootFolder = ensureRootFolderEntity(treeUri, now)
                    val existingRepoFolder = database.folderDao().getByRelPath(repo.folderName)
                    if (existingRepoFolder != null) {
                        deleteUntrackedFilesInRepoFolder(treeUri, repoId, repo.folderName, existingRepoFolder.docId)
                    }
                }
                repoDao.updateSyncResult(
                    repoId = repoId,
                    commitSha = repo.lastCommitSha,
                    etag = repo.commitEtag,
                    syncAt = now,
                    status = RepoSyncStatus.OK,
                    errorCode = null,
                    errorMeta = null,
                    added = 0,
                    updated = 0,
                    skipped = existingRecords.count { it.state == SyncRecordState.SYNCED },
                    failed = 0
                )
                onProgress(SyncProgressUpdate(SyncPhase.DONE))
                return@withContext SyncResult(
                    skipped = existingRecords.count { it.state == SyncRecordState.SYNCED },
                    upToDate = true
                )
            }

            val headCommit = commitCheck as CommitCheckResult.HeadCommit
            if (headCommit.sha == repo.lastCommitSha && !hasUnfinished) {
                if (syncMode == SyncMode.MIRROR && settings.mirrorDeleteUntracked) {
                    val existingRepoFolder = database.folderDao().getByRelPath(repo.folderName)
                    if (existingRepoFolder != null) {
                        deleteUntrackedFilesInRepoFolder(treeUri, repoId, repo.folderName, existingRepoFolder.docId)
                    }
                }
                repoDao.updateSyncResult(
                    repoId = repoId,
                    commitSha = headCommit.sha,
                    etag = headCommit.etag ?: repo.commitEtag,
                    syncAt = now,
                    status = RepoSyncStatus.OK,
                    errorCode = null,
                    errorMeta = null,
                    added = 0,
                    updated = 0,
                    skipped = existingRecords.count { it.state == SyncRecordState.SYNCED },
                    failed = 0
                )
                onProgress(SyncProgressUpdate(SyncPhase.DONE))
                return@withContext SyncResult(
                    skipped = existingRecords.count { it.state == SyncRecordState.SYNCED },
                    upToDate = true
                )
            }

            // 6. Compute diff: try fast Compare API first when a valid base commit exists,
            //    falling back automatically to full recursive tree when >300 files or force-pushed.
            onProgress(SyncProgressUpdate(SyncPhase.LISTING))
            val plan: SyncPlan = run {
                val baseSha = repo.lastCommitSha
                val incrementalResult = if (!baseSha.isNullOrBlank() && baseSha != headCommit.sha && !hasUnfinished) {
                    gitHubClient.compareCommits(repo.owner, repo.repoName, baseSha, headCommit.sha, token)
                } else {
                    CompareDiffResult.FallbackToFullTree
                }

                when (incrementalResult) {
                    is CompareDiffResult.Incremental -> {
                        buildIncrementalSyncPlan(repo, existingRecords, incrementalResult.files, syncMode, now)
                    }
                    CompareDiffResult.FallbackToFullTree -> {
                        val fullTree = gitHubClient.getFullTree(repo.owner, repo.repoName, headCommit.sha, token)
                        val mediaBlobs = fullTree.filter { entry ->
                            entry.type == "blob" &&
                                entry.mode != "120000" &&
                                MediaTypes.isSupported(entry.path)
                        }
                        buildSyncPlan(repo, existingRecords, mediaBlobs, syncMode, now)
                    }
                }
            }

            if (plan.recordsToUpsert.isNotEmpty()) {
                plan.recordsToUpsert.chunked(500).forEach { syncRecordDao.upsertAll(it) }
            }

            // Snapshot local donor files by blobSha BEFORE deleting removed files so renamed/moved
            // files can be copied locally with zero network traffic.
            val donorLocalPathsBySha: Map<String, List<String>> = existingRecords
                .filter {
                    it.blobSha.isNotBlank() &&
                        (it.state == SyncRecordState.SYNCED || it.state == SyncRecordState.REMOTE_REMOVED)
                }
                .groupBy({ it.blobSha }, { it.localRelPath })

            // Ensure root folder entity and repo root SAF folder exist
            val rootFolder = ensureRootFolderEntity(treeUri, now)
            val repoRootDocId = saf.ensureDir(treeUri, rootFolder.docId, repo.folderName)
            val repoRootFolder = ensureFolderChainInDb(
                treeUri = treeUri,
                rootFolder = rootFolder,
                repoId = repoId,
                segments = listOf(repo.folderName),
                lastDocId = repoRootDocId,
                now = now
            )

            // 8. Download (or locally reuse by blobSha) PENDING items with 4 concurrent workers
            val tasks = plan.downloadTasks
            val total = tasks.size
            onProgress(SyncProgressUpdate(SyncPhase.DOWNLOADING, completed = 0, total = total))

            val addedCount = AtomicInteger(0)
            val updatedCount = AtomicInteger(0)
            val failedCount = AtomicInteger(0)
            val doneCount = AtomicInteger(0)
            val abortFlag = AtomicBoolean(false)
            val fatalError = AtomicReference<AppError?>(null)
            val semaphore = Semaphore(CONCURRENT_DOWNLOADS)

            coroutineScope {
                val jobs = tasks.map { task ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            coroutineContext.ensureActive()
                            if (abortFlag.get()) return@withPermit

                            val outcome = downloadAndSaveSingle(
                                repo = repo,
                                treeUri = treeUri,
                                rootFolder = rootFolder,
                                repoRootFolder = repoRootFolder,
                                commitSha = headCommit.sha,
                                token = token,
                                wifiOnly = settings.wifiOnly,
                                donorLocalPathsBySha = donorLocalPathsBySha,
                                task = task,
                                tempDir = tempDir,
                                abortFlag = abortFlag
                            )
                            when (outcome) {
                                is SingleOutcome.Success -> {
                                    if (task.isUpdate) updatedCount.incrementAndGet() else addedCount.incrementAndGet()
                                }
                                is SingleOutcome.Fatal -> {
                                    fatalError.compareAndSet(null, outcome.error)
                                    abortFlag.set(true)
                                }
                                is SingleOutcome.Failed -> {
                                    failedCount.incrementAndGet()
                                }
                            }
                            val finished = doneCount.incrementAndGet()
                            onProgress(
                                SyncProgressUpdate(
                                    phase = SyncPhase.DOWNLOADING,
                                    completed = finished,
                                    total = total
                                )
                            )
                        }
                    }
                }
                jobs.awaitAll()
            }

            fatalError.get()?.let { fatal ->
                repoDao.updateSyncStatus(
                    repoId = repoId,
                    status = RepoSyncStatus.FAILED,
                    errorCode = fatal.code,
                    errorMeta = (fatal as? AppError.RateLimited)?.resetEpochSeconds
                )
                throw AppErrorException(fatal)
            }

            // Execute local deletions in MIRROR mode AFTER downloads/reuses succeed so renamed files
            // could reuse their donor before the old path is removed.
            if (plan.recordsToDeleteLocally.isNotEmpty()) {
                deleteRemovedFilesLocally(
                    treeUri = treeUri,
                    repoFolderName = repo.folderName,
                    recordsToDelete = plan.recordsToDeleteLocally
                )
            }

            val finalAdded = addedCount.get()
            val finalUpdated = updatedCount.get()
            val finalFailed = failedCount.get()
            val finalSkipped = plan.skippedCount
            val finalRemoteRemoved = plan.remoteRemovedCount

            // Optional strict mirror mode: remove untracked manually-placed files inside repo folder
            if (finalFailed == 0 && syncMode == SyncMode.MIRROR && settings.mirrorDeleteUntracked) {
                deleteUntrackedFilesInRepoFolder(treeUri, repoId, repo.folderName, repoRootFolder.docId)
            }

            // Spec 6.5.7: Only advance lastCommitSha when there are zero failed items
            val nextCommitSha = if (finalFailed == 0) headCommit.sha else repo.lastCommitSha
            val nextEtag = if (finalFailed == 0) headCommit.etag else null
            val finalStatus = if (finalFailed == 0) RepoSyncStatus.OK else RepoSyncStatus.FAILED

            repoDao.updateSyncResult(
                repoId = repoId,
                commitSha = nextCommitSha,
                etag = nextEtag,
                syncAt = System.currentTimeMillis(),
                status = finalStatus,
                errorCode = if (finalFailed > 0) AppError.Unknown.code else null,
                errorMeta = null,
                added = finalAdded,
                updated = finalUpdated,
                skipped = finalSkipped,
                failed = finalFailed
            )

            onProgress(SyncProgressUpdate(SyncPhase.DONE, completed = total, total = total))
            SyncResult(
                added = finalAdded,
                updated = finalUpdated,
                skipped = finalSkipped,
                failed = finalFailed,
                remoteRemoved = finalRemoteRemoved,
                upToDate = false
            )
        } catch (ce: CancellationException) {
            repoDao.updateSyncStatus(repoId, RepoSyncStatus.CANCELLED, AppError.Cancelled.code, null)
            throw ce
        } catch (ae: AppErrorException) {
            repoDao.updateSyncStatus(
                repoId = repoId,
                status = RepoSyncStatus.FAILED,
                errorCode = ae.appError.code,
                errorMeta = (ae.appError as? AppError.RateLimited)?.resetEpochSeconds
            )
            throw ae
        } catch (t: Throwable) {
            repoDao.updateSyncStatus(repoId, RepoSyncStatus.FAILED, AppError.Unknown.code, null)
            throw AppErrorException(AppError.Unknown, t)
        } finally {
            // Always clean up temp files (including on cancellation)
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private data class DownloadTask(
        val record: SyncRecordEntity,
        val isUpdate: Boolean
    )

    private data class SyncPlan(
        val recordsToUpsert: List<SyncRecordEntity>,
        val recordsToDeleteLocally: List<SyncRecordEntity>,
        val downloadTasks: List<DownloadTask>,
        val skippedCount: Int,
        val remoteRemovedCount: Int
    )

    private fun buildIncrementalSyncPlan(
        repo: RepoEntity,
        existingRecords: List<SyncRecordEntity>,
        compareFiles: List<GitHubCompareFile>,
        syncMode: SyncMode,
        now: Long
    ): SyncPlan {
        val existingByRemotePath = existingRecords.associateBy { it.remotePath }
        val remoteDirToLocalDir = HashMap<String, String>()
        val occupiedByLocalDir = HashMap<String, MutableSet<String>>()
        seedDirectoryMappings(repo, existingRecords, remoteDirToLocalDir, occupiedByLocalDir)

        val toUpsert = ArrayList<SyncRecordEntity>()
        val toDeleteLocally = ArrayList<SyncRecordEntity>()
        val downloadTasks = ArrayList<DownloadTask>()
        var remoteRemoved = 0
        val touchedRemotePaths = HashSet<String>()

        for (file in compareFiles) {
            val status = file.status.lowercase(Locale.ROOT)

            // Handle old path on rename or remove
            if (status == "removed" || status == "renamed") {
                val oldRemotePath = if (status == "renamed") file.previousFilename else file.filename
                if (!oldRemotePath.isNullOrBlank()) {
                    touchedRemotePaths.add(oldRemotePath)
                    val oldRec = existingByRemotePath[oldRemotePath]
                    if (oldRec != null) {
                        when (syncMode) {
                            SyncMode.KEEP_LOCAL -> {
                                if (oldRec.state == SyncRecordState.SYNCED) {
                                    toUpsert.add(
                                        oldRec.copy(
                                            state = SyncRecordState.REMOTE_REMOVED,
                                            updatedAt = now
                                        )
                                    )
                                    remoteRemoved++
                                }
                            }
                            SyncMode.MIRROR -> {
                                toDeleteLocally.add(oldRec)
                                remoteRemoved++
                            }
                        }
                    }
                }
            }

            // Handle added, modified, renamed (new path), copied, changed
            if (status != "removed" && MediaTypes.isSupported(file.filename)) {
                touchedRemotePaths.add(file.filename)
                val existing = existingByRemotePath[file.filename]
                when {
                    existing == null -> {
                        val localRelPath = computeStableLocalRelPath(
                            repoFolderName = repo.folderName,
                            remotePath = file.filename,
                            remoteDirToLocalDir = remoteDirToLocalDir,
                            occupiedByLocalDir = occupiedByLocalDir
                        )
                        val record = SyncRecordEntity(
                            repoId = repo.id,
                            remotePath = file.filename,
                            blobSha = file.sha,
                            remoteSize = 0L,
                            localRelPath = localRelPath,
                            state = SyncRecordState.PENDING,
                            failCount = 0,
                            lastError = null,
                            updatedAt = now
                        )
                        toUpsert.add(record)
                        downloadTasks.add(DownloadTask(record, isUpdate = false))
                    }
                    existing.state == SyncRecordState.USER_DELETED && syncMode == SyncMode.KEEP_LOCAL -> {
                        // Respect user deletion in KEEP_LOCAL mode
                    }
                    existing.state == SyncRecordState.SYNCED && file.sha.isNotBlank() && existing.blobSha == file.sha -> {
                        // Content identical
                    }
                    else -> {
                        val isUpdate = existing.state == SyncRecordState.SYNCED
                        val updated = existing.copy(
                            blobSha = file.sha.ifBlank { existing.blobSha },
                            remoteSize = 0L,
                            state = SyncRecordState.PENDING,
                            lastError = null,
                            updatedAt = now
                        )
                        toUpsert.add(updated)
                        downloadTasks.add(DownloadTask(updated, isUpdate = isUpdate))
                    }
                }
            }
        }

        val skippedCount = existingRecords.count {
            it.state == SyncRecordState.SYNCED && it.remotePath !in touchedRemotePaths
        }

        return SyncPlan(
            recordsToUpsert = toUpsert,
            recordsToDeleteLocally = toDeleteLocally,
            downloadTasks = downloadTasks,
            skippedCount = skippedCount,
            remoteRemovedCount = remoteRemoved
        )
    }

    private fun seedDirectoryMappings(
        repo: RepoEntity,
        existingRecords: List<SyncRecordEntity>,
        remoteDirToLocalDir: MutableMap<String, String>,
        occupiedByLocalDir: MutableMap<String, MutableSet<String>>
    ) {
        for (rec in existingRecords) {
            val localParent = parentOf(rec.localRelPath)
            val localName = nameOf(rec.localRelPath)
            occupiedByLocalDir.getOrPut(localParent) { HashSet() }.add(localName.lowercase(Locale.ROOT))

            val remoteDir = parentOf(rec.remotePath)
            if (remoteDir.isNotEmpty()) {
                val remoteDirSegments = remoteDir.split('/')
                val localDirWithoutRepo = localParent.removePrefix(repo.folderName).trimStart('/')
                val localDirSegments = if (localDirWithoutRepo.isEmpty()) emptyList() else localDirWithoutRepo.split('/')
                if (remoteDirSegments.size == localDirSegments.size) {
                    var rAcc = ""
                    var lAcc = repo.folderName
                    for (idx in remoteDirSegments.indices) {
                        rAcc = if (rAcc.isEmpty()) remoteDirSegments[idx] else "$rAcc/${remoteDirSegments[idx]}"
                        lAcc = "$lAcc/${localDirSegments[idx]}"
                        remoteDirToLocalDir.putIfAbsent(rAcc, lAcc)
                        occupiedByLocalDir.getOrPut(parentOf(lAcc)) { HashSet() }
                            .add(localDirSegments[idx].lowercase(Locale.ROOT))
                    }
                }
            }
        }
    }

    private fun buildSyncPlan(
        repo: RepoEntity,
        existingRecords: List<SyncRecordEntity>,
        mediaBlobs: List<GitHubTreeEntry>,
        syncMode: SyncMode,
        now: Long
    ): SyncPlan {
        val existingByRemotePath = existingRecords.associateBy { it.remotePath }
        val remotePathSet = mediaBlobs.map { it.path }.toHashSet()

        // Infer stable directory mappings from existing sync_record entries (Spec 6.3.8)
        val remoteDirToLocalDir = HashMap<String, String>()
        // Track case-insensitive names occupied inside each local directory
        val occupiedByLocalDir = HashMap<String, MutableSet<String>>()
        seedDirectoryMappings(repo, existingRecords, remoteDirToLocalDir, occupiedByLocalDir)

        val toUpsert = ArrayList<SyncRecordEntity>()
        val toDeleteLocally = ArrayList<SyncRecordEntity>()
        val downloadTasks = ArrayList<DownloadTask>()
        var skipped = 0
        var remoteRemoved = 0

        for (blob in mediaBlobs) {
            val existing = existingByRemotePath[blob.path]
            when {
                existing == null -> {
                    val localRelPath = computeStableLocalRelPath(
                        repoFolderName = repo.folderName,
                        remotePath = blob.path,
                        remoteDirToLocalDir = remoteDirToLocalDir,
                        occupiedByLocalDir = occupiedByLocalDir
                    )
                    val record = SyncRecordEntity(
                        repoId = repo.id,
                        remotePath = blob.path,
                        blobSha = blob.sha,
                        remoteSize = blob.size,
                        localRelPath = localRelPath,
                        state = SyncRecordState.PENDING,
                        failCount = 0,
                        lastError = null,
                        updatedAt = now
                    )
                    toUpsert.add(record)
                    downloadTasks.add(DownloadTask(record, isUpdate = false))
                }
                existing.state == SyncRecordState.USER_DELETED && syncMode == SyncMode.KEEP_LOCAL -> {
                    skipped++
                }
                existing.state == SyncRecordState.SYNCED && existing.blobSha == blob.sha -> {
                    skipped++
                }
                else -> {
                    val isUpdate = existing.state == SyncRecordState.SYNCED
                    val updated = existing.copy(
                        blobSha = blob.sha,
                        remoteSize = blob.size,
                        state = SyncRecordState.PENDING,
                        lastError = null,
                        updatedAt = now
                    )
                    toUpsert.add(updated)
                    downloadTasks.add(DownloadTask(updated, isUpdate = isUpdate))
                }
            }
        }

        // Handle items no longer present in the remote repository
        for (existing in existingRecords) {
            if (existing.remotePath !in remotePathSet) {
                when (syncMode) {
                    SyncMode.KEEP_LOCAL -> {
                        if (existing.state == SyncRecordState.SYNCED) {
                            toUpsert.add(
                                existing.copy(
                                    state = SyncRecordState.REMOTE_REMOVED,
                                    updatedAt = now
                                )
                            )
                            remoteRemoved++
                        }
                    }
                    SyncMode.MIRROR -> {
                        toDeleteLocally.add(existing)
                        remoteRemoved++
                    }
                }
            }
        }

        return SyncPlan(
            recordsToUpsert = toUpsert,
            recordsToDeleteLocally = toDeleteLocally,
            downloadTasks = downloadTasks,
            skippedCount = skipped,
            remoteRemovedCount = remoteRemoved
        )
    }

    private suspend fun deleteRemovedFilesLocally(
        treeUri: Uri,
        repoFolderName: String,
        recordsToDelete: List<SyncRecordEntity>
    ) {
        val mediaDao = database.mediaFileDao()
        val folderDao = database.folderDao()
        val syncRecordDao = database.syncRecordDao()
        val affectedParentRelPaths = HashSet<String>()

        for (record in recordsToDelete) {
            coroutineContext.ensureActive()
            val media = mediaDao.getByRelPath(record.localRelPath)
            if (media != null) {
                val uri = saf.buildDocumentUri(treeUri, media.docId)
                saf.delete(uri)
                mediaDao.deleteById(media.id)
                val parentRel = parentOf(record.localRelPath)
                if (parentRel.isNotEmpty() && parentRel != repoFolderName) {
                    affectedParentRelPaths.add(parentRel)
                }
            }
            syncRecordDao.deleteSingle(record.repoId, record.remotePath)
        }

        // Remove emptied subfolders beneath the repo folder (deepest first), never the repo root
        val orderedDirs = affectedParentRelPaths.sortedByDescending { it.count { ch -> ch == '/' } }
        for (relPath in orderedDirs) {
            var current = relPath
            while (current.isNotEmpty() && current != repoFolderName && current.startsWith("$repoFolderName/")) {
                val folder = folderDao.getByRelPath(current) ?: break
                val children = saf.listChildren(treeUri, folder.docId)
                if (children != null && children.isEmpty()) {
                    saf.delete(saf.buildDocumentUri(treeUri, folder.docId))
                    folderDao.deleteById(folder.id)
                    current = parentOf(current)
                } else {
                    break
                }
            }
        }
    }

    private fun computeStableLocalRelPath(
        repoFolderName: String,
        remotePath: String,
        remoteDirToLocalDir: MutableMap<String, String>,
        occupiedByLocalDir: MutableMap<String, MutableSet<String>>
    ): String {
        val segments = remotePath.split('/').filter { it.isNotEmpty() }
        val fileRaw = segments.last()
        val dirSegments = segments.dropLast(1)

        var currentRemoteDir = ""
        var currentLocalDir = repoFolderName
        for (rawDir in dirSegments) {
            currentRemoteDir = if (currentRemoteDir.isEmpty()) rawDir else "$currentRemoteDir/$rawDir"
            val mapped = remoteDirToLocalDir[currentRemoteDir]
            if (mapped != null) {
                currentLocalDir = mapped
            } else {
                val sanitizedDir = FileNameSanitizer.sanitizeSegment(rawDir)
                val occupied = occupiedByLocalDir.getOrPut(currentLocalDir) { HashSet() }
                val resolvedDir = FileNameSanitizer.resolveCollision(sanitizedDir, occupied)
                occupied.add(resolvedDir.lowercase(Locale.ROOT))
                currentLocalDir = "$currentLocalDir/$resolvedDir"
                remoteDirToLocalDir[currentRemoteDir] = currentLocalDir
            }
        }

        val sanitizedFile = FileNameSanitizer.sanitizeSegment(fileRaw)
        val occupiedFiles = occupiedByLocalDir.getOrPut(currentLocalDir) { HashSet() }
        val resolvedFile = FileNameSanitizer.resolveCollision(sanitizedFile, occupiedFiles)
        occupiedFiles.add(resolvedFile.lowercase(Locale.ROOT))
        return "$currentLocalDir/$resolvedFile"
    }

    private sealed interface SingleOutcome {
        data object Success : SingleOutcome
        data class Failed(val error: AppError) : SingleOutcome
        data class Fatal(val error: AppError) : SingleOutcome
    }

    private suspend fun deleteUntrackedFilesInRepoFolder(
        treeUri: Uri,
        repoId: Long,
        repoFolderName: String,
        repoRootDocId: String
    ) {
        val mediaDao = database.mediaFileDao()
        val folderDao = database.folderDao()
        val trackedLower = database.syncRecordDao().getByRepo(repoId)
            .filter { it.state == SyncRecordState.SYNCED }
            .map { it.localRelPath.lowercase(Locale.ROOT) }
            .toHashSet()

        val queue = ArrayDeque<Pair<String, String>>() // (docId, relPath)
        val visitedDirs = ArrayList<Pair<String, String>>()
        queue.add(repoRootDocId to repoFolderName)

        while (queue.isNotEmpty()) {
            coroutineContext.ensureActive()
            val (dirDocId, dirRelPath) = queue.removeFirst()
            val children = saf.listChildren(treeUri, dirDocId) ?: continue
            for (entry in children) {
                val childRelPath = "$dirRelPath/${entry.name}"
                if (entry.isDirectory) {
                    queue.add(entry.docId to childRelPath)
                    visitedDirs.add(entry.docId to childRelPath)
                } else {
                    if (childRelPath.lowercase(Locale.ROOT) !in trackedLower) {
                        saf.delete(saf.buildDocumentUri(treeUri, entry.docId))
                        mediaDao.getByRelPath(childRelPath)?.let { mediaDao.deleteById(it.id) }
                    }
                }
            }
        }

        // Clean emptied subfolders deepest-first (never deleting repo root)
        visitedDirs
            .sortedByDescending { (_, rel) -> rel.count { it == '/' } }
            .forEach { (dirDocId, dirRelPath) ->
                val children = saf.listChildren(treeUri, dirDocId)
                if (children != null && children.isEmpty()) {
                    saf.delete(saf.buildDocumentUri(treeUri, dirDocId))
                    folderDao.getByRelPath(dirRelPath)?.let { folderDao.deleteById(it.id) }
                }
            }
    }

    private suspend fun tryReuseLocalDonorByBlobSha(
        repo: RepoEntity,
        treeUri: Uri,
        rootFolder: FolderEntity,
        repoRootFolder: FolderEntity,
        task: DownloadTask,
        donorLocalPathsBySha: Map<String, List<String>>
    ): Boolean {
        val sha = task.record.blobSha
        if (sha.isBlank()) return false
        val candidates = donorLocalPathsBySha[sha] ?: return false
        val mediaDao = database.mediaFileDao()

        val relSegments = task.record.localRelPath.split('/').filter { it.isNotEmpty() }
        val dirSegments = relSegments.dropLast(1)
        val subDirSegments = dirSegments.drop(1)
        val fileName = relSegments.last()
        val typeInfo = MediaTypes.fromFileName(fileName) ?: return false

        for (donorRelPath in candidates) {
            val donorMedia = mediaDao.getByRelPath(donorRelPath) ?: continue
            val donorUri = saf.buildDocumentUri(treeUri, donorMedia.docId)
            if (!saf.exists(donorUri)) continue

            val now = System.currentTimeMillis()
            // Same path already present locally
            if (donorRelPath.equals(task.record.localRelPath, ignoreCase = true)) {
                dbWriteMutex.withLock {
                    database.syncRecordDao().upsert(
                        task.record.copy(
                            localRelPath = donorMedia.relPath,
                            state = SyncRecordState.SYNCED,
                            failCount = 0,
                            lastError = null,
                            updatedAt = now
                        )
                    )
                }
                return true
            }

            // Copy locally from donor SAF file to new SAF destination (0 bytes network traffic)
            var createdPartialUri: Uri? = null
            try {
                val targetDirDocId = if (subDirSegments.isEmpty()) {
                    repoRootFolder.docId
                } else {
                    saf.ensurePath(treeUri, repoRootFolder.docId, subDirSegments)
                }

                val existingSafFile = saf.findChild(treeUri, targetDirDocId, fileName)
                val finalDocId: String
                val finalName: String
                val finalUri: Uri

                val input = saf.openInput(donorUri) ?: continue
                input.use { ins ->
                    if (existingSafFile != null && !existingSafFile.isDirectory) {
                        val existingUri = saf.buildDocumentUri(treeUri, existingSafFile.docId)
                        val out = saf.openOutput(existingUri, truncate = true)
                        if (out != null) {
                            out.use { o -> ins.copyTo(o, 16 * 1024); o.flush() }
                            finalDocId = existingSafFile.docId
                            finalName = existingSafFile.name
                            finalUri = existingUri
                        } else {
                            saf.delete(existingUri)
                            val created = saf.createFile(treeUri, targetDirDocId, fileName, typeInfo.mime)
                            createdPartialUri = created.uri
                            val outNew = saf.openOutput(created.uri, truncate = false) ?: return false
                            outNew.use { o -> ins.copyTo(o, 16 * 1024); o.flush() }
                            createdPartialUri = null
                            finalDocId = created.docId
                            finalName = created.actualName
                            finalUri = created.uri
                        }
                    } else {
                        val created = saf.createFile(treeUri, targetDirDocId, fileName, typeInfo.mime)
                        createdPartialUri = created.uri
                        val outNew = saf.openOutput(created.uri, truncate = false) ?: return false
                        outNew.use { o -> ins.copyTo(o, 16 * 1024); o.flush() }
                        createdPartialUri = null
                        finalDocId = created.docId
                        finalName = created.actualName
                        finalUri = created.uri
                    }
                }

                val actualRelPath = if (dirSegments.isEmpty()) {
                    finalName
                } else {
                    "${dirSegments.joinToString("/")}/$finalName"
                }
                val (metaSize, metaModified) = saf.queryMetadata(finalUri)
                val finalSize = if (metaSize > 0L) metaSize else donorMedia.sizeBytes

                dbWriteMutex.withLock {
                    val parentFolder = ensureFolderChainInDb(
                        treeUri = treeUri,
                        rootFolder = rootFolder,
                        repoId = repo.id,
                        segments = dirSegments,
                        lastDocId = targetDirDocId,
                        now = now
                    )
                    val existingTarget = mediaDao.getByRelPath(actualRelPath)
                    mediaDao.upsert(
                        MediaFileEntity(
                            id = existingTarget?.id ?: 0L,
                            folderId = parentFolder.id,
                            docId = finalDocId,
                            name = finalName,
                            nameNorm = SearchNormalizer.normalize(finalName),
                            relPath = actualRelPath,
                            kind = typeInfo.kind.name,
                            mime = typeInfo.mime,
                            sizeBytes = finalSize,
                            lastModified = metaModified,
                            indexedAt = now,
                            // Preserve favorite tag when a sticker is renamed or moved remotely
                            isFavorite = (existingTarget?.isFavorite ?: false) || donorMedia.isFavorite
                        )
                    )
                    database.syncRecordDao().upsert(
                        task.record.copy(
                            localRelPath = actualRelPath,
                            state = SyncRecordState.SYNCED,
                            failCount = 0,
                            lastError = null,
                            updatedAt = now
                        )
                    )
                }
                return true
            } catch (ce: CancellationException) {
                createdPartialUri?.let { runCatching { saf.delete(it) } }
                throw ce
            } catch (_: Throwable) {
                createdPartialUri?.let { runCatching { saf.delete(it) } }
                // Fall through and try another donor or normal network download
            }
        }
        return false
    }

    private suspend fun downloadAndSaveSingle(
        repo: RepoEntity,
        treeUri: Uri,
        rootFolder: FolderEntity,
        repoRootFolder: FolderEntity,
        commitSha: String,
        token: String?,
        wifiOnly: Boolean,
        donorLocalPathsBySha: Map<String, List<String>>,
        task: DownloadTask,
        tempDir: File,
        abortFlag: AtomicBoolean
    ): SingleOutcome {
        // Cross-path blobSha deduplication: reuse local file if content already exists on device
        if (tryReuseLocalDonorByBlobSha(repo, treeUri, rootFolder, repoRootFolder, task, donorLocalPathsBySha)) {
            return SingleOutcome.Success
        }

        var lastError: AppError = AppError.Unknown
        val maxAttempts = 3

        for (attempt in 1..maxAttempts) {
            coroutineContext.ensureActive()
            if (abortFlag.get()) return SingleOutcome.Failed(AppError.Cancelled)

            val tempFile = File(tempDir, "dl_${UUID.randomUUID()}.tmp")
            var createdPartialUri: Uri? = null
            try {
                val downloadedSize = gitHubClient.downloadFile(
                    owner = repo.owner,
                    repo = repo.repoName,
                    commitSha = commitSha,
                    remotePath = task.record.remotePath,
                    blobSha = task.record.blobSha,
                    token = token,
                    targetFile = tempFile
                )

                if (task.record.remoteSize > 0 && downloadedSize != task.record.remoteSize) {
                    throw AppErrorException(AppError.SizeMismatch)
                }

                coroutineContext.ensureActive()

                val relSegments = task.record.localRelPath.split('/').filter { it.isNotEmpty() }
                val dirSegments = relSegments.dropLast(1) // starts with repo.folderName
                val subDirSegments = dirSegments.drop(1) // relative to repoRootFolder
                val fileName = relSegments.last()
                val typeInfo = MediaTypes.fromFileName(fileName)
                    ?: throw AppErrorException(AppError.Unknown)

                val targetDirDocId = if (subDirSegments.isEmpty()) {
                    repoRootFolder.docId
                } else {
                    saf.ensurePath(treeUri, repoRootFolder.docId, subDirSegments)
                }

                val now = System.currentTimeMillis()
                val existingSafFile = saf.findChild(treeUri, targetDirDocId, fileName)
                val finalDocId: String
                val finalName: String
                val finalUri: Uri

                if (existingSafFile != null && !existingSafFile.isDirectory) {
                    val existingUri = saf.buildDocumentUri(treeUri, existingSafFile.docId)
                    val out = saf.openOutput(existingUri, truncate = true)
                    if (out != null) {
                        copyFileToStream(tempFile, out)
                        finalDocId = existingSafFile.docId
                        finalName = existingSafFile.name
                        finalUri = existingUri
                    } else {
                        // Provider does not support "wt" truncate: delete then recreate
                        saf.delete(existingUri)
                        val created = saf.createFile(treeUri, targetDirDocId, fileName, typeInfo.mime)
                        createdPartialUri = created.uri
                        val outNew = saf.openOutput(created.uri, truncate = false)
                            ?: throw AppErrorException(AppError.DiskWriteFailed)
                        copyFileToStream(tempFile, outNew)
                        createdPartialUri = null
                        finalDocId = created.docId
                        finalName = created.actualName
                        finalUri = created.uri
                    }
                } else {
                    val created = saf.createFile(treeUri, targetDirDocId, fileName, typeInfo.mime)
                    createdPartialUri = created.uri
                    val outNew = saf.openOutput(created.uri, truncate = false)
                        ?: throw AppErrorException(AppError.DiskWriteFailed)
                    copyFileToStream(tempFile, outNew)
                    createdPartialUri = null
                    finalDocId = created.docId
                    finalName = created.actualName
                    finalUri = created.uri
                }

                val actualRelPath = if (dirSegments.isEmpty()) {
                    finalName
                } else {
                    "${dirSegments.joinToString("/")}/$finalName"
                }

                val (metaSize, metaModified) = saf.queryMetadata(finalUri)
                val finalSize = if (metaSize > 0L) metaSize else downloadedSize

                // Update Room index & sync_record directly (Spec 6.5.6)
                dbWriteMutex.withLock {
                    val parentFolder = ensureFolderChainInDb(
                        treeUri = treeUri,
                        rootFolder = rootFolder,
                        repoId = repo.id,
                        segments = dirSegments,
                        lastDocId = targetDirDocId,
                        now = now
                    )
                    val existingMedia = database.mediaFileDao().getByRelPath(actualRelPath)
                    database.mediaFileDao().upsert(
                        MediaFileEntity(
                            id = existingMedia?.id ?: 0L,
                            folderId = parentFolder.id,
                            docId = finalDocId,
                            name = finalName,
                            nameNorm = SearchNormalizer.normalize(finalName),
                            relPath = actualRelPath,
                            kind = typeInfo.kind.name,
                            mime = typeInfo.mime,
                            sizeBytes = finalSize,
                            lastModified = metaModified,
                            indexedAt = now,
                            isFavorite = existingMedia?.isFavorite ?: false
                        )
                    )
                    database.syncRecordDao().upsert(
                        task.record.copy(
                            localRelPath = actualRelPath,
                            state = SyncRecordState.SYNCED,
                            failCount = 0,
                            lastError = null,
                            updatedAt = now
                        )
                    )
                }
                return SingleOutcome.Success
            } catch (ce: CancellationException) {
                createdPartialUri?.let { runCatching { saf.delete(it) } }
                throw ce
            } catch (ae: AppErrorException) {
                createdPartialUri?.let { runCatching { saf.delete(it) } }
                lastError = ae.appError
                // Fatal errors abort entire sync immediately, leaving untouched tasks PENDING
                if (ae.appError == AppError.StorageFull ||
                    ae.appError == AppError.PermissionLost ||
                    ae.appError == AppError.TokenInvalid ||
                    ae.appError == AppError.WifiRequired ||
                    ae.appError is AppError.RateLimited
                ) {
                    return SingleOutcome.Fatal(ae.appError)
                }
                // If network dropped completely or Wi-Fi was lost, abort batch cleanly so
                // WorkManager retries automatically once connectivity returns
                if (ae.appError == AppError.NetworkUnavailable || ae.appError == AppError.Timeout) {
                    val netErr = currentNetworkError(wifiOnly)
                    if (netErr != null) {
                        return SingleOutcome.Fatal(netErr)
                    }
                }
                // Non-retryable file error (LFS pointer)
                if (ae.appError == AppError.LfsUnsupported) {
                    break
                }
            } catch (t: Throwable) {
                createdPartialUri?.let { runCatching { saf.delete(it) } }
                lastError = if (isNoSpace(t)) AppError.StorageFull else AppError.DiskWriteFailed
                if (lastError == AppError.StorageFull) {
                    return SingleOutcome.Fatal(AppError.StorageFull)
                }
            } finally {
                runCatching { tempFile.delete() }
            }

            if (attempt < maxAttempts) {
                delay(1000L * (1 shl (attempt - 1)))
            }
        }

        // Persist FAILED record
        dbWriteMutex.withLock {
            database.syncRecordDao().upsert(
                task.record.copy(
                    state = SyncRecordState.FAILED,
                    failCount = task.record.failCount + 1,
                    lastError = lastError.code,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
        return SingleOutcome.Failed(lastError)
    }

    private suspend fun copyFileToStream(source: File, output: java.io.OutputStream) {
        try {
            output.use { out ->
                FileInputStream(source).use { input ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buf)
                        if (read == -1) break
                        out.write(buf, 0, read)
                    }
                    out.flush()
                }
            }
        } catch (e: IOException) {
            if (isNoSpace(e)) {
                throw AppErrorException(AppError.StorageFull, e)
            }
            throw AppErrorException(AppError.DiskWriteFailed, e)
        }
    }

    private suspend fun ensureRootFolderEntity(treeUri: Uri, now: Long): FolderEntity {
        val folderDao = database.folderDao()
        val rootDocId = saf.getRootDocId(treeUri)
        val existing = folderDao.getRoot()
        if (existing != null) {
            if (existing.docId != rootDocId) {
                val updated = existing.copy(docId = rootDocId, lastScanAt = now)
                folderDao.update(updated)
                return updated
            }
            return existing
        }
        val entity = FolderEntity(
            parentId = null,
            docId = rootDocId,
            name = "",
            nameNorm = "",
            relPath = "",
            repoId = null,
            lastScanAt = now
        )
        val id = folderDao.insert(entity)
        return entity.copy(id = id)
    }

    private suspend fun ensureFolderChainInDb(
        treeUri: Uri,
        rootFolder: FolderEntity,
        repoId: Long,
        segments: List<String>,
        lastDocId: String,
        now: Long
    ): FolderEntity {
        val folderDao = database.folderDao()
        var parent = rootFolder
        var currentRel = ""
        var currentParentDocId = rootFolder.docId

        for (index in segments.indices) {
            val seg = segments[index]
            currentRel = if (currentRel.isEmpty()) seg else "$currentRel/$seg"
            val existing = folderDao.getByRelPath(currentRel)
            val isLast = index == segments.lastIndex
            if (existing != null) {
                val resolvedDocId = if (isLast) lastDocId else existing.docId
                val resolved = if (existing.docId != resolvedDocId || existing.repoId != repoId) {
                    val u = existing.copy(docId = resolvedDocId, repoId = repoId, lastScanAt = now)
                    folderDao.update(u)
                    u
                } else {
                    existing
                }
                parent = resolved
                currentParentDocId = resolved.docId
            } else {
                val docId = if (isLast) {
                    lastDocId
                } else {
                    saf.ensureDir(treeUri, currentParentDocId, seg)
                }
                val entity = FolderEntity(
                    parentId = parent.id,
                    docId = docId,
                    name = seg,
                    nameNorm = SearchNormalizer.normalize(seg),
                    relPath = currentRel,
                    repoId = repoId,
                    lastScanAt = now
                )
                val id = folderDao.insert(entity)
                parent = entity.copy(id = id)
                currentParentDocId = docId
            }
        }
        return parent
    }

    private fun checkNetwork(wifiOnly: Boolean) {
        currentNetworkError(wifiOnly)?.let { throw AppErrorException(it) }
    }

    private fun currentNetworkError(wifiOnly: Boolean): AppError? {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return null
        val network = cm.activeNetwork ?: return AppError.NetworkUnavailable
        val caps = cm.getNetworkCapabilities(network) ?: return AppError.NetworkUnavailable
        val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        if (!hasInternet) {
            return AppError.NetworkUnavailable
        }
        if (wifiOnly && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            return AppError.WifiRequired
        }
        return null
    }

    private fun isNoSpace(t: Throwable): Boolean {
        var cur: Throwable? = t
        while (cur != null) {
            val msg = cur.message?.lowercase() ?: ""
            if ("enospc" in msg || "no space left" in msg) return true
            cur = cur.cause
        }
        return false
    }

    private fun parentOf(path: String): String {
        val idx = path.lastIndexOf('/')
        return if (idx <= 0) "" else path.substring(0, idx)
    }

    private fun nameOf(path: String): String {
        val idx = path.lastIndexOf('/')
        return if (idx < 0) path else path.substring(idx + 1)
    }

    companion object {
        private const val CONCURRENT_DOWNLOADS = 4
    }
}
