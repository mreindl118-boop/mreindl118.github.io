package com.mattlabs.planlab.health

import java.time.Duration
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.round
import org.json.JSONArray
import org.json.JSONObject

data class Span(val start: Instant, val end: Instant)

/** What Health Connect measured in one hour. Null means "no reading", which is not the same as zero. */
data class HourReading(
    val hrAvg: Double? = null, val hrMax: Double? = null, val steps: Double? = null,
    val activeKcal: Double? = null, val totalKcal: Double? = null,
)

/** [asleep] leaves out time awake. Time inside [span] but not in [asleep] counts as awake in bed. */
data class SleepSpan(val span: Span, val asleep: List<Span>)

data class Workout(
    val id: String, val type: String, val span: Span, val recorded: String, val source: String,
    val steps: Double? = null, val calories: Double? = null, val distanceKm: Double? = null,
    val hrAvg: Double? = null, val hrMax: Double? = null, val notes: String = "",
)

/** [sleep] and [workouts] are null when that read failed, so a failure never looks like "none". */
data class HourlyRead(
    val from: Instant, val to: Instant, val hours: Map<Instant, HourReading>,
    val sleep: List<SleepSpan>?, val workouts: List<Workout>?,
)

/**
 * Hour-by-hour rows and workouts as one JSON file per month, so no file grows without limit.
 * Times are local unless the column ends in _utc. A null cell means no reading.
 */
object Hourly {
    val HOURS = listOf("date", "hour", "hr_avg", "hr_max", "steps", "active_kcal", "total_kcal", "asleep_min", "workout_min", "start_utc")
    val WORKOUTS = listOf("date", "type", "start", "end", "active_min", "steps", "calories", "distance_mi", "avg_hr", "max_hr", "recorded", "source", "notes", "id", "start_utc")

    private val DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd")
    private val LOCAL = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private const val HOUR = 3_600_000L

    /** Months to upload, keyed like "2026-12". [existing] returns the saved month, or null when there is none. */
    fun months(read: HourlyRead, zone: ZoneId, updated: Instant, existing: (String) -> JSONObject?): Map<String, JSONObject> {
        val hours = hourRows(read, zone).groupBy { month(it, HOURS) }
        val workouts = read.workouts?.map { workoutRow(it, zone) }?.groupBy { month(it, WORKOUTS) }
        // Every month in the window, so a workout deleted on the phone is dropped here too.
        val touched = generateSequence(YearMonth.from(read.from.atZone(zone))) { it.plusMonths(1) }
            .takeWhile { it <= YearMonth.from(read.to.atZone(zone)) }.map { it.toString() }
        val out = linkedMapOf<String, JSONObject>()
        for (m in touched) {
            val old = existing(m)
            val oldHours = rows(old, "hours", HOURS)
            val oldWorkouts = rows(old, "workouts", WORKOUTS)
            val newHours = mergeHours(oldHours, hours[m].orEmpty())
            val newWorkouts = if (workouts == null) oldWorkouts else
                (oldWorkouts.filter { val t = Instant.parse(it.last() as String); t < read.from || t >= read.to } + workouts[m].orEmpty())
                    .sortedBy { it.last() as String }
            if (newHours == oldHours && newWorkouts == oldWorkouts) continue // nothing new, so nothing to upload
            out[m] = JSONObject()
                .put("month", m).put("zone", zone.id).put("updated_utc", updated.toString())
                .put("hours", table(HOURS, newHours)).put("workouts", table(WORKOUTS, newWorkouts))
        }
        return out
    }

    internal fun hourRows(read: HourlyRead, zone: ZoneId): List<List<Any?>> {
        val asleep = mutableMapOf<Long, Double>()
        val training = mutableMapOf<Long, Double>()
        read.sleep?.let { list ->
            spread(list.map { it.span }, read, asleep, count = false)
            spread(list.flatMap { it.asleep }, read, asleep, count = true)
        }
        read.workouts?.let { list -> spread(list.map { it.span }, read, training, count = true) }
        val keys = (read.hours.filterValues { it != HourReading() }.keys.map { it.toEpochMilli() } + asleep.keys + training.keys).toSortedSet()
        return keys.map { k ->
            val at = Instant.ofEpochMilli(k)
            val r = read.hours[at] ?: HourReading()
            val local = at.atZone(zone)
            listOf(
                DATE.format(local), local.hour, whole(r.hrAvg), whole(r.hrMax), whole(r.steps), tenth(r.activeKcal), tenth(r.totalKcal),
                whole(asleep[k]), whole(training[k]), at.toString(),
            )
        }
    }

