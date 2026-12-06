package com.example.shield

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.Log

/**
 * Integrates directly with Android's NotificationManager Do Not Disturb policy
 * to genuinely silence incoming notifications while studying, restoring the user's
 * previous interruption filter when the focus session ends or pauses.
 */
object DndShieldController {
    private var previousFilter: Int? = null
    private var activatedByQuietDesk: Boolean = false

    fun hasPolicyAccess(context: Context): Boolean {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        return manager.isNotificationPolicyAccessGranted
    }

    fun createPolicyAccessIntent(): Intent {
        return Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun enableStudyDnd(context: Context): Boolean {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        if (!manager.isNotificationPolicyAccessGranted) return false
        return try {
            if (!activatedByQuietDesk) {
                previousFilter = manager.currentInterruptionFilter
            }
            manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)
            activatedByQuietDesk = true
            true
        } catch (e: SecurityException) {
            Log.w("DndShield", "Could not activate DND: ${e.message}")
            false
        }
    }

    fun restoreDnd(context: Context) {
        if (!activatedByQuietDesk) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return
        if (!manager.isNotificationPolicyAccessGranted) {
            activatedByQuietDesk = false
            previousFilter = null
            return
        }
        try {
            val target = previousFilter ?: NotificationManager.INTERRUPTION_FILTER_ALL
            manager.setInterruptionFilter(target)
        } catch (e: SecurityException) {
            Log.w("DndShield", "Could not restore DND: ${e.message}")
        } finally {
            activatedByQuietDesk = false
            previousFilter = null
        }
    }

    fun vibrateGentle(context: Context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator?.vibrate(
                    VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE)
                )
            } else {
                @Suppress("DEPRECATION")
                val vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator?.vibrate(
                        VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE)
                    )
                } else {
                    @Suppress("DEPRECATION")
                    vibrator?.vibrate(180L)
                }
            }
        }
    }
}
