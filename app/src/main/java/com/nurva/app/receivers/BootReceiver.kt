package com.nurva.app.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.nurva.app.util.Preferences
import com.nurva.app.util.WorkerHelper

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        WorkerHelper.enqueueOrCancelAll(context, Preferences.getWallpaperConfigs(), true)
    }
}
