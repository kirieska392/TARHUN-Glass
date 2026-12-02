package tech.tarhun.glass.engine

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

private const val SamsungHomePackage = "com.sec.android.app.launcher"

data class LauncherCapabilities(
    val packageName: String?,
    val versionName: String?,
    val samsungHome: Boolean,
    val pinSupported: Boolean,
) {
    companion object {
        fun read(context: Context): LauncherCapabilities {
            val manager = context.packageManager
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val launcher = manager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
                ?.activityInfo?.packageName?.takeUnless { it == "android" }
            val samsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true) &&
                launcher == SamsungHomePackage
            val version = launcher?.let {
                try {
                    manager.getPackageInfo(it, 0).versionName
                } catch (_: PackageManager.NameNotFoundException) {
                    null
                }
            }
            return LauncherCapabilities(
                packageName = launcher,
                versionName = version,
                samsungHome = samsung,
                pinSupported = AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported,
            )
        }
    }
}
