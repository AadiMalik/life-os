package com.lifeos.app.data.reminders

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.provider.Settings

/** Android 13+ asks before an app may show notifications; older phones allow them by default. */
object NotificationPermission {
    const val NAME = Manifest.permission.POST_NOTIFICATIONS

    fun needsAsking(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    /** After two refusals Android stops showing the question; the user must then use Settings. */
    fun canAskAgain(context: Context): Boolean {
        val activity = context.findActivity() ?: return false
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && activity.shouldShowRequestPermissionRationale(NAME)
    }

    fun openSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }

    private tailrec fun Context.findActivity(): Activity? = when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }
}
