package com.example.util

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import java.io.File

data class ShareableAppInfo(
    val appName: String,
    val packageName: String,
    val versionName: String,
    val apkPath: String,
    val sizeBytes: Long,
    val icon: Drawable?
) {
    fun toUri(): Uri = Uri.fromFile(File(apkPath))
}

object AppShareHelper {
    /**
     * Lists user-launchable applications via Play-policy compliant <queries> intent filter
     * (without requesting QUERY_ALL_PACKAGES).
     */
    fun loadLaunchableApps(context: Context): List<ShareableAppInfo> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val seenPackages = HashSet<String>()
        val result = mutableListOf<ShareableAppInfo>()
        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (!seenPackages.add(pkg)) continue
            if (pkg == context.packageName) continue
            runCatching {
                val appInfo = ri.activityInfo.applicationInfo
                val sourceDir = appInfo.sourceDir ?: return@runCatching
                val file = File(sourceDir)
                if (!file.exists() || !file.canRead()) return@runCatching
                val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, 0)
                }
                result.add(
                    ShareableAppInfo(
                        appName = ri.loadLabel(pm).toString().ifBlank { pkg },
                        packageName = pkg,
                        versionName = pkgInfo.versionName ?: "1.0",
                        apkPath = sourceDir,
                        sizeBytes = file.length(),
                        icon = ri.loadIcon(pm)
                    )
                )
            }
        }
        return result.sortedBy { it.appName.lowercase() }
    }
}
