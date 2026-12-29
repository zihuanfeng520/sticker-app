package app.stickerhub.ui.navigation

import android.net.Uri

object Routes {
    const val SETUP = "setup"
    const val BROWSE_PATTERN = "browse?folderId={folderId}"
    const val SEARCH_PATTERN = "search?folderId={folderId}"
    const val REPOS = "repos"
    const val REPO_EDIT_PATTERN = "repoEdit?repoId={repoId}"
    const val REPO_DETAIL_PATTERN = "repoDetail/{repoId}"
    const val SETTINGS = "settings"
    const val VIEWER_PATTERN = "viewer?source={source}&folderId={folderId}&query={query}&kind={kind}&fav={fav}&index={index}"

    const val VIEWER_SOURCE_FOLDER = "folder"
    const val VIEWER_SOURCE_SEARCH = "search"

    fun browse(folderId: Long? = null): String =
        if (folderId == null) "browse" else "browse?folderId=$folderId"

    fun search(folderId: Long? = null): String =
        if (folderId == null) "search" else "search?folderId=$folderId"

    fun repoEdit(repoId: Long? = null): String =
        if (repoId == null) "repoEdit" else "repoEdit?repoId=$repoId"

    fun repoDetail(repoId: Long): String = "repoDetail/$repoId"

    fun viewerFolder(folderId: Long, index: Int): String =
        "viewer?source=$VIEWER_SOURCE_FOLDER&folderId=$folderId&index=$index"

    fun viewerSearch(folderId: Long?, query: String, kind: String?, favoritesOnly: Boolean, index: Int): String {
        val encodedQuery = Uri.encode(query)
        val folderPart = folderId?.toString() ?: ""
        val kindPart = kind ?: ""
        return "viewer?source=$VIEWER_SOURCE_SEARCH&folderId=$folderPart&query=$encodedQuery&kind=$kindPart&fav=$favoritesOnly&index=$index"
    }
}
