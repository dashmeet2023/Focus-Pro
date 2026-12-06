package com.example.lock

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val icon: ImageBitmap?
)

object AllowedAppsProvider {

    const val MAX_ALLOWED_APPS = 5
    private const val ICON_SIZE_PX = 96

    /**
     * Loads user-launchable installed apps suitable as study exceptions during Hard Focus Lock.
     * Excludes QuietDesk itself, Settings apps, and home/launcher apps.
     */
    fun loadSelectableApps(context: Context): List<InstalledAppInfo> {
        val pm = context.packageManager
        val excludedPackages = buildExcludedPackages(context, pm)

        val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = queryActivitiesCompat(pm, launcherIntent)

        val seenPackages = HashSet<String>()
        val result = ArrayList<InstalledAppInfo>()

        for (resolveInfo in activities) {
            val pkg = resolveInfo.activityInfo?.packageName ?: continue
            if (pkg in excludedPackages || !seenPackages.add(pkg)) continue

            val label = runCatching {
                resolveInfo.loadLabel(pm).toString().trim()
            }.getOrNull().takeIf { !it.isNullOrBlank() } ?: pkg

            val iconBitmap = runCatching {
                resolveInfo.loadIcon(pm)
                    ?.toBitmap(width = ICON_SIZE_PX, height = ICON_SIZE_PX)
                    ?.asImageBitmap()
            }.getOrNull()

            result.add(
                InstalledAppInfo(
                    packageName = pkg,
                    label = label,
                    icon = iconBitmap
                )
            )
        }

        return result.sortedBy { it.label.lowercase() }
    }

    /**
     * Resolves display metadata and icons for a specific set of allowed package names
     * (used on the Focus screen during an active locked session).
     */
    fun resolveAllowedApps(context: Context, packageNames: Set<String>): List<InstalledAppInfo> {
        if (packageNames.isEmpty()) return emptyList()
        val pm = context.packageManager
        val result = ArrayList<InstalledAppInfo>(packageNames.size)

        for (pkg in packageNames) {
            if (pm.getLaunchIntentForPackage(pkg) == null) continue
            val appInfo = runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(pkg, 0)
                }
            }.getOrNull() ?: continue

            val label = runCatching {
                pm.getApplicationLabel(appInfo).toString().trim()
            }.getOrNull().takeIf { !it.isNullOrBlank() } ?: pkg

            val iconBitmap = runCatching {
                pm.getApplicationIcon(appInfo)
                    .toBitmap(width = ICON_SIZE_PX, height = ICON_SIZE_PX)
                    .asImageBitmap()
            }.getOrNull()

            result.add(
                InstalledAppInfo(
                    packageName = pkg,
                    label = label,
                    icon = iconBitmap
                )
            )
        }

        return result.sortedBy { it.label.lowercase() }
    }

    /**
     * Launches an allowed app by its package name using its launcher intent.
     */
    fun launchAllowedApp(context: Context, packageName: String): Boolean {
        return try {
            val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun buildExcludedPackages(context: Context, pm: PackageManager): Set<String> {
        val excluded = HashSet<String>()
        excluded.add(context.packageName)
        excluded.add("com.android.settings")

        // Exclude any Settings handler packages
        val settingsIntent = Intent(Settings.ACTION_SETTINGS)
        queryActivitiesCompat(pm, settingsIntent).forEach { info ->
            info.activityInfo?.packageName?.let(excluded::add)
        }

        // Exclude all home / launcher packages
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        queryActivitiesCompat(pm, homeIntent).forEach { info ->
            info.activityInfo?.packageName?.let(excluded::add)
        }

        return excluded
    }

    private fun queryActivitiesCompat(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
}
