package app.stickerhub.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Update
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

data class FolderWithPreview(
    val id: Long,
    val parentId: Long?,
    val docId: String,
    val name: String,
    val nameNorm: String,
    val relPath: String,
    val repoId: Long?,
    val lastScanAt: Long,
    val recursiveFileCount: Int,
    val coverDocId: String?,
    val coverName: String?,
    val coverKind: String?
)

data class RepoRecordStats(
    val syncedCount: Int,
    val pendingCount: Int,
    val failedCount: Int,
    val remoteRemovedCount: Int,
    val userDeletedCount: Int
)

@Dao
interface RepoDao {
    @Query("SELECT * FROM repo ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<RepoEntity>>

    @Query("SELECT * FROM repo WHERE id = :id")
    fun observeById(id: Long): Flow<RepoEntity?>

    @Query("SELECT * FROM repo ORDER BY createdAt ASC")
    suspend fun getAll(): List<RepoEntity>

    @Query("SELECT * FROM repo WHERE id = :id")
    suspend fun getById(id: Long): RepoEntity?

    @Query("SELECT * FROM repo WHERE LOWER(folderName) = LOWER(:folderName) LIMIT 1")
    suspend fun findByFolderName(folderName: String): RepoEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(repo: RepoEntity): Long

    @Update
    suspend fun update(repo: RepoEntity)

    @Query("DELETE FROM repo WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query(
        """
        UPDATE repo
        SET lastSyncStatus = :status,
            lastError = :errorCode,
            lastErrorMeta = :errorMeta
        WHERE id = :repoId
        """
    )
    suspend fun updateSyncStatus(
        repoId: Long,
        status: String,
        errorCode: String? = null,
        errorMeta: Long? = null
    )

    @Query(
        """
        UPDATE repo
        SET lastCommitSha = :commitSha,
            commitEtag = :etag,
            lastSyncAt = :syncAt,
            lastSyncStatus = :status,
            lastError = :errorCode,
            lastErrorMeta = :errorMeta,
            lastAdded = :added,
            lastUpdated = :updated,
            lastSkipped = :skipped,
            lastFailed = :failed
        WHERE id = :repoId
        """
    )
    suspend fun updateSyncResult(
        repoId: Long,
        commitSha: String?,
        etag: String?,
        syncAt: Long,
        status: String,
        errorCode: String?,
        errorMeta: Long?,
        added: Int,
        updated: Int,
        skipped: Int,
        failed: Int
    )
}

@Dao
interface FolderDao {
    @Query("SELECT * FROM folder WHERE relPath = '' LIMIT 1")
    fun observeRoot(): Flow<FolderEntity?>

    @Query("SELECT * FROM folder WHERE relPath = '' LIMIT 1")
    suspend fun getRoot(): FolderEntity?

