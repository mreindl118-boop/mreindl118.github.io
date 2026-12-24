package com.mattlabs.planlab

import com.mattlabs.planlab.health.*
import java.time.Instant
import java.time.ZoneId
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HourlyTest {
    private val ny = ZoneId.of("America/New_York")
    private fun t(s: String) = Instant.parse(s)
    private fun span(a: String, b: String) = Span(t(a), t(b))
    private val none: (String) -> JSONObject? = { null }

    private fun read(from: String = "2026-12-23T05:00:00Z", to: String = "2026-12-24T19:20:00Z", hours: Map<Instant, HourReading> = emptyMap(),
                     sleep: List<SleepSpan>? = emptyList(), workouts: List<Workout>? = emptyList()) = HourlyRead(t(from), t(to), hours, sleep, workouts)
    private fun months(r: HourlyRead, old: (String) -> JSONObject? = none) = Hourly.months(r, ny, t("2026-12-24T19:20:00Z"), old)
    /** Goes through text, as it does on the way to and from GitHub. */
    private fun again(d: JSONObject) = JSONObject(d.toString())
    private fun cells(doc: JSONObject, table: String): List<Map<String, Any?>> {
        val o = doc.getJSONObject(table); val c = o.getJSONArray("columns"); val r = o.getJSONArray("rows")
        return (0 until r.length()).map { i -> (0 until c.length()).associate { c.getString(it) to r.getJSONArray(i).let { a -> if (a.isNull(it)) null else a.get(it) } } }
    }
    private val lift = Workout("w1", "strength training", span("2026-12-24T01:30:00Z", "2026-12-24T02:20:00Z"), "auto-detected", "app", 400.0, 310.4, 1.609344, 111.6, 140.0)

    @Test fun missing_is_null_and_zero_is_zero() {
        val d = months(read(hours = mapOf(t("2026-12-24T14:00:00Z") to HourReading(hrAvg = 71.6, steps = 0.0), t("2026-12-24T15:00:00Z") to HourReading()))).getValue("2026-12")
        val h = cells(d, "hours")
        assertEquals(1, h.size)
        assertEquals(9, h[0]["hour"]); assertEquals("2026-12-24", h[0]["date"]); assertEquals(72, h[0]["hr_avg"]); assertEquals(0, h[0]["steps"])
        assertEquals(null, h[0]["total_kcal"]); assertEquals(null, h[0]["asleep_min"])
    }

    @Test fun sleep_is_split_over_hours_and_overlaps_count_once() {
        val s = SleepSpan(span("2026-12-24T04:10:00Z", "2026-12-24T07:30:00Z"), listOf(span("2026-12-24T04:10:00Z", "2026-12-24T06:00:00Z")))
        val h = cells(months(read(sleep = listOf(s, s))).getValue("2026-12"), "hours").associateBy { it["hour"] }
        assertEquals(50, h.getValue(23)["asleep_min"]); assertEquals(60, h.getValue(0)["asleep_min"])
        assertEquals(0, h.getValue(1)["asleep_min"]); assertEquals(0, h.getValue(2)["asleep_min"]); assertEquals(4, h.size)
    }

    @Test fun workouts_have_a_row_and_minutes_in_each_hour() {
        val d = months(read(workouts = listOf(lift))).getValue("2026-12")
        val w = cells(d, "workouts").single()
        assertEquals("2026-12-23 20:30", w["start"]); assertEquals(50, w["active_min"]); assertEquals(1, w["distance_mi"]); assertEquals(112, w["avg_hr"])
        assertEquals(listOf(30, 20), cells(d, "hours").map { it["workout_min"] })
    }

    @Test fun same_data_again_uploads_nothing() {
        val r = read(hours = mapOf(t("2026-12-24T14:00:00Z") to HourReading(71.6, 90.0, 12.0, 3.0, 80.25)), workouts = listOf(lift))
        val saved = again(months(r).getValue("2026-12"))
        assertTrue(months(r) { saved }.isEmpty())
    }

    @Test fun failed_reads_never_erase_saved_data() {
        val h = t("2026-12-24T14:00:00Z")
        val saved = again(months(read(hours = mapOf(h to HourReading(hrAvg = 70.0, steps = 10.0)), workouts = listOf(lift))).getValue("2026-12"))
        assertTrue(months(read(sleep = null, workouts = null)) { saved }.isEmpty())
        val d = months(read(hours = mapOf(h to HourReading(steps = 25.0)), sleep = null, workouts = null)) { saved }.getValue("2026-12")
        val row = cells(d, "hours").last()
        assertEquals(70, row["hr_avg"]); assertEquals(25, row["steps"]); assertEquals(1, cells(d, "workouts").size)
    }

    @Test fun a_deleted_workout_goes_away_but_older_ones_stay() {
        val old = lift.copy(id = "old", span = span("2026-12-10T15:00:00Z", "2026-12-10T16:00:00Z"))
        val saved = again(months(read(from = "2026-12-01T05:00:00Z", workouts = listOf(lift, old))).getValue("2026-12"))
        val d = months(read(workouts = emptyList())) { saved }.getValue("2026-12")
        assertEquals(listOf<Any?>("old"), cells(d, "workouts").map { it["id"] })
    }

    @Test fun months_split_on_the_local_date() {
        val m = months(read(from = "2026-11-30T05:00:00Z", hours = mapOf(t("2026-12-01T04:00:00Z") to HourReading(steps = 1.0), t("2026-12-01T05:00:00Z") to HourReading(steps = 2.0))))
        assertEquals(setOf("2026-11", "2026-12"), m.keys)
        assertEquals(23, cells(m.getValue("2026-11"), "hours").single()["hour"])
    }

    @Test fun the_repeated_hour_in_autumn_keeps_both_rows() {
        val h = cells(months(read(from = "2026-11-01T04:00:00Z", to = "2026-11-02T04:00:00Z",
            hours = mapOf(t("2026-11-01T05:00:00Z") to HourReading(steps = 1.0), t("2026-11-01T06:00:00Z") to HourReading(steps = 2.0)))).getValue("2026-11"), "hours")
        assertEquals(listOf<Any?>(1, 1), h.map { it["hour"] }); assertEquals(listOf<Any?>(1, 2), h.map { it["steps"] })
    }
}
