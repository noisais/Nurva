package com.nurva.app.ui.components

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.nurva.app.R
import com.nurva.app.db.DatabaseHolder
import com.nurva.app.db.obj.Wallpaper
import com.nurva.app.enums.WallpaperTarget
import com.nurva.app.ui.components.dialogs.ListDialog
import com.nurva.app.ui.models.WallpaperHelperModel
import com.nurva.app.util.Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ApplyWallpaperDialog(
    wallpaper: Wallpaper,
    bitmap: Bitmap,
    wallpaperHelperModel: WallpaperHelperModel,
    onDismissRequest: () -> Unit,
    applyFilter: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    ListDialog(
        title = stringResource(R.string.set_wallpaper),
        items = listOf(
            stringResource(R.string.both),
            stringResource(R.string.home),
            stringResource(R.string.lockscreen),
            stringResource(id = R.string.set_with)
        ),
        onDismissRequest = onDismissRequest,
        onClick = { index ->
            scope.launch(Dispatchers.IO) {
                if (Preferences.getBoolean(Preferences.wallpaperHistory, true)) {
                    DatabaseHolder.Database.favoritesDao()
                        .insert(wallpaper, null, true)
                }
                withContext(Dispatchers.Main) {
                    if (index == 3) {
                        wallpaperHelperModel.setWallpaperWith(context, bitmap)
                    } else {
                        if (applyFilter) {
                            wallpaperHelperModel.setWallpaperWithFilter(bitmap, WallpaperTarget.entries[index])
                        } else {
                            wallpaperHelperModel.setWallpaper(bitmap, WallpaperTarget.entries[index])
                        }
                    }
                    onDismissRequest.invoke()
                }
            }
        }
    )
}