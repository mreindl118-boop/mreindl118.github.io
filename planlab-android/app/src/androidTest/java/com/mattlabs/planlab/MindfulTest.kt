package com.mattlabs.planlab

import android.app.NotificationManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mattlabs.planlab.notify.Mindful
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MindfulTest {
    @Test fun the_test_button_sends_one_with_its_own_vibration() {
        allow("android.permission.POST_NOTIFICATIONS")
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val nm = ctx.getSystemService(NotificationManager::class.java)
        assertArrayEquals(Mindful.PATTERN, nm.getNotificationChannel(Mindful.CHANNEL).vibrationPattern)
        Mindful.test(ctx)
        val n = (1..80).firstNotNullOfOrNull { Thread.sleep(500); nm.activeNotifications.firstOrNull { it.id == Mindful.ID } }
        assertNotNull(n); assertEquals(Mindful.CHANNEL, n!!.notification.channelId)
    }
}
