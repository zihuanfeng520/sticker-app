package app.stickerhub.data.repository

import app.stickerhub.data.db.AppDatabase
import app.stickerhub.data.db.FolderEntity
import app.stickerhub.data.db.RepoEntity
import app.stickerhub.data.db.RepoRecordStats
import app.stickerhub.data.db.SyncRecordEntity
import app.stickerhub.data.github.GitHubClient
import app.stickerhub.data.github.TokenCipher
import app.stickerhub.data.saf.RootFolderStore
import app.stickerhub.data.saf.SafFileSystem
import app.stickerhub.data.sync.SyncScheduler
import app.stickerhub.domain.AppError
import app.stickerhub.domain.AppErrorException
import app.stickerhub.domain.FileNameSanitizer
import app.stickerhub.domain.RepoUrlParseResult
import app.stickerhub.domain.RepoUrlParser
import app.stickerhub.domain.SearchNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

sealed interface RepoTestResult {
    data class Success(val defaultBranch: String, val isPrivate: Boolean) : RepoTestResult
    data class Failure(val error: AppError) : RepoTestResult
}

sealed interface SaveRepoResult {
    data class Saved(val repoId: Long) : SaveRepoResult
    data object InvalidUrl : SaveRepoResult
    data object EmptyFolderName : SaveRepoResult
    data object DuplicateFolderName : SaveRepoResult
    data class Failure(val error: AppError) : SaveRepoResult
}

