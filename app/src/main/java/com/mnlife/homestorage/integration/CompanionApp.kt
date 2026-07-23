package com.mnlife.homestorage.integration

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Metadata and launch/install helpers for the three companion apps this launcher orchestrates:
 * DAVx5, Just Player and Round Sync.
 */
enum class CompanionApp(
    val packageName: String,
    /** Alternative package names to also treat as "installed". */
    val alternativePackages: List<String>,
    val fdroidId: String,
) {
    DAVX5(
        packageName = "at.bitfire.davdroid",
        alternativePackages = listOf("com.messageconcept.peppermintpay"),
        fdroidId = "at.bitfire.davdroid",
    ),
    JUST_PLAYER(
        packageName = "com.brouken.player",
        alternativePackages = emptyList(),
        fdroidId = "com.brouken.player",
    ),
    ROUND_SYNC(
        packageName = "io.github.x0b.rs",
        alternativePackages = listOf("ca.pkay.rcloneexplorer"),
        fdroidId = "io.github.x0b.rs",
    );

    fun resolveInstalledPackage(context: Context): String? {
        val pm = context.packageManager
        for (candidate in listOf(packageName) + alternativePackages) {
            if (isPackageInstalled(pm, candidate)) return candidate
        }
        return null
    }

    fun isInstalled(context: Context): Boolean = resolveInstalledPackage(context) != null

    /** Launch the app if installed. Returns false when it could not be launched. */
    fun launch(context: Context): Boolean {
        val pkg = resolveInstalledPackage(context) ?: return false
        val intent = context.packageManager.getLaunchIntentForPackage(pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            false
        }
    }

    /** Open the store page (Play Store, falling back to F-Droid web) to install the app. */
    fun openInstallPage(context: Context) {
        val marketUri = Uri.parse("market://details?id=$packageName")
        val marketIntent = Intent(Intent.ACTION_VIEW, marketUri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (marketIntent.resolveActivity(context.packageManager) != null) {
            context.startActivity(marketIntent)
            return
        }
        val fdroidIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://f-droid.org/packages/$fdroidId/")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(fdroidIntent)
    }

    companion object {
        private fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean = try {
            pm.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
