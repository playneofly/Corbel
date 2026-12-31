package com.example.feature.navigation

import android.content.Context
import android.content.res.Configuration
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.example.R
import com.example.core.AppContainer
import com.example.core.ui.components.CorbelLogoMark
import com.example.core.ui.theme.CorbelTheme
import com.example.core.ui.theme.CorbelThemeTokens
import com.example.domain.model.AppLanguage
import com.example.domain.model.AppThemeMode
import com.example.feature.build.BuildConsoleScreen
import com.example.feature.build.PreviewScreen
import com.example.feature.github.GitHubScreen
import com.example.feature.history.HistoryScreen
import com.example.feature.home.HomeScreen
import com.example.feature.projects.NewProjectScreen
import com.example.feature.projects.ProjectsListScreen
import com.example.feature.providers.ProvidersScreen
import com.example.feature.settings.SettingsScreen
import com.example.feature.workspace.WorkspaceScreen
import com.example.feature.workspace.WorkspaceViewModel
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import java.util.Locale

// Type-safe Navigation Compose routes
@Serializable data object RouteHome
@Serializable data object RouteProjects
@Serializable data object RouteNewProject
@Serializable data class RouteWorkspace(val projectId: String)
@Serializable data class RouteHistory(val projectId: String)
@Serializable data class RouteBuildConsole(val projectId: String? = null)
@Serializable data class RoutePreview(val projectId: String? = null)
@Serializable data object RouteProviders
@Serializable data class RouteGitHub(val projectId: String? = null)
@Serializable data object RouteSettings

private data class TopLevelItem(
    val route: Any,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String
)

private val topLevelItems = listOf(
    TopLevelItem(RouteHome, R.string.nav_home, Icons.Filled.Home, Icons.Outlined.Home, "nav_home"),
    TopLevelItem(RouteProjects, R.string.nav_projects, Icons.Filled.Folder, Icons.Outlined.Folder, "nav_projects"),
    TopLevelItem(RouteProviders, R.string.nav_providers, Icons.Filled.Key, Icons.Outlined.Key, "nav_providers"),
    TopLevelItem(RouteGitHub(null), R.string.nav_github, Icons.Filled.CloudSync, Icons.Outlined.CloudSync, "nav_github"),
    TopLevelItem(RouteSettings, R.string.nav_settings, Icons.Filled.Settings, Icons.Outlined.Settings, "nav_settings")
)

@Composable
fun CorbelApp(container: AppContainer) {
    val themeMode by container.secretStore.themeMode
        .collectAsStateWithLifecycle(initialValue = AppThemeMode.DARK)
    val language by container.secretStore.language
        .collectAsStateWithLifecycle(initialValue = AppLanguage.ENGLISH)
    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, language) {
        createLocalizedContext(baseContext, language)
    }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    CompositionLocalProvider(
        LocalContext provides localizedContext,
        LocalLayoutDirection provides layoutDirection
    ) {
        CorbelTheme(themeMode = themeMode, language = language) {
            CorbelRootScaffold(
                container = container,
                themeMode = themeMode,
                language = language
            )
        }
    }
}

private fun createLocalizedContext(base: Context, language: AppLanguage): Context {
    val locale = Locale(language.code)
    val config = Configuration(base.resources.configuration)
    config.setLocale(locale)
    config.setLayoutDirection(locale)
    return base.createConfigurationContext(config)
}

