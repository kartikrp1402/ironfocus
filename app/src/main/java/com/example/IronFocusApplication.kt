package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build

class IronFocusApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        FocusSessionManager.init(this)
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                FocusTimerService.CHANNEL_ID,
                "IronFocus Countdown",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Shows the active deep focus remaining duration."
                setSound(null, null)
                enableVibration(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
}
