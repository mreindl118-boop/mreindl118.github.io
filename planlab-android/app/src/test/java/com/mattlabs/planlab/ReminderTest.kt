package com.mattlabs.planlab

import com.mattlabs.planlab.notify.Reminder
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderTest {
    private val today = LocalDate.of(2026, 3, 10)
    private val yesterday = today.minusDays(1)
    private fun at(time: String) = LocalDateTime.parse("${today}T$time")

    @Test fun it_is_due_once_in_the_evening() {
        assertFalse(Reminder.due(at("20:36"), yesterday))
        assertTrue(Reminder.due(at("20:37"), yesterday)); assertTrue(Reminder.due(at("22:59"), yesterday))
        assertFalse(Reminder.due(at("20:50"), today)); assertFalse(Reminder.due(at("23:00"), yesterday)); assertFalse(Reminder.due(at("03:00"), yesterday))
    }

    @Test fun a_late_alarm_is_kept_and_a_finished_day_moves_to_tomorrow() {
        assertEquals(at("20:37"), Reminder.next(at("09:00"), yesterday))
        assertEquals(at("20:41"), Reminder.next(at("20:40"), yesterday))
        assertEquals(at("20:37").plusDays(1), Reminder.next(at("20:40"), today))
        assertEquals(at("20:37").plusDays(1), Reminder.next(at("23:30"), yesterday))
    }
}
