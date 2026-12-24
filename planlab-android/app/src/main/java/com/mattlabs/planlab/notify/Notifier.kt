package com.mattlabs.planlab.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.mattlabs.planlab.data.Store
import com.mattlabs.planlab.ui.MainActivity
import com.mattlabs.planlab.update.AutoUpdate

/** The app's only notifications are about updates. The daily reminder comes from Claude, not from here. */
object Notifier {
    const val CH_UPDATE = "updates"
    /** planLAB's channels, removed so they don't linger in Android's settings. */
    private val OLD = listOf("nudges", "brief", "today", "breaks", "mind")

    fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_UPDATE, "App updates", NotificationManager.IMPORTANCE_HIGH).apply { description = "When a new version installs or needs a tap" })
        OLD.forEach { nm.deleteNotificationChannel(it) }
    }

    fun allowed(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun openApp(ctx: Context): PendingIntent =
        PendingIntent.getActivity(ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
}

/** After an update, tells Matt it arrived. Starting the process also puts the sync schedule back ([com.mattlabs.planlab.App]). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) AutoUpdate.installed(ctx)
    }
}
