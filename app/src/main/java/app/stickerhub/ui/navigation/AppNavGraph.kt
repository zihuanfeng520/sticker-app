package app.stickerhub.ui.navigation

import android.net.Uri
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.stickerhub.AppContainer
import app.stickerhub.R
import app.stickerhub.ui.browse.BrowseScreen
import app.stickerhub.ui.browse.BrowseViewModel
import app.stickerhub.ui.repo.RepoDetailScreen
import app.stickerhub.ui.repo.RepoDetailViewModel
import app.stickerhub.ui.repo.RepoEditScreen
import app.stickerhub.ui.repo.RepoEditViewModel
import app.stickerhub.ui.repo.RepoListScreen
import app.stickerhub.ui.repo.RepoListViewModel
import app.stickerhub.ui.search.SearchScreen
import app.stickerhub.ui.search.SearchViewModel
import app.stickerhub.ui.settings.SettingsScreen
import app.stickerhub.ui.settings.SettingsViewModel
import app.stickerhub.ui.setup.SetupScreen
import app.stickerhub.ui.setup.SetupViewModel
import app.stickerhub.ui.theme.Dimens
import app.stickerhub.ui.theme.LocalReducedMotion
import app.stickerhub.ui.theme.Motion
import app.stickerhub.ui.viewer.ViewerScreen
import app.stickerhub.ui.viewer.ViewerViewModel

private data class BottomTab(
    val routePattern: String,
    val navigateRoute: String,
    val labelRes: Int,
    val icon: ImageVector
)

private val BottomTabs = listOf(
    BottomTab(Routes.BROWSE_PATTERN, Routes.browse(), R.string.nav_stickers, Icons.Rounded.PhotoLibrary),
    BottomTab(Routes.SEARCH_PATTERN, Routes.search(), R.string.nav_search, Icons.Rounded.Search),
    BottomTab(Routes.REPOS, Routes.REPOS, R.string.nav_repos, Icons.Rounded.CloudSync),
    BottomTab(Routes.SETTINGS, Routes.SETTINGS, R.string.nav_settings, Icons.Rounded.Settings)
)

