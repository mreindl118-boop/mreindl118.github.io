package com.mattlabs.planlab

import com.mattlabs.planlab.core.HealthData
import com.mattlabs.planlab.core.Metric
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class HealthDataTest {
    @Test fun saved_numbers_come_back_the_same() {
        val h = HealthData(mapOf(LocalDate.of(2026, 12, 23) to mapOf(Metric.STEPS to 100.0, Metric.SLEEP to 7.25)), 5, true, 2)
        assertEquals(h, HealthData.fromJson(h.toJson().toString()))
    }

    @Test fun an_unreadable_file_is_empty() = assertEquals(HealthData.EMPTY, HealthData.fromJson("not json"))
}
