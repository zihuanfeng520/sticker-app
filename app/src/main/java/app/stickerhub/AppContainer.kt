package app.stickerhub

import android.content.Context
import app.stickerhub.data.db.AppDatabase
import app.stickerhub.data.github.AppUpdateChecker
import app.stickerhub.data.github.GitHubClient
import app.stickerhub.data.github.TokenCipher
import app.stickerhub.data.repository.RepoRepository
import app.stickerhub.data.repository.StickerRepository
import app.stickerhub.data.saf.MediaScanner
import app.stickerhub.data.saf.RootFolderStore
import app.stickerhub.data.saf.SafFileSystem
import app.stickerhub.data.settings.SettingsStore
import app.stickerhub.data.sync.SyncEngine
import app.stickerhub.data.sync.SyncNotifications
import app.stickerhub.data.sync.SyncScheduler
import app.stickerhub.share.ClipboardHelper
import app.stickerhub.share.ShareCache
import app.stickerhub.share.ShareHelper

class AppContainer(context: Context) {

    private val appContext = context.applicationContext

    val database: AppDatabase by lazy { AppDatabase.build(appContext) }
    val settingsStore: SettingsStore by lazy { SettingsStore(appContext) }
    val rootFolderStore: RootFolderStore by lazy { RootFolderStore(appContext) }
    val safFileSystem: SafFileSystem by lazy { SafFileSystem(appContext) }
    val mediaScanner: MediaScanner by lazy {
        MediaScanner(database, safFileSystem, rootFolderStore)
    }

    val tokenCipher: TokenCipher by lazy { TokenCipher() }
    val gitHubClient: GitHubClient by lazy { GitHubClient() }
    val appUpdateChecker: AppUpdateChecker by lazy { AppUpdateChecker() }
    val syncNotifications: SyncNotifications by lazy { SyncNotifications(appContext) }
    val syncScheduler: SyncScheduler by lazy {
        SyncScheduler(appContext, database.repoDao(), settingsStore)
    }
    val syncEngine: SyncEngine by lazy {
        SyncEngine(
            context = appContext,
            database = database,
            rootFolderStore = rootFolderStore,
            saf = safFileSystem,
            gitHubClient = gitHubClient,
            tokenCipher = tokenCipher,
            settingsStore = settingsStore
        )
    }

    val stickerRepository: StickerRepository by lazy {
        StickerRepository(database, safFileSystem, rootFolderStore, mediaScanner)
    }
    val repoRepository: RepoRepository by lazy {
        RepoRepository(
            database = database,
            rootFolderStore = rootFolderStore,
            saf = safFileSystem,
            gitHubClient = gitHubClient,
            tokenCipher = tokenCipher,
            syncScheduler = syncScheduler
        )
    }

    val shareCache: ShareCache by lazy {
        ShareCache(appContext, rootFolderStore, safFileSystem)
    }
    val clipboardHelper: ClipboardHelper by lazy {
        ClipboardHelper(appContext, shareCache)
    }
    val shareHelper: ShareHelper by lazy {
        ShareHelper(appContext, shareCache)
    }
}
