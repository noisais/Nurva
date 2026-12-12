package com.nurva.app.util

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.nurva.app.R

object NurvaNotifications {
    const val CHANNEL_SYNC = "nurva_sync"
    const val CHANNEL_GROUP = "nurva_group"

    fun createChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_SYNC,
                "Wallpaper synchronization",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply { description = "Wallpaper updates, sync retries and offline recovery." }
        )
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_GROUP,
                "Groups and invitations",
                NotificationManager.IMPORTANCE_HIGH
            ).apply { description = "Group invitations, removals and ownership changes." }
        )
    }

    fun showSync(context: Context, title: String, text: String, id: Int = 1001) {
        val notification = NotificationCompat.Builder(context, CHANNEL_SYNC)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }

    fun showGroup(context: Context, title: String, text: String, id: Int = 2001) {
        val notification = NotificationCompat.Builder(context, CHANNEL_GROUP)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(id, notification) }
    }
}
