package com.mattlabs.planlab

import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Energy
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mattlabs.planlab.core.Metric
import com.mattlabs.planlab.health.HealthReader
import com.mattlabs.planlab.health.Hourly
import com.mattlabs.planlab.health.HourlyReader
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Puts made-up readings into a virtual phone's Health Connect and reads them the way the sync does. */
@RunWith(AndroidJUnit4::class)
class HealthReadTest {
    private val ctx = InstrumentationRegistry.getInstrumentation().targetContext

    @Test fun hourly_rows_come_out_of_health_connect_and_survive_a_second_sync() = runBlocking {
        HealthReader.ALL.forEach(::allow)
        for (w in listOf("STEPS", "HEART_RATE", "SLEEP", "EXERCISE", "TOTAL_CALORIES_BURNED")) allow("android.permission.health.WRITE_$w")
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now()
        val yesterday = today.minusDays(1)
        fun at(day: LocalDate, h: Int, m: Int = 0): Instant = day.atTime(h, m).atZone(zone).toInstant()
        val a = at(yesterday, 9); val b = at(yesterday, 9, 30)
        val bed = at(yesterday.minusDays(1), 23); val stir = at(yesterday, 5, 30); val up = at(yesterday, 6)
        HealthConnectClient.getOrCreate(ctx).insertRecords(listOf<Record>(
            StepsRecord(startTime = a, startZoneOffset = null, endTime = b, endZoneOffset = null, count = 1200, metadata = Metadata.manualEntry()),
            HeartRateRecord(startTime = a, startZoneOffset = null, endTime = b, endZoneOffset = null,
                samples = (0L..29L).map { HeartRateRecord.Sample(a.plusSeconds(it * 60), 90 + it % 3) }, metadata = Metadata.manualEntry()),
            TotalCaloriesBurnedRecord(startTime = a, startZoneOffset = null, endTime = b, endZoneOffset = null, energy = Energy.kilocalories(150.5), metadata = Metadata.manualEntry()),
            SleepSessionRecord(startTime = bed, startZoneOffset = null, endTime = up, endZoneOffset = null, metadata = Metadata.manualEntry(),
                stages = listOf(SleepSessionRecord.Stage(bed, stir, SleepSessionRecord.STAGE_TYPE_LIGHT), SleepSessionRecord.Stage(stir, up, SleepSessionRecord.STAGE_TYPE_AWAKE))),
            ExerciseSessionRecord(startTime = a, startZoneOffset = null, endTime = b, endZoneOffset = null, metadata = Metadata.manualEntry(), exerciseType = ExerciseSessionRecord.EXERCISE_TYPE_WALKING, title = "Made up"),
        ))

        val daily = HealthReader(ctx).read(today)
        // Health Connect leaves steps and calories out of its totals until an app is on its list of sources, and only its own screens
        // can add one. So the totals are checked with heart rate, and steps are only written to show they do no harm.
        val numbers = daily.days[yesterday].orEmpty()
        assertTrue("daily numbers: $numbers", numbers.keys.containsAll(listOf(Metric.HR_AVG, Metric.SLEEP)))
        assertEquals(91.0, numbers.getValue(Metric.HR_AVG), 1.0)
        assertEquals(6.5, numbers.getValue(Metric.SLEEP), 0.01)

        val read = HourlyReader(ctx).read(today, Instant.now(), 30)!!
        assertNotNull("sleep", read.sleep)
        assertEquals("workouts", 1, read.workouts!!.size)
        assertTrue("hours: ${read.hours}", read.hours[a]?.hrAvg != null)
        assertEquals(91.0, read.hours[a]!!.hrAvg!!, 1.0)

        val saved = Hourly.months(read, zone, Instant.now()) { null }.mapValues { JSONObject(it.value.toString()) }
        assertTrue(saved.isNotEmpty())
        assertTrue("unchanged data is not sent again", Hourly.months(read, zone, Instant.now()) { saved[it] }.isEmpty())
    }
}
