package com.nurva.app.util

import android.content.Context
import android.net.Uri
import com.nurva.app.R
import com.nurva.app.db.DatabaseHolder
import com.nurva.app.db.obj.BackupFile
import com.nurva.app.ext.toastFromMainThread
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.decodeFromStream
import kotlinx.serialization.json.encodeToStream
import net.youapps.wallpaper_apis.RetrofitHelper

object BackupHelper {
    const val JSON_MIME = "application/json"

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun backupFavorites(uri: Uri, context: Context) {
        try {
            val favorites = DatabaseHolder.Database.favoritesDao().getAll()
            val backupFile = BackupFile(favorites = favorites)
            context.contentResolver.openOutputStream(uri)?.use {
                RetrofitHelper.json.encodeToStream(backupFile, it)
            }
            context.toastFromMainThread(context.getString(R.string.success))
        } catch (e: Exception) {
            context.toastFromMainThread(e.localizedMessage)
        }
    }

    @OptIn(ExperimentalSerializationApi::class)
    suspend fun restoreFavorites(uri: Uri, context: Context) {
        try {
            context.contentResolver.openInputStream(uri)?.use {
                val backupFile = RetrofitHelper.json.decodeFromStream<BackupFile>(it)
                DatabaseHolder.Database.favoritesDao().insertAll(backupFile.favorites)
            }
            context.toastFromMainThread(context.getString(R.string.success))
        } catch (e: Exception) {
            context.toastFromMainThread(e.localizedMessage)
        }
    }
}