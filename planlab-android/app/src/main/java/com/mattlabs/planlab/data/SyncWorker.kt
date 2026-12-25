package com.mattlabs.planlab.data

import android.content.Context
import android.os.Build
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.mattlabs.planlab.update.AutoUpdate
import com.mattlabs.planlab.widget.CheckinWidget
import java.util.concurrent.TimeUnit

/**
 * Every 2 hours: sync, then look for an update. Also carries the syncs started from the screen, because Android can freeze
 * the app halfway through one as soon as Matt leaves it. Keep this class name: phones have it scheduled already.
 */
class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        Store.init(applicationContext)
        return when (inputData.getString(WHAT)) {
            LOG -> if (Store.syncLog() || runAttemptCount >= 5) Result.success() else Result.retry()
            OPENED -> { Store.sync(inputData.getBoolean(MANUAL, false)); Result.success() }
            else -> {
                Store.sync()
                // The widget's highlighted face belongs to one day, so redraw it as days pass.
                runCatching { CheckinWidget().updateAll(applicationContext) }
                AutoUpdate.check(applicationContext)
                Result.success()
            }
        }
    }

    companion object {
        private const val WHAT = "what"
        private const val LOG = "log"
        private const val OPENED = "opened"
        private const val MANUAL = "manual"
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedulePeriodic(ctx: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(2, TimeUnit.HOURS).setConstraints(online).build()
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork("refresh", ExistingPeriodicWorkPolicy.KEEP, req)
        }

        fun now(ctx: Context, manual: Boolean = false) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).setInputData(workDataOf(WHAT to OPENED, MANUAL to manual))
            // Before Android 12 this would need a notification of its own.
            if (Build.VERSION.SDK_INT >= 31) req.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            WorkManager.getInstance(ctx).enqueueUniqueWork("sync-now", if (manual) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, req.build())
        }

        /** A few seconds after the last tap, so a run of taps is one upload. */
        fun logSoon(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).setInitialDelay(10, TimeUnit.SECONDS).setInputData(workDataOf(WHAT to LOG)).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("push", ExistingWorkPolicy.REPLACE, req)
        }
    }
}
