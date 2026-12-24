package com.mattlabs.planlab

import com.mattlabs.planlab.core.Checkin
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class CheckinTest {
    private fun at(s: String) = LocalDateTime.parse(s)

    @Test fun a_face_carries_the_mood_and_the_day() =
        assertEquals("${Checkin.PAGE}#mood-4-2026-12-24", Checkin.url(4, at("2026-12-24T14:00")))

    @Test fun the_day_rolls_over_at_4am() {
        assertEquals("${Checkin.PAGE}#mood-2-2026-12-31", Checkin.url(2, at("2027-01-01T03:59")))
        assertEquals("${Checkin.PAGE}#mood-2-2027-01-01", Checkin.url(2, at("2027-01-01T04:00")))
    }

    @Test fun no_mood_just_opens_the_page() {
        assertEquals(Checkin.PAGE, Checkin.url(null, at("2026-12-24T14:00")))
        assertEquals(Checkin.PAGE, Checkin.url(0, at("2026-12-24T14:00")))
    }
}
