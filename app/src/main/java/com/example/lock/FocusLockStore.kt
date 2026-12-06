package com.example.lock

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences

data class FocusLockSnapshot(
    val active: Boolean,
    val endTimeWallMillis: Long,
    val totalSeconds: Int,
    val modeName: String,
    val subject: String,
    val pinnedTaskId: String?,
    val pinnedTaskTitle: String?,
    val pinningAcceptedOnce: Boolean,
    val useGuardService: Boolean
)

/**
 * Persists Hard Focus Lock session state synchronously via SharedPreferences.commit()
 * so process death or device reboot never clears an active lock prematurely.
 */
class FocusLockStore(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    @SuppressLint("ApplySharedPref")
    fun saveLock(snapshot: FocusLockSnapshot): Boolean {
        return prefs.edit()
            .putBoolean(KEY_ACTIVE, snapshot.active)
            .putLong(KEY_END_WALL_MS, snapshot.endTimeWallMillis)
            .putInt(KEY_TOTAL_SECONDS, snapshot.totalSeconds)
            .putString(KEY_MODE, snapshot.modeName)
            .putString(KEY_SUBJECT, snapshot.subject)
            .putString(KEY_PINNED_TASK_ID, snapshot.pinnedTaskId)
            .putString(KEY_PINNED_TASK_TITLE, snapshot.pinnedTaskTitle)
            .putBoolean(KEY_PINNING_ACCEPTED, snapshot.pinningAcceptedOnce)
            .putBoolean(KEY_USE_GUARD_SERVICE, snapshot.useGuardService)
            .commit()
    }

    fun readLock(): FocusLockSnapshot? {
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return null
        val endMs = prefs.getLong(KEY_END_WALL_MS, 0L)
        val totalSec = prefs.getInt(KEY_TOTAL_SECONDS, 0)
        if (endMs <= 0L || totalSec <= 0) return null
        return FocusLockSnapshot(
            active = true,
            endTimeWallMillis = endMs,
            totalSeconds = totalSec,
            modeName = prefs.getString(KEY_MODE, "POMODORO") ?: "POMODORO",
            subject = prefs.getString(KEY_SUBJECT, "General Study") ?: "General Study",
            pinnedTaskId = prefs.getString(KEY_PINNED_TASK_ID, null),
            pinnedTaskTitle = prefs.getString(KEY_PINNED_TASK_TITLE, null),
            pinningAcceptedOnce = prefs.getBoolean(KEY_PINNING_ACCEPTED, false),
            useGuardService = prefs.getBoolean(KEY_USE_GUARD_SERVICE, true)
        )
    }

    @SuppressLint("ApplySharedPref")
    fun markPinningAccepted(): Boolean {
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return false
        return prefs.edit()
            .putBoolean(KEY_PINNING_ACCEPTED, true)
            .commit()
    }

    @SuppressLint("ApplySharedPref")
    fun clear(): Boolean {
        return prefs.edit().clear().commit()
    }

    private companion object {
        const val PREFS_NAME = "quietdesk_hard_focus_lock"
        const val KEY_ACTIVE = "active"
        const val KEY_END_WALL_MS = "end_time_wall_ms"
        const val KEY_TOTAL_SECONDS = "total_seconds"
        const val KEY_MODE = "mode_name"
        const val KEY_SUBJECT = "subject"
        const val KEY_PINNED_TASK_ID = "pinned_task_id"
        const val KEY_PINNED_TASK_TITLE = "pinned_task_title"
        const val KEY_PINNING_ACCEPTED = "pinning_accepted_once"
        const val KEY_USE_GUARD_SERVICE = "use_guard_service"
    }
}
