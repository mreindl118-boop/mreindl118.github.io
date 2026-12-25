package com.mattlabs.planlab.core

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.json.JSONObject

/** What can be logged, and the rules around it. The names and values match the first version of the log, so old entries still read. */
object Checkin {
    val MOODS = listOf("Awful", "Low", "Okay", "Good", "Great")
    val MEDS = listOf("All", "Some", "Missed", "None due")
    val FOOD = listOf("Rough", "Okay", "Solid")
    val EXERCISE = linkedMapOf("lift" to "Lift", "cardio" to "Cardio", "climb" to "Climb", "walk" to "Walk", "dog" to "Dog walk", "pt" to "PT", "stretch" to "Stretch", "other" to "Other")
    val MINUTES = listOf(15, 20, 30, 45, 60, 75, 90)
    const val NONE = "none"
    /** The day runs 4am to 4am, so a check-in after midnight lands on the day just lived. */
    fun day(now: LocalDateTime): LocalDate = now.minusHours(4).toLocalDate()

    /** A clock time on that day. Times before 4am belong to the end of it. */
    fun at(day: LocalDate, time: LocalTime, zone: ZoneId): Instant =
        (if (time.hour < 4) day.plusDays(1) else day).atTime(time).atZone(zone).toInstant()

    /** The notes that apply to what was logged on or around [day], or an empty string. The rules come from [Options]. */
    fun warning(book: LogBook, day: LocalDate): String {
        val d = day.toString()
        val options = Options.of(book)
        val said = options.mixes.mapNotNull { mix ->
            val entries = book.list("intake").filter { it.str("s") in mix.names }
            val hit = mutableSetOf<String>()
            for (a in entries) for (b in entries) {
                if (a.str("s") == b.str("s") || (a.str("date") != d && b.str("date") != d)) continue
                val x = a.instant("t"); val y = b.instant("t")
                if (if (x != null && y != null) Duration.between(x, y).abs() < Duration.ofDays(1) else a.str("date") == b.str("date")) { hit += a.str("s")!!; hit += b.str("s")!! }
            }
            val names = mix.names.filter { it in hit }
            if (names.isEmpty()) null else (if (names.size > 2) "${names.dropLast(1).joinToString(", ")} and ${names.last()}" else names.joinToString(" and ")) + " " + mix.say
        }
        val during = if (course(book, day)?.second != true) emptyList() else
            options.during.filter { r -> book.on("intake", day).any { it.str("s") == r.name && it.str("amt") == r.amount } }.map { it.say }
        return (said + during).joinToString(" ")
    }

    /** The latest start or stop on or before [day]: its date, and whether it is on. Null before the first one. */
    fun course(book: LogBook, day: LocalDate): Pair<LocalDate, Boolean>? =
        book.list("courses").filter { it.str("date")!! <= day.toString() }.maxByOrNull { it.str("date")!! }?.let { LocalDate.parse(it.str("date")) to it.optBoolean("on") }

    fun logged(book: LogBook, day: LocalDate): Boolean =
        book.day(day)?.let { d -> listOf("mood", "stress", "energy", "meds", "food", "note", "move").any { !d.str(it).isNullOrEmpty() } } == true ||
            book.on("intake", day).isNotEmpty() || book.on("sessions", day).isNotEmpty()
}

/** A field as text, or null when it is missing or was cleared. */
fun JSONObject.str(name: String): String? = if (isNull(name)) null else get(name).toString()
fun JSONObject.num(name: String): Int? = if (isNull(name)) null else optInt(name)
fun JSONObject.instant(name: String): Instant? = str(name)?.let { runCatching { Instant.parse(it) }.getOrNull() }