@Composable
fun AppNavGraph(
    container: AppContainer,
    startDestination: String,
    navController: NavHostController = rememberNavController()
) {
    val reducedMotion = LocalReducedMotion.current
    val shiftPx = with(LocalDensity.current) { Motion.PageShift.roundToPx() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route

    val showBottomBar = currentRoute in setOf(
        Routes.BROWSE_PATTERN,
        Routes.SEARCH_PATTERN,
        Routes.REPOS,
        Routes.SETTINGS
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (showBottomBar) {
                Column {
                    HorizontalDivider(
                        thickness = Dimens.Hairline,
                        color = MaterialTheme.colorScheme.outlineVariant
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
                        tonalElevation = 0.dp
                    ) {
                        BottomTabs.forEach { tab ->
                            val selected = currentRoute == tab.routePattern
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    if (!selected) {
                                        navController.navigate(tab.navigateRoute) {
                                            popUpTo(navController.graph.findStartDestination().id) {
                                                saveState = true
                                            }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    }
                                },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = stringResource(tab.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = Color.Transparent,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = if (showBottomBar) innerPadding.calculateBottomPadding() else 0.dp),
            enterTransition = {
                if (reducedMotion) {
                    fadeIn(Motion.pageTween(true))
                } else {
                    fadeIn(Motion.pageTween(false)) + slideInVertically(Motion.pageTween(false)) { shiftPx }
                }
            },
            exitTransition = {
                fadeOut(Motion.pageTween(reducedMotion))
            },
            popEnterTransition = {
                fadeIn(Motion.pageTween(reducedMotion))
            },
            popExitTransition = {
                if (reducedMotion) {
                    fadeOut(Motion.pageTween(true))
                } else {
                    fadeOut(Motion.pageTween(false)) + slideOutVertically(Motion.pageTween(false)) { shiftPx }
                }
            }
        ) {
            composable(Routes.SETUP) {
                val vm: SetupViewModel = viewModel(factory = SetupViewModel.factory(container))
                SetupScreen(
                    viewModel = vm,
                    onSetupComplete = {
                        navController.navigate(Routes.browse()) {
                            popUpTo(Routes.SETUP) { inclusive = true }
                        }
                    }
                )
            }

            composable(
                route = Routes.BROWSE_PATTERN,
                arguments = listOf(
                    navArgument("folderId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { entry ->
                val folderId = entry.arguments?.getString("folderId")?.toLongOrNull()
                val vm: BrowseViewModel = viewModel(
                    key = "browse_${folderId ?: "root"}",
                    factory = BrowseViewModel.factory(container, folderId)
                )
                BrowseScreen(
                    viewModel = vm,
                    onOpenSearch = { currentId ->
                        navController.navigate(Routes.search(currentId))
                    },
                    onOpenViewer = { currentFolderId, index ->
                        navController.navigate(Routes.viewerFolder(currentFolderId, index))
                    },
                    onOpenRepos = {
                        navController.navigate(Routes.REPOS) {
                            popUpTo(navController.graph.findStartDestination().id) {
                                saveState = true
                            }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                )
            }

            composable(
                route = Routes.SEARCH_PATTERN,
                arguments = listOf(
                    navArgument("folderId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { entry ->
                val folderId = entry.arguments?.getString("folderId")?.toLongOrNull()
                val vm: SearchViewModel = viewModel(
                    key = "search_${folderId ?: "all"}",
                    factory = SearchViewModel.factory(container, folderId)
                )
                SearchScreen(
                    viewModel = vm,
                    onOpenFolder = { targetFolderId ->
                        navController.navigate(Routes.browse(targetFolderId))
                    },
                    onOpenViewer = { scopeFolderId, query, kind, favoritesOnly, index ->
                        navController.navigate(Routes.viewerSearch(scopeFolderId, query, kind, favoritesOnly, index))
                    }
                )
            }

            composable(Routes.REPOS) {
                val vm: RepoListViewModel = viewModel(factory = RepoListViewModel.factory(container))
                RepoListScreen(
                    viewModel = vm,
                    onAddRepo = { navController.navigate(Routes.repoEdit()) },
                    onOpenDetail = { repoId -> navController.navigate(Routes.repoDetail(repoId)) }
                )
            }

            composable(
                route = Routes.REPO_EDIT_PATTERN,
                arguments = listOf(
                    navArgument("repoId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    }
                )
            ) { entry ->
                val repoId = entry.arguments?.getString("repoId")?.toLongOrNull()
                val vm: RepoEditViewModel = viewModel(
                    key = "repoEdit_${repoId ?: "new"}",
                    factory = RepoEditViewModel.factory(container, repoId)
                )
                RepoEditScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() },
                    onSaved = { savedId ->
                        if (repoId == null) {
                            navController.navigate(Routes.repoDetail(savedId)) {
                                popUpTo(Routes.REPO_EDIT_PATTERN) { inclusive = true }
                            }
                        } else {
                            navController.popBackStack()
                        }
                    }
                )
            }

            composable(
                route = Routes.REPO_DETAIL_PATTERN,
                arguments = listOf(
                    navArgument("repoId") { type = NavType.LongType }
                )
            ) { entry ->
                val repoId = entry.arguments?.getLong("repoId") ?: return@composable
                val vm: RepoDetailViewModel = viewModel(
                    key = "repoDetail_$repoId",
                    factory = RepoDetailViewModel.factory(container, repoId)
                )
                RepoDetailScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() },
                    onEditRepo = { id -> navController.navigate(Routes.repoEdit(id)) }
                )
            }

            composable(Routes.SETTINGS) {
                val vm: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))
                SettingsScreen(viewModel = vm)
            }

            composable(
                route = Routes.VIEWER_PATTERN,
                arguments = listOf(
                    navArgument("source") {
                        type = NavType.StringType
                        defaultValue = Routes.VIEWER_SOURCE_FOLDER
                    },
                    navArgument("folderId") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("query") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("kind") {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                    },
                    navArgument("fav") {
                        type = NavType.BoolType
                        defaultValue = false
                    },
                    navArgument("index") {
                        type = NavType.IntType
                        defaultValue = 0
                    }
                )
            ) { entry ->
                val source = entry.arguments?.getString("source") ?: Routes.VIEWER_SOURCE_FOLDER
                val folderId = entry.arguments?.getString("folderId")?.toLongOrNull()
                val query = entry.arguments?.getString("query")?.let { Uri.decode(it) }
                val kind = entry.arguments?.getString("kind")
                val favoritesOnly = entry.arguments?.getBoolean("fav") ?: false
                val index = entry.arguments?.getInt("index") ?: 0

                val vm: ViewerViewModel = viewModel(
                    factory = ViewerViewModel.factory(container, source, folderId, query, kind, favoritesOnly, index)
                )
                ViewerScreen(
                    viewModel = vm,
                    onNavigateBack = { navController.popBackStack() }
                )
            }
        }
    }
}
