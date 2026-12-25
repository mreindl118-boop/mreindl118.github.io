package com.mattlabs.planlab

import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mattlabs.planlab.core.Checkin
import com.mattlabs.planlab.core.LogBook
import com.mattlabs.planlab.core.Options
import com.mattlabs.planlab.core.num
import com.mattlabs.planlab.core.str
import com.mattlabs.planlab.data.Store
import com.mattlabs.planlab.ui.MainActivity
import java.io.File
import java.time.LocalDateTime
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.BeforeClass
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Logs a made-up day by tapping, and checks that it is saved inside the app. */
@RunWith(AndroidJUnit4::class)
class LogScreenTest {
    companion object {
        // Otherwise the question about notifications covers the screen.
        @BeforeClass @JvmStatic fun setUp() = allow("android.permission.POST_NOTIFICATIONS")
    }

    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private val today = Checkin.day(LocalDateTime.now())
    private fun log() = Store.state.value.log

    private fun tap(text: String) {
        rule.onNode(hasText(text) and hasClickAction()).performScrollTo().performClick()
        rule.waitForIdle()
    }

    @Test fun a_day_is_logged_by_tapping() {
        Store.set(Options.PATH, "taken" to JSONArray("""[{"name":"Tea","amounts":["1 cup","A pot"]}]"""))
        rule.waitForIdle()
        tap("Good")
        assertEquals(4, log().day(today)!!.num("mood"))
        rule.onNode(hasText("Good") and hasClickAction()).assertIsSelected()
        tap("Solid"); assertEquals("Solid", log().day(today)!!.str("food"))
        tap("Tea"); tap("A pot"); assertEquals("A pot", log().on("intake", today).single().str("amt"))
        tap("Lift"); tap("45"); assertEquals(45, log().on("sessions", today).single().num("mins"))
        tap("Remove"); assertEquals(0, log().on("sessions", today).size)

        val file = LogBook.parse(JSONObject(File(rule.activity.filesDir, "checkin.json").readText()))
        assertEquals(4, file.day(today)!!.num("mood"))
        tap("Good"); assertNull(log().day(today)!!.num("mood"))
    }
}