class RepoRepository(
    private val database: AppDatabase,
    private val rootFolderStore: RootFolderStore,
    private val saf: SafFileSystem,
    private val gitHubClient: GitHubClient,
    private val tokenCipher: TokenCipher,
    private val syncScheduler: SyncScheduler
) {
    private val repoDao = database.repoDao()
    private val folderDao = database.folderDao()
    private val mediaDao = database.mediaFileDao()
    private val syncRecordDao = database.syncRecordDao()

    fun observeAll(): Flow<List<RepoEntity>> = repoDao.observeAll()

    fun observeById(repoId: Long): Flow<RepoEntity?> = repoDao.observeById(repoId)

    fun observeStats(repoId: Long): Flow<RepoRecordStats?> = syncRecordDao.observeStatsByRepo(repoId)

    fun observeFailedRecords(repoId: Long): Flow<List<SyncRecordEntity>> =
        syncRecordDao.observeFailedByRepo(repoId)

    suspend fun getById(repoId: Long): RepoEntity? = withContext(Dispatchers.IO) {
        repoDao.getById(repoId)
    }

    fun isTokenMissing(repo: RepoEntity): Boolean {
        val enc = repo.tokenEnc ?: return false
        return tokenCipher.decrypt(enc) == null
    }

    suspend fun testConnection(
        rawUrl: String,
        plainToken: String?,
        existingRepoId: Long? = null
    ): RepoTestResult = withContext(Dispatchers.IO) {
        val parsed = RepoUrlParser.parse(rawUrl)
        if (parsed !is RepoUrlParseResult.Valid) {
            return@withContext RepoTestResult.Failure(AppError.Unknown)
        }

        val effectiveToken = when {
            !plainToken.isNullOrBlank() -> plainToken.trim()
            existingRepoId != null -> {
                val existing = repoDao.getById(existingRepoId)
                existing?.tokenEnc?.let { tokenCipher.decrypt(it) }
            }
            else -> null
        }

        try {
            val meta = gitHubClient.getRepoMetadata(parsed.owner, parsed.repo, effectiveToken)
            RepoTestResult.Success(defaultBranch = meta.defaultBranch, isPrivate = meta.isPrivate)
        } catch (e: AppErrorException) {
            RepoTestResult.Failure(e.appError)
        } catch (_: Throwable) {
            RepoTestResult.Failure(AppError.Unknown)
        }
    }

    suspend fun saveRepo(
        existingRepoId: Long?,
        rawUrl: String,
        branchInput: String,
        folderNameInput: String,
        plainTokenInput: String,
        clearToken: Boolean = false
    ): SaveRepoResult = withContext(Dispatchers.IO) {
        val parsed = RepoUrlParser.parse(rawUrl)
        if (parsed !is RepoUrlParseResult.Valid) {
            return@withContext SaveRepoResult.InvalidUrl
        }

        val cleanedFolder = FileNameSanitizer.sanitizeSegment(folderNameInput.trim())
        if (folderNameInput.trim().isEmpty() || cleanedFolder.isEmpty()) {
            return@withContext SaveRepoResult.EmptyFolderName
        }

        val duplicate = repoDao.findByFolderName(cleanedFolder)
        if (duplicate != null && duplicate.id != existingRepoId) {
            return@withContext SaveRepoResult.DuplicateFolderName
        }

        val effectiveBranch = branchInput.trim().ifEmpty { parsed.branch }

        return@withContext try {
            if (existingRepoId == null) {
                val encryptedToken = plainTokenInput.trim().takeIf { it.isNotEmpty() }
                    ?.let { tokenCipher.encrypt(it) }
                val entity = RepoEntity(
                    folderName = cleanedFolder,
                    owner = parsed.owner,
                    repoName = parsed.repo,
                    url = parsed.canonicalUrl,
                    branch = effectiveBranch,
                    tokenEnc = encryptedToken
                )
                val newId = repoDao.insert(entity)
                ensureRepoDirectory(cleanedFolder, newId)
                SaveRepoResult.Saved(newId)
            } else {
                val existing = repoDao.getById(existingRepoId)
                    ?: return@withContext SaveRepoResult.Failure(AppError.Unknown)
                val encryptedToken = when {
                    clearToken -> null
                    plainTokenInput.trim().isNotEmpty() -> tokenCipher.encrypt(plainTokenInput.trim())
                    else -> existing.tokenEnc
                }
                val branchChanged = existing.branch != effectiveBranch ||
                    existing.owner != parsed.owner ||
                    existing.repoName != parsed.repo
                val updated = existing.copy(
                    folderName = cleanedFolder,
                    owner = parsed.owner,
                    repoName = parsed.repo,
                    url = parsed.canonicalUrl,
                    branch = effectiveBranch,
                    tokenEnc = encryptedToken,
                    lastCommitSha = if (branchChanged) null else existing.lastCommitSha,
                    commitEtag = if (branchChanged) null else existing.commitEtag
                )
                repoDao.update(updated)
                ensureRepoDirectory(cleanedFolder, existingRepoId)
                SaveRepoResult.Saved(existingRepoId)
            }
        } catch (e: AppErrorException) {
            SaveRepoResult.Failure(e.appError)
        } catch (_: Throwable) {
            SaveRepoResult.Failure(AppError.DiskWriteFailed)
        }
    }

    private suspend fun ensureRepoDirectory(folderName: String, repoId: Long) {
        val treeUri = rootFolderStore.getTreeUri() ?: return
        val rootDocId = saf.getRootDocId(treeUri)
        val now = System.currentTimeMillis()
        val rootFolder = folderDao.getRoot() ?: run {
            val inserted = FolderEntity(
                parentId = null,
                docId = rootDocId,
                name = "",
                nameNorm = "",
                relPath = "",
                repoId = null,
                lastScanAt = now
            )
            inserted.copy(id = folderDao.insert(inserted))
        }

        val repoDirDocId = saf.ensureDir(treeUri, rootDocId, folderName)
        val existing = folderDao.getByRelPath(folderName)
        if (existing != null) {
            folderDao.update(existing.copy(docId = repoDirDocId, repoId = repoId, lastScanAt = now))
            folderDao.assignRepoToSubtree(folderName, repoId)
        } else {
            folderDao.insert(
                FolderEntity(
                    parentId = rootFolder.id,
                    docId = repoDirDocId,
                    name = folderName,
                    nameNorm = SearchNormalizer.normalize(folderName),
                    relPath = folderName,
                    repoId = repoId,
                    lastScanAt = now
                )
            )
        }
    }

    suspend fun restoreDeleted(repoId: Long): Int = withContext(Dispatchers.IO) {
        val count = syncRecordDao.restoreUserDeleted(repoId, System.currentTimeMillis())
        if (count > 0) {
            // Clear commit cache so next sync definitely enters download phase
            val repo = repoDao.getById(repoId)
            if (repo != null) {
                repoDao.update(repo.copy(commitEtag = null))
            }
        }
        count
    }

    suspend fun retryFailed(repoId: Long, singleRemotePath: String? = null) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (singleRemotePath != null) {
            syncRecordDao.resetSingleToPending(repoId, singleRemotePath, now)
        } else {
            syncRecordDao.resetFailedToPending(repoId, now)
        }
        syncScheduler.syncNow(repoId)
    }

    suspend fun removeRepo(repoId: Long, deleteFiles: Boolean) = withContext(Dispatchers.IO) {
        syncScheduler.cancel(repoId)
        val repo = repoDao.getById(repoId) ?: return@withContext

        if (deleteFiles) {
            val treeUri = rootFolderStore.getTreeUri()
            val folder = folderDao.getByRelPath(repo.folderName)
            if (treeUri != null && folder != null) {
                saf.delete(saf.buildDocumentUri(treeUri, folder.docId))
            }
            mediaDao.deleteUnderRelPath(repo.folderName)
            folderDao.deleteSubtreeByRelPath(repo.folderName)
        } else {
            folderDao.assignRepoToSubtree(repo.folderName, null)
        }

        syncRecordDao.deleteByRepo(repoId)
        repoDao.deleteById(repoId)
    }
}
