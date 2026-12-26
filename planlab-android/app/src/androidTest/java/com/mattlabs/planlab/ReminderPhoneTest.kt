package com.mattlabs.planlab

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mattlabs.planlab.data.Store
import com.mattlabs.planlab.notify.Reminder
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Asks for the reminder on made-up evenings. */
@RunWith(AndroidJUnit4::class)
class ReminderPhoneTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext
    private val nm = ctx.getSystemService(NotificationManager::class.java)

    /** The reminder on screen, given a moment to appear. */
    private fun shown() = (1..15).firstNotNullOfOrNull { Thread.sleep(200); nm.activeNotifications.firstOrNull { it.id == Reminder.ID } }

    @Test fun it_shows_once_and_only_when_no_mood_is_logged() {
        allow("android.permission.POST_NOTIFICATIONS")
        Store.init(ctx)
        val blank = LocalDate.of(2026, 3, 10); val logged = LocalDate.of(2026, 3, 11)
        Store.set("days/$logged", "date" to "$logged", "mood" to 3)

        Reminder.check(ctx, logged.atTime(20, 40)); assertNull(shown())
        Reminder.check(ctx, blank.atTime(20, 40))
        val n = shown()
        assertNotNull(n); assertEquals("How was today?", n!!.notification.extras.getString("android.title"))
        Reminder.clear(ctx); Reminder.check(ctx, blank.atTime(20, 50)); assertNull(shown())
    }
}