    private fun workoutRow(w: Workout, zone: ZoneId): List<Any?> = listOf(
        DATE.format(w.span.start.atZone(zone)), w.type, LOCAL.format(w.span.start.atZone(zone)), LOCAL.format(w.span.end.atZone(zone)),
        whole(Duration.between(w.span.start, w.span.end).toMillis() / 60_000.0), whole(w.steps), whole(w.calories),
        w.distanceKm?.let { number(round(it / 1.609344 * 100) / 100) }, whole(w.hrAvg), whole(w.hrMax), w.recorded, w.source, w.notes, w.id,
        w.span.start.toString(),
    )

    /** Adds each span's minutes to the hours it touches. Overlaps, such as two apps logging one night, count once. */
    private fun spread(spans: List<Span>, read: HourlyRead, into: MutableMap<Long, Double>, count: Boolean) {
        val origin = read.from.toEpochMilli()
        for (s in union(spans)) {
            val a = maxOf(s.start.toEpochMilli(), origin)
            val b = minOf(s.end.toEpochMilli(), read.to.toEpochMilli())
            var t = origin + Math.floorDiv(a - origin, HOUR) * HOUR
            while (t < b) {
                val minutes = (minOf(b, t + HOUR) - maxOf(a, t)) / 60_000.0
                into[t] = (into[t] ?: 0.0) + if (count) minutes else 0.0
                t += HOUR
            }
        }
    }

    internal fun union(spans: List<Span>): List<Span> {
        val out = mutableListOf<Span>()
        for (s in spans.filter { it.end > it.start }.sortedBy { it.start }) {
            val last = out.lastOrNull()
            if (last != null && s.start <= last.end) out[out.size - 1] = Span(last.start, maxOf(last.end, s.end)) else out += s
        }
        return out
    }

    /** A new reading wins. Where the new read has nothing, the saved cell stays. */
    private fun mergeHours(old: List<List<Any?>>, new: List<List<Any?>>): List<List<Any?>> {
        val byStart = old.associateByTo(sortedMapOf<String, List<Any?>>()) { it.last() as String }
        for (row in new) {
            val key = row.last() as String
            val before = byStart[key]
            byStart[key] = if (before == null) row else row.mapIndexed { i, v -> v ?: before[i] }
        }
        return byStart.values.toList()
    }

    private fun month(row: List<Any?>, columns: List<String>): String = (row[columns.indexOf("date")] as String).take(7)

    private fun table(columns: List<String>, rows: List<List<Any?>>): JSONObject {
        val list = JSONArray()
        for (r in rows) list.put(JSONArray().also { a -> r.forEach { a.put(it ?: JSONObject.NULL) } })
        return JSONObject().put("columns", JSONArray().also { a -> columns.forEach { a.put(it) } }).put("rows", list)
    }

    /** Reads saved rows by column name, so a column added later doesn't shift older files. */
    private fun rows(doc: JSONObject?, name: String, columns: List<String>): List<List<Any?>> {
        val t = doc?.optJSONObject(name) ?: return emptyList()
        val head = t.getJSONArray("columns").let { a -> (0 until a.length()).map { a.getString(it) } }
        val at = columns.map { head.indexOf(it) }
        val body = t.getJSONArray("rows")
        return (0 until body.length()).map { i ->
            val r = body.getJSONArray(i)
            at.map { c -> if (c < 0 || r.isNull(c)) null else normal(r.get(c)) }
        }
    }

    // JSON turns 3.0 into 3, so whole numbers are kept as Int on both sides and rows compare equal.
    private fun normal(v: Any): Any = if (v is Number) number(v.toDouble()) else v
    private fun number(v: Double): Any = if (v == Math.rint(v)) v.toInt() else v
    private fun whole(v: Double?): Any? = v?.let { number(Math.rint(it)) }
    private fun tenth(v: Double?): Any? = v?.let { number(round(it * 10) / 10) }
}
