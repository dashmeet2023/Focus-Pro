package com.example.lock

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Restores the FocusLockService guard after a device reboot if a Hard Focus Lock
 * session is still active and has not yet expired.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED) return

        val store = FocusLockStore(context)
        val snapshot = store.readLock() ?: return

        if (snapshot.active && snapshot.endTimeWallMillis > System.currentTimeMillis()) {
            if (snapshot.useGuardService) {
                FocusLockService.start(context)
            }
        } else {
            store.clear()
        }
    }
}
