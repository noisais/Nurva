package com.nurva.app.ui.models

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nurva.app.App
import com.nurva.app.R
import com.nurva.app.db.DatabaseHolder
import com.nurva.app.db.DatabaseHolder.Database
import com.nurva.app.db.obj.Wallpaper
import com.nurva.app.enums.ThemeMode
import com.nurva.app.ui.nav.DrawerScreens
import com.nurva.app.util.Either
import com.nurva.app.util.Preferences
import com.nurva.app.util.WallpaperApiWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainModel : ViewModel() {
    private val themeModeIndex = Preferences.getString(
        Preferences.themeModeKey,
        ThemeMode.AUTO.value.toString()
    ).toInt()
    var themeMode by mutableStateOf(ThemeMode.entries[themeModeIndex])

    var currentDestination: DrawerScreens by mutableStateOf(DrawerScreens.Companion.Home)
    var pendingInviteToken by mutableStateOf("")
    private var selectedApi by mutableStateOf<WallpaperApiWrapper?>(null)
    var api: WallpaperApiWrapper
        get() = selectedApi ?: App.defaultApi
        set(value) {
            selectedApi = value
        }

    var wallpapers by mutableStateOf(listOf<Wallpaper>())

    val favWallpapers: StateFlow<List<Wallpaper>> =
        DatabaseHolder.Database.favoritesDao().getFavoritesFlow().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = listOf()
        )

    val recentlyAppliedWallpapers: StateFlow<List<Wallpaper>> =
        DatabaseHolder.Database.favoritesDao().getHistoryFlow().stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = listOf()
        )

    var titleResource by mutableStateOf<Either<Int, String>>(Either.Left(R.string.app_name))
    var page: Int = 1

    private var wallpaperJob: Job? = null
    fun fetchWallpapers(onException: (Exception, WallpaperApiWrapper) -> Unit) {
        wallpaperJob?.cancel()
        wallpaperJob = viewModelScope.launch {
            try {
                val newWallpapers = withContext(Dispatchers.IO) {
                    api.getWallpapers(page)
                }.map { Wallpaper(it) }
                wallpapers = (wallpapers + newWallpapers).distinctBy { it.imgSrc }
                page += 1
            } catch (e: Exception) {
                Log.e(this.javaClass.name, e.toString())
                onException.invoke(e, api)
            }
        }
    }

    fun addToFavorites(wallpaper: Wallpaper) = viewModelScope.launch(Dispatchers.IO) {
        Database.favoritesDao().insert(wallpaper, true, null)
    }

    fun removeFromFavorites(wallpaper: Wallpaper) = viewModelScope.launch(Dispatchers.IO) {
        Database.favoritesDao().removeFromFavorites(wallpaper)
    }

    fun removeRecentlyAppliedWallpaper(wallpaper: Wallpaper) =
        viewModelScope.launch(Dispatchers.IO) {
            Database.favoritesDao().removeFromHistory(wallpaper)
        }

    fun clearWallpapers() {
        wallpapers = listOf()
        page = 1
    }
}
