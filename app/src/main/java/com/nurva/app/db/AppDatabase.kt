package com.nurva.app.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.RoomDatabase
import com.nurva.app.db.dao.FavoritesDao
import com.nurva.app.db.obj.Wallpaper
import com.nurva.app.sync.db.*

@Database(
    version = 5,
    autoMigrations = [
        AutoMigration(1, 2),
        AutoMigration(2, 3)
    ],
    entities = [
        Wallpaper::class,
        SyncGroupEntity::class,
        SyncGroupMemberEntity::class,
        SyncDeviceEntity::class,
        SyncWallpaperRevisionEntity::class,
        MosaicTileAssignmentEntity::class,
        SyncThemeEntity::class,
        SyncThemeItemEntity::class,
        SyncScheduleEntity::class,
        SyncOutboxEntity::class,
        NurvaUploadJobEntity::class,
    ]
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun favoritesDao(): FavoritesDao
    abstract fun nurvaSyncDao(): NurvaSyncDao
}
