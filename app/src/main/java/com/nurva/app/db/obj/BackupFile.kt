package com.nurva.app.db.obj

import kotlinx.serialization.Serializable

@Serializable
data class BackupFile(
    val favorites: List<Wallpaper> = emptyList()
)
