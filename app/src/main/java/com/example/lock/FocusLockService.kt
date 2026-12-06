package com.example.lock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.telecom.TelecomManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground guard service that polls foreground app transitions every ~700 ms
 * during an active Hard Focus Lock study session and returns the user to QuietDesk
 * whenever a non-allowlisted app is opened. Keeps phone / emergency calls working.
 */
class FocusLockService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var guardJob: Job? = null
    private lateinit var lockStore: FocusLockStore
    private var lastRelaunchElapsedMs: Long = 0L
    private var lastForegroundPackage: String? = null
    private var lastQueryTime: Long = 0L

    override fun onCreate() {
        super.onCreate()
        lockStore = FocusLockStore(this)
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopGuardAndSelf()
            return START_NOT_STICKY
        }

        val snapshot = lockStore.readLock()
        val nowWall = System.currentTimeMillis()
        if (snapshot == null || !snapshot.active || snapshot.endTimeWallMillis <= nowWall) {
            lockStore.clear()
            stopGuardAndSelf()
            return START_NOT_STICKY
        }

        val remainingSec = ((snapshot.endTimeWallMillis - nowWall) / 1000L).toInt().coerceAtLeast(0)
        startForegroundSafely(buildNotification(remainingSec))
        startGuardLoop()
        return START_STICKY
    }

    private fun startForegroundSafely(notification: Notification) {
        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
        } catch (e: Exception) {
            Log.e(TAG, "Unable to enter foreground for FocusLockService: ${e.message}", e)
            stopSelf()
        }
    }

    private fun startGuardLoop() {
        guardJob?.cancel()
        lastForegroundPackage = null
        lastQueryTime = 0L
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val usageStatsManager = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

        guardJob = serviceScope.launch {
            var lastDisplayedSeconds = -1
            while (isActive) {
                val snapshot = lockStore.readLock()
                val nowWall = System.currentTimeMillis()
                if (snapshot == null || !snapshot.active || snapshot.endTimeWallMillis <= nowWall) {
                    stopGuardAndSelf()
                    break
                }

                val remainingSec = ((snapshot.endTimeWallMillis - nowWall + 999L) / 1000L)
                    .toInt()
                    .coerceAtLeast(0)

                if (remainingSec != lastDisplayedSeconds) {
                    lastDisplayedSeconds = remainingSec
                    notificationManager?.notify(NOTIFICATION_ID, buildNotification(remainingSec))
                }

                if (snapshot.useGuardService &&
                    usageStatsManager != null &&
                    FocusLockPermissions.hasUsageStatsAccess(this@FocusLockService)
                ) {
                    val fgPackage = detectCurrentForegroundPackage(usageStatsManager, nowWall)
                    if (fgPackage != null && !isAllowlistedPackage(fgPackage, snapshot.allowedPackages)) {
                        val nowMonotonic = android.os.SystemClock.elapsedRealtime()
                        if (nowMonotonic - lastRelaunchElapsedMs >= 850L) {
                            lastRelaunchElapsedMs = nowMonotonic
                            relaunchQuietDesk()
                        }
                    }
                }

                delay(POLL_INTERVAL_MS)
            }
        }
    }

    private fun detectCurrentForegroundPackage(
        usageStatsManager: UsageStatsManager,
        nowWall: Long
    ): String? {
        return try {
            val queryStart = if (lastQueryTime == 0L || nowWall < lastQueryTime) {
                nowWall - 10_000L
            } else {
                lastQueryTime
            }
            val events = usageStatsManager.queryEvents(queryStart, nowWall)
            lastQueryTime = nowWall

            val event = UsageEvents.Event()
            var latestPackage: String? = null
            var latestTimestamp = 0L

            while (events.hasNextEvent()) {
                events.getNextEvent(event)
                val isResumed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    event.eventType == UsageEvents.Event.ACTIVITY_RESUMED ||
                        @Suppress("DEPRECATION")
                        event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                } else {
                    @Suppress("DEPRECATION")
                    event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND
                }
                if (isResumed && event.timeStamp >= latestTimestamp && !event.packageName.isNullOrBlank()) {
                    latestTimestamp = event.timeStamp
                    latestPackage = event.packageName
                }
            }
            if (latestPackage != null) {
                lastForegroundPackage = latestPackage
            }
            lastForegroundPackage
        } catch (e: Exception) {
            Log.w(TAG, "Failed querying usage events: ${e.message}")
            lastForegroundPackage
        }
    }

    private fun isAllowlistedPackage(
        pkg: String,
        allowedSnapshotPackages: Set<String>
    ): Boolean {
        if (pkg == packageName) return true
        if (pkg in STATIC_ALLOWLIST) return true
        if (pkg in allowedSnapshotPackages) return true
        val dialerPkg = resolveDefaultDialerPackage()
        if (dialerPkg != null && pkg == dialerPkg) return true
        if (pkg.contains("permissioncontroller", ignoreCase = true)) return true
        return false
    }

    private fun resolveDefaultDialerPackage(): String? {
        return try {
            val telecom = getSystemService(Context.TELECOM_SERVICE) as? TelecomManager
            telecom?.defaultDialerPackage
        } catch (_: Exception) {
            null
        }
    }

    private fun relaunchQuietDesk() {
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Unable to relaunch MainActivity from background: ${e.message}")
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.lock_notification_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.lock_notification_channel_desc)
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(remainingSeconds: Int): Notification {
        val mins = remainingSeconds / 60
        val secs = remainingSeconds % 60
        val timeFormatted = "%02d:%02d".format(mins, secs)

        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val pendingIntent = PendingIntent.getActivity(this, 0, openIntent, pendingFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_focus_lock_notif)
            .setContentTitle(getString(R.string.lock_notification_title, timeFormatted))
            .setContentText(getString(R.string.lock_notification_text))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pendingIntent)
            .build()
    }

    private fun stopGuardAndSelf() {
        guardJob?.cancel()
        guardJob = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        guardJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "FocusLockService"
        private const val CHANNEL_ID = "quietdesk_focus_lock_channel"
        private const val NOTIFICATION_ID = 4109
        private const val POLL_INTERVAL_MS = 700L
        private const val ACTION_STOP = "com.example.lock.ACTION_STOP_FOCUS_LOCK"

        private val STATIC_ALLOWLIST = setOf(
            "com.android.phone",
            "com.android.systemui",
            "android",
            "com.android.permissioncontroller",
            "com.google.android.permissioncontroller",
            "com.android.server.telecom"
        )

        fun start(context: Context) {
            val intent = Intent(context.applicationContext, FocusLockService::class.java)
            try {
                ContextCompat.startForegroundService(context.applicationContext, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start FocusLockService: ${e.message}")
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context.applicationContext, FocusLockService::class.java).apply {
                action = ACTION_STOP
            }
            try {
                context.applicationContext.stopService(intent)
            } catch (_: Exception) {
                // Ignore if service was not running
            }
        }
    }
}
