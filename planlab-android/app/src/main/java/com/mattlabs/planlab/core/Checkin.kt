package com.mattlabs.planlab.core

import java.time.LocalDateTime

/** The Daily check-in page, the one place Matt logs his day. */
object Checkin {
    const val PAGE = "https://claude.ai/artifact/DJAyJzvAmTvU3RDNhQZzjM"
    val MOODS = listOf("Awful", "Low", "Okay", "Good", "Great")

    /** The page's address. With a [mood] from 1 to 5, the page logs it for today if today has none. Its day rolls over at 4am. */
    fun url(mood: Int?, now: LocalDateTime): String =
        if (mood == null || mood !in 1..5) PAGE else "$PAGE#mood-$mood-${now.minusHours(4).toLocalDate()}"
}
