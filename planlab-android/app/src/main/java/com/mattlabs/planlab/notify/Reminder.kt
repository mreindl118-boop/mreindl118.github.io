package com.mattlabs.planlab.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mattlabs.planlab.R
import com.mattlabs.planlab.core.Checkin
import com.mattlabs.planlab.core.num
import com.mattlabs.planlab.data.Store
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * One notification a day at about 8:37 PM, only if no mood is logged. Tapping it opens the log. It is never repeated.
 * Android may deliver it some minutes late, because exact alarms need a permission this isn't worth.
 */
object Reminder {
    const val ID = 910
    val AT: LocalTime = LocalTime.of(20, 37)
    /** Too late to still be useful, such as when the phone was off all evening. */
    private val UNTIL = LocalTime.of(23, 0)
    /** The last date it was dealt with: shown, or not needed. */
    private const val DONE = "reminder_done"
    /** When it was last shown, for the sync report. */
    const val SHOWN = "reminder_shown"

    /** True when today's reminder is still to be dealt with and it is time. */
    fun due(now: LocalDateTime, done: LocalDate?): Boolean =
        now.toLocalTime() >= AT && now.toLocalTime() < UNTIL && done != now.toLocalDate()

    /** When to look next. A reminder that is already due comes a minute from now, so restarting the app can't lose it. */
    fun next(now: LocalDateTime, done: LocalDate?): LocalDateTime = when {
        due(now, done) -> now.plusMinutes(1)
        now.toLocalTime() < AT && done != now.toLocalDate() -> now.toLocalDate().atTime(AT)
        else -> now.toLocalDate().plusDays(1).atTime(AT)
    }

    private fun done(): LocalDate? = Store.prefs().getString(DONE, null)?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    private fun finish(day: LocalDate) = Store.prefs().edit().putString(DONE, "$day").apply()

    /** Sets the alarm. Safe to call often: the new alarm replaces the old one. */
    fun schedule(ctx: Context, now: LocalDateTime = LocalDateTime.now()) {
        // The first evening counts only if the app arrives before the reminder's time.
        if (done() == null) finish(if (now.toLocalTime() < AT) now.toLocalDate().minusDays(1) else now.toLocalDate())
        val at = next(now, done()).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(ctx, ID, Intent(ctx, ReminderReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        ctx.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    /** Shows today's reminder if it is due and no mood is logged. */
    fun check(ctx: Context, now: LocalDateTime = LocalDateTime.now()) {
        if (!due(now, done())) return
        finish(now.toLocalDate())
        val day = Checkin.day(now)
        if (Store.state.value.log.day(day)?.num("mood") != null || !Notifier.allowed(ctx)) return
        val n = NotificationCompat.Builder(ctx, Notifier.CH_CHECKIN).setSmallIcon(R.drawable.ic_stat).setColor(0xFFD6284B.toInt())
            .setContentTitle("How was today?").setContentText("One tap logs it.")
            .setContentIntent(Notifier.openApp(ctx)).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
            // Gone when the day rolls over at 4 AM.
            .setTimeoutAfter(Duration.between(now, day.plusDays(1).atTime(4, 0)).toMillis())
            .build()
        try {
            NotificationManagerCompat.from(ctx).notify(ID, n)
            Store.prefs().edit().putString(SHOWN, "${now.truncatedTo(ChronoUnit.MINUTES)}").apply()
        } catch (_: SecurityException) {}
    }

    /** Opening the app answers the reminder, so it goes away and a late one doesn't pop up over the log. */
    fun opened(ctx: Context) {
        clear(ctx)
        val now = LocalDateTime.now()
        if (due(now, done())) { finish(now.toLocalDate()); schedule(ctx, now) }
    }

    fun clear(ctx: Context) = NotificationManagerCompat.from(ctx).cancel(ID)
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Store.init(ctx)
        Reminder.check(ctx)
        Reminder.schedule(ctx)
    }
}
