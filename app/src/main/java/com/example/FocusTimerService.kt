package com.example

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class FocusTimerService : Service() {

    companion object {
        const val CHANNEL_ID = "iron_focus_countdown_channel"
        const val NOTIFICATION_ID = 8820
        const val EXTRA_SECONDS = "extra_seconds"
    }

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(Dispatchers.Main + serviceJob)
    private var countdownJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val totalSeconds = intent?.getLongExtra(EXTRA_SECONDS, 0L) ?: 0L
        
        // Ensure SharedPreferences the target focus seconds and active state
        val sharedPrefs = getSharedPreferences("iron_focus_prefs", Context.MODE_PRIVATE)
        var endTimeMillis = sharedPrefs.getLong("end_time_millis", 0L)
        if (endTimeMillis == 0L && totalSeconds > 0) {
            endTimeMillis = System.currentTimeMillis() + (totalSeconds * 1000L)
            sharedPrefs.edit()
                .putBoolean("active", true)
                .putLong("end_time_millis", endTimeMillis)
                .putLong("total_focus_seconds", totalSeconds)
                .putLong("remaining_seconds", totalSeconds)
                .apply()
            
            FocusSessionManager.isSessionActive.value = true
            FocusSessionManager.remainingSeconds.value = totalSeconds
            FocusSessionManager.totalFocusSeconds.value = totalSeconds
        } else if (endTimeMillis == 0L) {
            // No valid session details
            stopSelf()
            return START_NOT_STICKY
        }

        // Start Foreground immediately to satisfy Android requirements
        val initialSeconds = maxOf(0L, (endTimeMillis - System.currentTimeMillis()) / 1000L)
        startForeground(NOTIFICATION_ID, buildNotification(initialSeconds))

        // Start counting down
        startCountdown(endTimeMillis)

        return START_STICKY
    }

    private fun startCountdown(endTimeMillis: Long) {
        countdownJob?.cancel()
        countdownJob = serviceScope.launch {
            while (isActive) {
                val currentRemaining = maxOf(0L, (endTimeMillis - System.currentTimeMillis()) / 1000L)
                FocusSessionManager.updateRemainingSeconds(currentRemaining)
                updateNotification(currentRemaining)

                if (currentRemaining <= 0) {
                    // Session complete!
                    onTimerFinished()
                    break
                } else {
                    // Aggressive defense: pull MainActivity back to front every second
                    try {
                        val forceIntent = Intent(this@FocusTimerService, MainActivity::class.java).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                        }
                        startActivity(forceIntent)
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                delay(1000L)
            }
        }
    }

    private fun updateNotification(remaining: Long) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        notificationManager.notify(NOTIFICATION_ID, buildNotification(remaining))
    }

    private fun buildNotification(remainingSeconds: Long): Notification {
        val days = remainingSeconds / 86400
        val hours = (remainingSeconds % 86400) / 3600
        val minutes = (remainingSeconds % 3600) / 60
        val seconds = remainingSeconds % 60
        val timeString = String.format("%02dd:%02dh:%02dm:%02ds", days, hours, minutes, seconds)

        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = "Deep Lock is active. $timeString remaining."

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("IronFocus Protocol Active")
            .setContentText(contentText)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .setFullScreenIntent(pendingIntent, true) // Required to bypass lock tasks/screens on reboot
            .build()
    }

    private fun onTimerFinished() {
        // Play subtle sound
        try {
            val notificationUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            val ringtone = RingtoneManager.getRingtone(applicationContext, notificationUri)
            ringtone?.play()
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Trigger vibration pattern
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vibratorManager = getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vibratorManager?.defaultVibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1))
            } else {
                @Suppress("DEPRECATION")
                val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1))
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }

        // Notify session complete state
        FocusSessionManager.completeSession(this)

        // Relaunch or bring MainActivity to front so complete screen displays
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("session_completed", true)
        }
        startActivity(intent)

        stopSelf()
    }

    override fun onDestroy() {
        countdownJob?.cancel()
        serviceJob.cancel()
        super.onDestroy()
    }
}