    @Query("SELECT * FROM folder WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<FolderEntity?>

    @Query("SELECT * FROM folder WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): FolderEntity?

    @Query("SELECT * FROM folder WHERE relPath = :relPath LIMIT 1")
    suspend fun getByRelPath(relPath: String): FolderEntity?

    @Query("SELECT * FROM folder")
    suspend fun getAll(): List<FolderEntity>

    @Query("SELECT * FROM folder WHERE parentId = :parentId")
    suspend fun getChildren(parentId: Long): List<FolderEntity>

    @Query(
        """
        SELECT f.id, f.parentId, f.docId, f.name, f.nameNorm, f.relPath, f.repoId, f.lastScanAt,
            (
                SELECT COUNT(*) FROM media_file m
                WHERE m.relPath LIKE f.relPath || '/%'
            ) AS recursiveFileCount,
            (
                SELECT m.docId FROM media_file m
                WHERE m.relPath LIKE f.relPath || '/%'
                ORDER BY m.name ASC
                LIMIT 1
            ) AS coverDocId,
            (
                SELECT m.name FROM media_file m
                WHERE m.relPath LIKE f.relPath || '/%'
                ORDER BY m.name ASC
                LIMIT 1
            ) AS coverName,
            (
                SELECT m.kind FROM media_file m
                WHERE m.relPath LIKE f.relPath || '/%'
                ORDER BY m.name ASC
                LIMIT 1
            ) AS coverKind
        FROM folder f
        WHERE f.parentId = :parentId
        """
    )
    fun observeChildrenWithPreview(parentId: Long): Flow<List<FolderWithPreview>>

    @RawQuery(observedEntities = [FolderEntity::class])
    fun searchFolders(query: SupportSQLiteQuery): Flow<List<FolderEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(folder: FolderEntity): Long

    @Update
    suspend fun update(folder: FolderEntity)

    @Query("UPDATE folder SET repoId = :repoId WHERE relPath = :relPath OR relPath LIKE :relPath || '/%'")
    suspend fun assignRepoToSubtree(relPath: String, repoId: Long?)

    @Query("DELETE FROM folder WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM folder WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM folder WHERE relPath = :relPath OR relPath LIKE :relPath || '/%'")
    suspend fun deleteSubtreeByRelPath(relPath: String)

    @Query("DELETE FROM folder")
    suspend fun deleteAll()
}

@Dao
interface MediaFileDao {
    @Query("SELECT * FROM media_file WHERE folderId = :folderId")
    fun observeByFolder(folderId: Long): Flow<List<MediaFileEntity>>

    @Query("SELECT * FROM media_file WHERE folderId = :folderId")
    suspend fun getByFolder(folderId: Long): List<MediaFileEntity>

    @Query("SELECT * FROM media_file WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MediaFileEntity?

    @Query("SELECT * FROM media_file WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<MediaFileEntity>

    @Query("SELECT * FROM media_file WHERE relPath = :relPath LIMIT 1")
    suspend fun getByRelPath(relPath: String): MediaFileEntity?

    @Query("SELECT relPath FROM media_file")
    suspend fun getAllRelPaths(): List<String>

    @Query("SELECT COUNT(*) FROM media_file WHERE relPath LIKE :prefix || '/%'")
    suspend fun countUnderRelPath(prefix: String): Int

    @RawQuery(observedEntities = [MediaFileEntity::class])
    fun searchFiles(query: SupportSQLiteQuery): Flow<List<MediaFileEntity>>

    @RawQuery
    suspend fun searchFilesOnce(query: SupportSQLiteQuery): List<MediaFileEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(file: MediaFileEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(files: List<MediaFileEntity>)

    @Query("UPDATE media_file SET isFavorite = CASE WHEN isFavorite = 0 THEN 1 ELSE 0 END WHERE id = :fileId")
    suspend fun toggleFavorite(fileId: Long)

    @Query("UPDATE media_file SET isFavorite = :isFavorite WHERE id = :fileId")
    suspend fun setFavorite(fileId: Long, isFavorite: Boolean)

    @Query("DELETE FROM media_file WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM media_file WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    @Query("DELETE FROM media_file WHERE relPath LIKE :prefix || '/%'")
    suspend fun deleteUnderRelPath(prefix: String)

    @Query("DELETE FROM media_file")
    suspend fun deleteAll()
}

@Dao
interface SyncRecordDao {
    @Query("SELECT * FROM sync_record WHERE repoId = :repoId")
    suspend fun getByRepo(repoId: Long): List<SyncRecordEntity>

    @Query("SELECT * FROM sync_record WHERE repoId = :repoId AND state = 'FAILED' ORDER BY remotePath ASC")
    fun observeFailedByRepo(repoId: Long): Flow<List<SyncRecordEntity>>

    @Query(
        """
        SELECT
            SUM(CASE WHEN state = 'SYNCED' THEN 1 ELSE 0 END) AS syncedCount,
            SUM(CASE WHEN state = 'PENDING' THEN 1 ELSE 0 END) AS pendingCount,
            SUM(CASE WHEN state = 'FAILED' THEN 1 ELSE 0 END) AS failedCount,
            SUM(CASE WHEN state = 'REMOTE_REMOVED' THEN 1 ELSE 0 END) AS remoteRemovedCount,
            SUM(CASE WHEN state = 'USER_DELETED' THEN 1 ELSE 0 END) AS userDeletedCount
        FROM sync_record
        WHERE repoId = :repoId
        """
    )
    fun observeStatsByRepo(repoId: Long): Flow<RepoRecordStats?>

    @Query("SELECT * FROM sync_record WHERE localRelPath = :localRelPath LIMIT 1")
    suspend fun findByLocalRelPath(localRelPath: String): SyncRecordEntity?

    @Query("SELECT * FROM sync_record WHERE state = 'SYNCED'")
    suspend fun getAllSynced(): List<SyncRecordEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: SyncRecordEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(records: List<SyncRecordEntity>)

    @Query(
        """
        UPDATE sync_record
        SET state = :newState, updatedAt = :updatedAt
        WHERE localRelPath = :localRelPath AND state != 'USER_DELETED'
        """
    )
    suspend fun markStateByLocalRelPath(localRelPath: String, newState: String, updatedAt: Long)

    @Query(
        """
        UPDATE sync_record
        SET state = 'USER_DELETED', updatedAt = :updatedAt
        WHERE localRelPath IN (:localRelPaths)
        """
    )
    suspend fun markUserDeletedByLocalRelPaths(localRelPaths: List<String>, updatedAt: Long)

    @Query(
        """
        UPDATE sync_record
        SET state = 'USER_DELETED', updatedAt = :updatedAt
        WHERE localRelPath = :prefix OR localRelPath LIKE :prefix || '/%'
        """
    )
    suspend fun markUserDeletedByPrefix(prefix: String, updatedAt: Long)

    @Query(
        """
        UPDATE sync_record
        SET state = 'PENDING', failCount = 0, lastError = NULL, updatedAt = :updatedAt
        WHERE repoId = :repoId AND state = 'USER_DELETED'
        """
    )
    suspend fun restoreUserDeleted(repoId: Long, updatedAt: Long): Int

    @Query(
        """
        UPDATE sync_record
        SET state = 'PENDING', updatedAt = :updatedAt
        WHERE repoId = :repoId AND state = 'FAILED'
        """
    )
    suspend fun resetFailedToPending(repoId: Long, updatedAt: Long): Int

    @Query(
        """
        UPDATE sync_record
        SET state = 'PENDING', updatedAt = :updatedAt
        WHERE repoId = :repoId AND remotePath = :remotePath
        """
    )
    suspend fun resetSingleToPending(repoId: Long, remotePath: String, updatedAt: Long)

    @Query("DELETE FROM sync_record WHERE repoId = :repoId AND remotePath = :remotePath")
    suspend fun deleteSingle(repoId: Long, remotePath: String)

    @Query("DELETE FROM sync_record WHERE repoId = :repoId")
    suspend fun deleteByRepo(repoId: Long)
}
