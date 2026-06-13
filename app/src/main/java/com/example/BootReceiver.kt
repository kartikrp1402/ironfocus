package com.example

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == "android.intent.action.QUICKBOOT_POWERON") {
            FocusSessionManager.init(context.applicationContext)
            if (FocusSessionManager.isSessionActive.value && FocusSessionManager.remainingSeconds.value > 0) {
                // Restart service to resume lock task countdown
                val serviceIntent = Intent(context, FocusTimerService::class.java).apply {
                    putExtra(FocusTimerService.EXTRA_SECONDS, FocusSessionManager.remainingSeconds.value)
                }
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    context.startForegroundService(serviceIntent)
                } else {
                    context.startService(serviceIntent)
                }

                // Also try to start lock activity directly
                try {
                    val activityIntent = Intent(context, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    context.startActivity(activityIntent)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }
}
