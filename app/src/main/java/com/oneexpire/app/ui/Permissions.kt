package com.oneexpire.app.ui

import android.Manifest
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import com.oneexpire.app.R
import com.oneexpire.app.reminders.Notifications
import com.oneexpire.app.reminders.ReminderScheduler

/** Everything the app may ask for, with how to check it and where to grant it. */
enum class AppPermission(
    val key: String, @StringRes val title: Int, @StringRes val text: Int, @DrawableRes val icon: Int,
    /** Runtime permission to request with a prompt, if there is one. */
    val runtime: String?, private val since: Int,
) {
    NOTIFICATIONS("perm_notifications", R.string.perm_notifications, R.string.perm_notifications_text, R.drawable.ic_bell, "android.permission.POST_NOTIFICATIONS", 0),
    EXACT_ALARM("perm_exact", R.string.perm_exact, R.string.perm_exact_text, R.drawable.ic_alarm, null, 31),
    FULL_SCREEN("perm_fullscreen", R.string.perm_fullscreen, R.string.perm_fullscreen_text, R.drawable.ic_maximize, null, 34),
    CAMERA("perm_camera", R.string.perm_camera, R.string.perm_camera_text, R.drawable.ic_camera, Manifest.permission.CAMERA, 0),
    BATTERY("perm_battery", R.string.perm_battery, R.string.perm_battery_text, R.drawable.ic_battery, null, 0);

    /** False on Android versions where the permission does not exist and is always granted. */
    val applies: Boolean get() = Build.VERSION.SDK_INT >= since

    fun granted(context: Context): Boolean = when (this) {
        NOTIFICATIONS -> Notifications.allowed(context)
        EXACT_ALARM -> ReminderScheduler.canScheduleExact(context)
        FULL_SCREEN -> Build.VERSION.SDK_INT < 34 ||
            context.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
        CAMERA -> ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        BATTERY -> context.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(context.packageName)
    }

    @SuppressLint("InlinedApi")
    fun openSettings(context: Context) {
        val app = Uri.fromParts("package", context.packageName, null)
        val intent = when (this) {
            NOTIFICATIONS -> Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            EXACT_ALARM -> Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, app)
            FULL_SCREEN -> Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, app)
            CAMERA -> Permissions.appSettings(context)
            BATTERY -> Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Permissions.appSettings(context))
        }
    }
}

object Permissions {
    fun appSettings(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
}