@Composable
private fun CorbelRootScaffold(
    container: AppContainer,
    themeMode: AppThemeMode,
    language: AppLanguage
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentDest = backStack?.destination
    val scope = rememberCoroutineScope()
    val colors = CorbelThemeTokens.colors

    val projects by container.projectRepository.observeProjects()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val providers by container.providerRepository.observeProviders()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val hasGitHubToken by container.gitHubRepository.observeHasToken()
        .collectAsStateWithLifecycle(initialValue = false)

    val showChrome = currentDest?.let { dest ->
        dest.hasRoute<RouteHome>() ||
            dest.hasRoute<RouteProjects>() ||
            dest.hasRoute<RouteProviders>() ||
            dest.hasRoute<RouteSettings>() ||
            (dest.hasRoute<RouteGitHub>() && backStack?.toRoute<RouteGitHub>()?.projectId == null)
    } ?: true

    fun navigateTopLevel(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (showChrome && !useRail) {
                    androidx.compose.foundation.layout.Column {
                        HorizontalDivider(color = colors.border)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp
                        ) {
                            topLevelItems.forEach { item ->
                                val selected = isRouteSelected(currentDest, item.route)
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { navigateTopLevel(item.route) },
                                    modifier = Modifier.testTag(item.tag),
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                            contentDescription = stringResource(item.labelRes)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(item.labelRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = colors.accent,
                                        selectedTextColor = colors.accent,
                                        indicatorColor = colors.accentSubtle,
                                        unselectedIconColor = colors.muted,
                                        unselectedTextColor = colors.muted
                                    )
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (showChrome && useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        header = {
                            CorbelLogoMark(
                                size = 24.dp,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                        }
                    ) {
                        topLevelItems.forEach { item ->
                            val selected = isRouteSelected(currentDest, item.route)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(item.route) },
                                modifier = Modifier.testTag(item.tag),
                                icon = {
                                    Icon(
                                        imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(item.labelRes),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = colors.accent,
                                    selectedTextColor = colors.accent,
                                    indicatorColor = colors.accentSubtle,
                                    unselectedIconColor = colors.muted,
                                    unselectedTextColor = colors.muted
                                )
                            )
                        }
                    }
                    VerticalDivider(color = colors.border)
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = RouteHome,
                        enterTransition = { fadeIn(tween(180)) },
                        exitTransition = { fadeOut(tween(160)) }
                    ) {
                        composable<RouteHome> {
                            HomeScreen(
                                projects = projects,
                                providers = providers,
                                hasGitHubToken = hasGitHubToken,
                                isRtl = language.isRtl,
                                onNewProject = { navController.navigate(RouteNewProject) },
                                onOpenProject = { p -> navController.navigate(RouteWorkspace(p.id)) },
                                onOpenAllProjects = { navigateTopLevel(RouteProjects) },
                                onOpenProviders = { navigateTopLevel(RouteProviders) },
                                onOpenGitHub = { navigateTopLevel(RouteGitHub(null)) },
                                onOpenBuildConsole = { navController.navigate(RouteBuildConsole(null)) },
                                onOpenSettings = { navigateTopLevel(RouteSettings) }
                            )
                        }

                        composable<RouteProjects> {
                            ProjectsListScreen(
                                projects = projects,
                                isRtl = language.isRtl,
                                onNewProject = { navController.navigate(RouteNewProject) },
                                onOpenProject = { p -> navController.navigate(RouteWorkspace(p.id)) },
                                onDeleteProject = { p ->
                                    scope.launch { container.projectRepository.deleteProject(p) }
                                }
                            )
                        }

                        composable<RouteNewProject> {
                            NewProjectScreen(
                                projectRepository = container.projectRepository,
                                gitHubRepository = container.gitHubRepository,
                                hasGitHubToken = hasGitHubToken,
                                onBack = { navController.popBackStack() },
                                onProjectCreated = { created ->
                                    navController.popBackStack()
                                    navController.navigate(RouteWorkspace(created.id))
                                }
                            )
                        }

                        composable<RouteWorkspace> { entry ->
                            val args = entry.toRoute<RouteWorkspace>()
                            val vm: WorkspaceViewModel = viewModel(
                                key = "ws_${args.projectId}",
                                factory = WorkspaceViewModel.factory(args.projectId, container)
                            )
                            WorkspaceScreen(
                                viewModel = vm,
                                onBack = { navController.popBackStack() },
                                onOpenProviders = { navigateTopLevel(RouteProviders) },
                                onOpenHistory = { navController.navigate(RouteHistory(args.projectId)) },
                                onOpenBuildConsole = { navController.navigate(RouteBuildConsole(args.projectId)) },
                                onOpenPreview = { navController.navigate(RoutePreview(args.projectId)) },
                                onOpenGitHubSync = { navController.navigate(RouteGitHub(args.projectId)) }
                            )
                        }

                        composable<RouteHistory> { entry ->
                            val args = entry.toRoute<RouteHistory>()
                            val project = projects.firstOrNull { it.id == args.projectId }
                            if (project != null) {
                                HistoryScreen(
                                    project = project,
                                    projectRepository = container.projectRepository,
                                    isRtl = language.isRtl,
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }

                        composable<RouteBuildConsole> { entry ->
                            val args = entry.toRoute<RouteBuildConsole>()
                            val project = args.projectId?.let { id -> projects.firstOrNull { it.id == id } }
                            BuildConsoleScreen(
                                buildRunner = container.buildRunner,
                                projectName = project?.name,
                                onBack = { navController.popBackStack() },
                                onOpenGitHub = { navController.navigate(RouteGitHub(args.projectId)) }
                            )
                        }

                        composable<RoutePreview> { entry ->
                            val args = entry.toRoute<RoutePreview>()
                            val project = args.projectId?.let { id -> projects.firstOrNull { it.id == id } }
                            PreviewScreen(
                                projectName = project?.name,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable<RouteProviders> {
                            ProvidersScreen(
                                providers = providers,
                                providerRepository = container.providerRepository
                            )
                        }

                        composable<RouteGitHub> { entry ->
                            val args = entry.toRoute<RouteGitHub>()
                            val project = args.projectId?.let { id -> projects.firstOrNull { it.id == id } }
                            GitHubScreen(
                                gitHubRepository = container.gitHubRepository,
                                projectRepository = container.projectRepository,
                                hasToken = hasGitHubToken,
                                activeProject = project,
                                onBack = if (args.projectId != null) ({ navController.popBackStack() }) else null,
                                onProjectImported = { imported ->
                                    if (args.projectId == null) {
                                        navController.navigate(RouteWorkspace(imported.id))
                                    }
                                }
                            )
                        }

                        composable<RouteSettings> {
                            SettingsScreen(
                                themeMode = themeMode,
                                language = language,
                                onSelectTheme = { mode ->
                                    scope.launch { container.secretStore.setThemeMode(mode) }
                                },
                                onSelectLanguage = { lang ->
                                    scope.launch { container.secretStore.setLanguage(lang) }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun isRouteSelected(
    dest: androidx.navigation.NavDestination?,
    route: Any
): Boolean {
    if (dest == null) return false
    return when (route) {
        is RouteHome -> dest.hasRoute<RouteHome>()
        is RouteProjects -> dest.hasRoute<RouteProjects>()
        is RouteProviders -> dest.hasRoute<RouteProviders>()
        is RouteGitHub -> dest.hasRoute<RouteGitHub>()
        is RouteSettings -> dest.hasRoute<RouteSettings>()
        else -> false
    }
}
