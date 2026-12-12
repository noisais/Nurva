package com.nurva.app.ui.nav

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nurva.app.ui.models.MainModel
import com.nurva.app.util.Either
import com.nurva.app.ui.pages.AboutPage
import com.nurva.app.ui.pages.FavoritesPage
import com.nurva.app.ui.pages.HistoryPage
import com.nurva.app.ui.pages.NurvaExplorePage
import com.nurva.app.ui.pages.NurvaHomePage
import com.nurva.app.ui.pages.NurvaLibraryPage
import com.nurva.app.ui.pages.NurvaSyncPage
import com.nurva.app.ui.pages.SettingsPage
import com.nurva.app.ui.pages.WallpaperPage
import com.nurva.app.util.Preferences

@Composable
fun AppNavHost(
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    startDestination: String = DrawerScreens.Companion.Home.route,
    viewModel: MainModel
) {
    NavHost(
        modifier = modifier,
        navController = navController,
        startDestination = startDestination
    ) {
        composable(DrawerScreens.Companion.Home.route) {
            viewModel.titleResource = DrawerScreens.Companion.Home.title
            NurvaHomePage(
                onOpenGroups = { navController.navigate(DrawerScreens.Companion.Groups.route) },
                onExplore = { navController.navigate(DrawerScreens.Companion.Explore.route) },
                onLibrary = { navController.navigate(DrawerScreens.Companion.Library.route) }
            )
        }
        composable(DrawerScreens.Companion.Groups.route) {
            viewModel.titleResource = DrawerScreens.Companion.Groups.title
            NurvaSyncPage(
                viewModel = viewModel,
                onBrowseWallpapers = { navController.navigate(DrawerScreens.Companion.Explore.route) }
            )
        }
        composable(DrawerScreens.Companion.Explore.route) {
            viewModel.titleResource = DrawerScreens.Companion.Explore.title
            NurvaExplorePage(viewModel)
        }
        composable(DrawerScreens.Companion.Library.route) {
            viewModel.titleResource = DrawerScreens.Companion.Library.title
            NurvaLibraryPage(viewModel)
        }
        composable(DrawerScreens.Companion.Settings.route) {
            viewModel.titleResource = DrawerScreens.Companion.Settings.title
            SettingsPage(
                viewModel = viewModel,
                onManageAccount = { navController.navigate(DrawerScreens.Companion.Groups.route) },
                onAbout = { navController.navigate(DrawerScreens.Companion.About.route) }
            )
        }
        composable(DrawerScreens.Companion.About.route) {
            viewModel.titleResource = DrawerScreens.Companion.About.title
            AboutPage()
        }

        // Keep old saved routes valid; source browsing now lives in the Explore tab.
        DrawerScreens.apiRoutes.forEach { route ->
            composable(route) {
                val api = remember(route) { Preferences.getApiByRoute(route) }
                viewModel.titleResource = Either.Right(api.name)
                viewModel.api = api
                WallpaperPage(viewModel)
            }
        }
        composable("favorites") { FavoritesPage(viewModel) }
        composable("history") { HistoryPage(viewModel) }
    }
}
