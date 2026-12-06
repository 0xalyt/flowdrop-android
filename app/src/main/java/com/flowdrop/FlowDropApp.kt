package com.flowdrop

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class FlowDropApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Shelf entries are session-only. Files left by a killed process are private cache orphans.
        ShelfCache.clearStaleCache(cacheDir)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notification_channel_name),
                NotificationManager.IMPORTANCE_MIN
            ).apply { setShowBadge(false) }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_ID = "flowdrop_shelf"
    }
}
