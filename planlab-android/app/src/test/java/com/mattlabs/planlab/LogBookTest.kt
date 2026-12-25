package com.mattlabs.planlab

import com.mattlabs.planlab.core.Checkin
import com.mattlabs.planlab.core.LogBook
import com.mattlabs.planlab.core.Options
import com.mattlabs.planlab.core.num
import com.mattlabs.planlab.core.str
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Everything logged here is made up. */
class LogBookTest {
    private val d = LocalDate.of(2026, 3, 10)
    private fun again(b: LogBook) = LogBook.parse(JSONObject(b.toJson().toString()))
    private fun dose(s: String, t: String?, amt: String = "", date: LocalDate = d) = mapOf("date" to "$date", "s" to s, "t" to t, "amt" to amt)

    @Test fun it_reads_back_what_it_saved() {
        val b = LogBook().set("days/$d", mapOf("mood" to 4, "note" to null), 1L).set("sessions/a", mapOf("date" to "$d", "type" to "walk"), 2L).remove("sessions/a", 3L)
        assertTrue(again(b).same(b))
        assertEquals(4, again(b).day(d)!!.num("mood")); assertEquals(null, again(b).day(d)!!.str("note"))
        assertTrue(again(b).list("sessions").isEmpty())
    }

    @Test fun merging_keeps_fields_from_both_copies_and_the_later_change_wins() {
        val page = LogBook().set("days/$d", mapOf("mood" to 2, "food" to "Okay"), 10L)
        val phone = LogBook().set("days/$d", mapOf("mood" to 5), 20L)
        for (m in listOf(page.merge(phone), phone.merge(page))) { assertEquals(5, m.day(d)!!.num("mood")); assertEquals("Okay", m.day(d)!!.str("food")) }
    }

    @Test fun a_cleared_field_and_a_removed_entry_stay_gone() {
        val old = LogBook().set("days/$d", mapOf("mood" to 2), 10L).set("intake/x", dose("Other", null), 10L)
        val new = old.set("days/$d", mapOf("mood" to null), 20L).remove("intake/x", 20L)
        val m = old.merge(new)
        assertEquals(null, m.day(d)!!.num("mood")); assertTrue(m.list("intake").isEmpty())
        assertFalse(m.same(old)); assertTrue(m.same(new))
    }

    @Test(expected = Exception::class) fun a_file_that_is_not_a_log_is_an_error() { LogBook.parse(JSONObject("{}")) }

    @Test fun the_day_rolls_over_at_4am() {
        assertEquals(LocalDate.of(2026, 12, 31), Checkin.day(LocalDateTime.parse("2027-01-01T03:59")))
        assertEquals(LocalDate.of(2027, 1, 1), Checkin.day(LocalDateTime.parse("2027-01-01T04:00")))
        val z = ZoneId.of("UTC")
        assertEquals("2026-03-11T01:30:00Z", Checkin.at(d, LocalTime.of(1, 30), z).toString()); assertEquals("2026-03-10T09:00:00Z", Checkin.at(d, LocalTime.of(9, 0), z).toString())
    }

    private val options = LogBook().set(Options.PATH, mapOf(
        "taken" to JSONArray("""[{"name":"Tea","amounts":["1 cup","A pot"]},{"name":"Coffee"},{"name":"Cocoa"}]"""), "course" to "Vitamin",
        "mixes" to JSONArray("""[{"names":["Tea","Coffee","Cocoa"],"say":"together keep you up."}]"""),
        "during" to JSONArray("""[{"name":"Tea","amount":"A pot","say":"That is a lot of tea."}]"""),
    ), 1L)

    @Test fun a_mix_is_flagged_within_a_day() {
        val one = options.set("intake/a", dose("Tea", "2026-03-10T20:00:00Z"), 1L)
        assertEquals("", Checkin.warning(one, d))
        val b = one.set("intake/b", dose("Coffee", "2026-03-11T14:00:00Z", date = d.plusDays(1)), 2L)
        assertEquals("Tea and Coffee together keep you up.", Checkin.warning(b, d)); assertEquals(Checkin.warning(b, d), Checkin.warning(b, d.plusDays(1)))
        assertEquals("", Checkin.warning(b, d.plusDays(3)))
        assertEquals("", Checkin.warning(one.set("intake/b", dose("Coffee", "2026-03-12T14:00:00Z", date = d.plusDays(2)), 2L), d))
    }

    @Test fun an_amount_is_flagged_only_while_the_course_is_on() {
        val b = options.set("intake/a", dose("Tea", null, "A pot"), 1L)
        assertEquals("", Checkin.warning(b, d))
        assertEquals("That is a lot of tea.", Checkin.warning(b.set("courses/2026-03-01", mapOf("date" to "2026-03-01", "on" to true), 1L), d))
        assertEquals("", Checkin.warning(b.set("courses/2026-03-11", mapOf("date" to "2026-03-11", "on" to true), 1L), d))
    }

    @Test fun the_choices_survive_saving_and_are_empty_without_a_list() {
        val o = Options.of(again(options))
        assertEquals(mapOf("Tea" to listOf("1 cup", "A pot"), "Coffee" to emptyList(), "Cocoa" to emptyList()), o.taken); assertEquals("Vitamin", o.course)
        assertTrue(Options.of(LogBook()).taken.isEmpty())
    }

    @Test fun a_day_counts_as_logged_from_any_entry() {
        assertFalse(Checkin.logged(LogBook(), d))
        assertTrue(Checkin.logged(LogBook().set("days/$d", mapOf("energy" to 1), 1L), d))
        assertTrue(Checkin.logged(LogBook().set("sessions/a", mapOf("date" to "$d", "type" to "walk"), 1L), d))
        assertFalse(Checkin.logged(LogBook().set("days/$d", mapOf("mood" to null, "note" to ""), 1L), d))
    }
}
