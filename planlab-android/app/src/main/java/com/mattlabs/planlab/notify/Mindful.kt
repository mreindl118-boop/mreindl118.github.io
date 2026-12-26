package com.mattlabs.planlab.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mattlabs.planlab.R
import java.util.concurrent.TimeUnit

/** A mindful check-in with its own vibration. Only the test button sends one: nothing is scheduled. */
object Mindful {
    const val ID = 911
    const val DELAY_SECONDS = 10L
    /** Android fixes a channel's vibration when it is made, so a new pattern needs a new id. */
    const val CHANNEL = "mindful1"
    /** Wait, then two short buzzes and a long one, in milliseconds. */
    val PATTERN = longArrayOf(0, 90, 140, 90, 140, 500)

    fun channel(ctx: Context) = ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CHANNEL, "Mindful check-in", NotificationManager.IMPORTANCE_HIGH).apply {
            description = "Two short buzzes and a long one"
            enableVibration(true)
            vibrationPattern = PATTERN
        })

    /** Sends one a few seconds from now, so there is time to lock the phone. */
    fun test(ctx: Context) {
        val req = OneTimeWorkRequestBuilder<MindfulWorker>().setInitialDelay(DELAY_SECONDS, TimeUnit.SECONDS).build()
        WorkManager.getInstance(ctx).enqueueUniqueWork("mindful-test", ExistingWorkPolicy.REPLACE, req)
    }

    fun show(ctx: Context) {
        if (!Notifier.allowed(ctx)) return
        // "Mindful" stays in the title, so an app that passes notifications to a band can tell this one apart.
        val n = NotificationCompat.Builder(ctx, CHANNEL).setSmallIcon(R.drawable.ic_stat).setColor(0xFFD6284B.toInt())
            .setContentTitle("Mindful check-in").setContentText("One slow breath. What do you notice right now?")
            .setContentIntent(Notifier.openApp(ctx)).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER).build()
        try { NotificationManagerCompat.from(ctx).notify(ID, n) } catch (_: SecurityException) {}
    }
}

class MindfulWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result { Mindful.show(applicationContext); return Result.success() }
}
