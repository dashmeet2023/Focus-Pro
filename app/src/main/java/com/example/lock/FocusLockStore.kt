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
    val useGuardService: Boolean,
    val allowedPackages: Set<String> = emptySet(),
    val temporarilyUnpinnedForAllowedApp: Boolean = false,
    val activeRoomCode: String? = null
)

/**
 * Persists Hard Focus Lock session state and local allowed-apps configuration synchronously
 * via SharedPreferences.commit() so process death or device reboot never loses state.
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
            .putStringSet(KEY_SNAPSHOT_ALLOWED_PACKAGES, HashSet(snapshot.allowedPackages))
            .putBoolean(KEY_TEMP_UNPINNED_FOR_ALLOWED_APP, snapshot.temporarilyUnpinnedForAllowedApp)
            .putString(KEY_ACTIVE_ROOM_CODE, snapshot.activeRoomCode)
            .commit()
    }

    fun readLock(): FocusLockSnapshot? {
        if (!prefs.getBoolean(KEY_ACTIVE, false)) return null
        val endMs = prefs.getLong(KEY_END_WALL_MS, 0L)
        val totalSec = prefs.getInt(KEY_TOTAL_SECONDS, 0)
        if (endMs <= 0L || totalSec <= 0) return null
        val allowed = prefs.getStringSet(KEY_SNAPSHOT_ALLOWED_PACKAGES, emptySet())
            ?.toSet()
            .orEmpty()
        return FocusLockSnapshot(
            active = true,
            endTimeWallMillis = endMs,
            totalSeconds = totalSec,
            modeName = prefs.getString(KEY_MODE, "POMODORO") ?: "POMODORO",
            subject = prefs.getString(KEY_SUBJECT, "General Study") ?: "General Study",
            pinnedTaskId = prefs.getString(KEY_PINNED_TASK_ID, null),
            pinnedTaskTitle = prefs.getString(KEY_PINNED_TASK_TITLE, null),
            pinningAcceptedOnce = prefs.getBoolean(KEY_PINNING_ACCEPTED, false),
            useGuardService = prefs.getBoolean(KEY_USE_GUARD_SERVICE, true),
            allowedPackages = allowed,
            temporarilyUnpinnedForAllowedApp = prefs.getBoolean(KEY_TEMP_UNPINNED_FOR_ALLOWED_APP, false),
            activeRoomCode = prefs.getString(KEY_ACTIVE_ROOM_CODE, null)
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
    fun setTemporarilyUnpinnedForAllowedApp(unpinned: Boolean): Boolean {
        if (unpinned && !prefs.getBoolean(KEY_ACTIVE, false)) return false
        return prefs.edit()
            .putBoolean(KEY_TEMP_UNPINNED_FOR_ALLOWED_APP, unpinned)
            .commit()
    }

    fun readConfiguredAllowedApps(): Set<String> {
        return prefs.getStringSet(KEY_CONFIGURED_ALLOWED_APPS, emptySet())
            ?.take(AllowedAppsProvider.MAX_ALLOWED_APPS)
            ?.toSet()
            .orEmpty()
    }

    @SuppressLint("ApplySharedPref")
    fun saveConfiguredAllowedApps(packages: Set<String>): Boolean {
        val bounded = packages.take(AllowedAppsProvider.MAX_ALLOWED_APPS)
        return prefs.edit()
            .putStringSet(KEY_CONFIGURED_ALLOWED_APPS, HashSet(bounded))
            .commit()
    }

    /**
     * Clears only the active lock session state, preserving the user's locally saved
     * Allowed Apps configuration for future sessions.
     */
    @SuppressLint("ApplySharedPref")
    fun clear(): Boolean {
        return prefs.edit()
            .remove(KEY_ACTIVE)
            .remove(KEY_END_WALL_MS)
            .remove(KEY_TOTAL_SECONDS)
            .remove(KEY_MODE)
            .remove(KEY_SUBJECT)
            .remove(KEY_PINNED_TASK_ID)
            .remove(KEY_PINNED_TASK_TITLE)
            .remove(KEY_PINNING_ACCEPTED)
            .remove(KEY_USE_GUARD_SERVICE)
            .remove(KEY_SNAPSHOT_ALLOWED_PACKAGES)
            .remove(KEY_TEMP_UNPINNED_FOR_ALLOWED_APP)
            .remove(KEY_ACTIVE_ROOM_CODE)
            .commit()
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
        const val KEY_SNAPSHOT_ALLOWED_PACKAGES = "snapshot_allowed_packages"
        const val KEY_TEMP_UNPINNED_FOR_ALLOWED_APP = "temporarily_unpinned_for_allowed_app"
        const val KEY_ACTIVE_ROOM_CODE = "active_room_code"
        const val KEY_CONFIGURED_ALLOWED_APPS = "configured_allowed_apps"
    }
}
