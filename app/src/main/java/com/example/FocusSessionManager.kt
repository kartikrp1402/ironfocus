package com.example

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow

object FocusSessionManager {
    private const val PREFS_NAME = "iron_focus_prefs"
    private const val KEY_ACTIVE = "active"
    private const val KEY_END_TIME_MILLIS = "end_time_millis"
    private const val KEY_REMAINING_SECONDS = "remaining_seconds"
    private const val KEY_TOTAL_FOCUS_SECONDS = "total_focus_seconds"
    private const val KEY_COMPLETED_PENDING = "completed_pending"

    private lateinit var prefs: SharedPreferences

    val isSessionActive = MutableStateFlow(false)
    val remainingSeconds = MutableStateFlow(0L)
    val totalFocusSeconds = MutableStateFlow(0L)
    val sessionCompletedPending = MutableStateFlow(false)

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val active = prefs.getBoolean(KEY_ACTIVE, false)
        val totalSecs = prefs.getLong(KEY_TOTAL_FOCUS_SECONDS, 0L)
        val remaining = prefs.getLong(KEY_REMAINING_SECONDS, 0L)
        val completedPending = prefs.getBoolean(KEY_COMPLETED_PENDING, false)

        sessionCompletedPending.value = completedPending

        if (active && remaining > 0) {
            isSessionActive.value = true
            remainingSeconds.value = remaining
            totalFocusSeconds.value = totalSecs
            
            // Recalculate and update the end time from current time to prevent bypass by power cycling/waiting in offline state
            val newEndTime = System.currentTimeMillis() + (remaining * 1000L)
            prefs_edit {
                putLong(KEY_END_TIME_MILLIS, newEndTime)
            }
        } else {
            // Completed naturally (either remaining <= 0 or not active)
            isSessionActive.value = false
            remainingSeconds.value = 0L
            totalFocusSeconds.value = totalSecs
            if (completedPending) {
                sessionCompletedPending.value = true
            }
        }
    }

    fun startSession(context: Context, seconds: Long) {
        val now = System.currentTimeMillis()
        val endTime = now + (seconds * 1000)

        isSessionActive.value = true
        remainingSeconds.value = seconds
        totalFocusSeconds.value = seconds
        sessionCompletedPending.value = false

        prefs_edit {
            putBoolean(KEY_ACTIVE, true)
            putLong(KEY_END_TIME_MILLIS, endTime)
            putLong(KEY_TOTAL_FOCUS_SECONDS, seconds)
            putLong(KEY_REMAINING_SECONDS, seconds)
            putBoolean(KEY_COMPLETED_PENDING, false)
        }

        // Start Foreground Service
        val intent = Intent(context, FocusTimerService::class.java).apply {
            putExtra(FocusTimerService.EXTRA_SECONDS, seconds)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }

    fun updateRemainingSeconds(seconds: Long) {
        remainingSeconds.value = seconds
        prefs_edit {
            putLong(KEY_REMAINING_SECONDS, seconds)
        }
    }

    fun completeSession(context: Context) {
        isSessionActive.value = false
        remainingSeconds.value = 0
        sessionCompletedPending.value = true
        
        prefs_edit {
            putBoolean(KEY_ACTIVE, false)
            putLong(KEY_END_TIME_MILLIS, 0L)
            putLong(KEY_REMAINING_SECONDS, 0L)
            putBoolean(KEY_COMPLETED_PENDING, true)
        }

        // Stop Foreground Service
        context.stopService(Intent(context, FocusTimerService::class.java))
    }

    fun resetSession(context: Context) {
        isSessionActive.value = false
        remainingSeconds.value = 0
        totalFocusSeconds.value = 0
        sessionCompletedPending.value = false

        prefs_edit {
            putBoolean(KEY_ACTIVE, false)
            putLong(KEY_END_TIME_MILLIS, 0L)
            putLong(KEY_REMAINING_SECONDS, 0L)
            putLong(KEY_TOTAL_FOCUS_SECONDS, 0L)
            putBoolean(KEY_COMPLETED_PENDING, false)
        }

        // Stop Foreground Service
        context.stopService(Intent(context, FocusTimerService::class.java))
    }

    fun clearCompletedPending() {
        sessionCompletedPending.value = false
        prefs_edit {
            putBoolean(KEY_COMPLETED_PENDING, false)
        }
    }

    private fun prefs_edit(action: SharedPreferences.Editor.() -> Unit) {
        if (::prefs.isInitialized) {
            val editor = prefs.edit()
            editor.action()
            editor.apply()
        }
    }
}
