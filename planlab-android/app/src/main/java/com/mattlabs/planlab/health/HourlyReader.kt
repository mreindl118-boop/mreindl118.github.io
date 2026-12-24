package com.mattlabs.planlab.health

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.aggregate.AggregateMetric
import androidx.health.connect.client.aggregate.AggregationResult
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.request.AggregateGroupByDurationRequest
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.reflect.KClass
import kotlinx.coroutines.CancellationException

/** Reads hourly totals, sleep and workouts from Health Connect. Uses only permissions the app already has. */
class HourlyReader(private val ctx: Context, private val zone: ZoneId = ZoneId.systemDefault()) {

    /** [days] counts today. Use 30 the first time, then a few, because the band can sync late. Null when nothing may be read. */
    suspend fun read(today: LocalDate, now: Instant, days: Int): HourlyRead? {
        if (!HealthReader.available(ctx)) return null
        val client = HealthConnectClient.getOrCreate(ctx)
        val granted = attempt { client.permissionController.getGrantedPermissions() } ?: return null
        fun ok(t: KClass<out Record>) = HealthPermission.getReadPermission(t) in granted

        val from = today.minusDays(days - 1L).atStartOfDay(zone).toInstant()
        val range = TimeRangeFilter.between(from, now)
        val metrics = buildSet<AggregateMetric<*>> {
            if (ok(HeartRateRecord::class)) { add(HeartRateRecord.BPM_AVG); add(HeartRateRecord.BPM_MAX) }
            if (ok(StepsRecord::class)) add(StepsRecord.COUNT_TOTAL)
            if (ok(ActiveCaloriesBurnedRecord::class)) add(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)
            if (ok(TotalCaloriesBurnedRecord::class)) add(TotalCaloriesBurnedRecord.ENERGY_TOTAL)
        }

        val hours = mutableMapOf<Instant, HourReading>()
        if (metrics.isNotEmpty()) attempt {
            for (g in client.aggregateGroupByDuration(AggregateGroupByDurationRequest(metrics, range, Duration.ofHours(1)))) {
                hours[g.startTime] = HourReading(
                    hrAvg = g.result[HeartRateRecord.BPM_AVG]?.toDouble(), hrMax = g.result[HeartRateRecord.BPM_MAX]?.toDouble(),
                    steps = g.result[StepsRecord.COUNT_TOTAL]?.toDouble(),
                    activeKcal = g.result[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories,
                    totalKcal = g.result[TotalCaloriesBurnedRecord.ENERGY_TOTAL]?.inKilocalories,
                )
            }
        }

        val sleep = if (!ok(SleepSessionRecord::class)) null else attempt {
            all(client, SleepSessionRecord::class, range).map { s ->
                val whole = Span(s.startTime, s.endTime)
                SleepSpan(whole, if (s.stages.isEmpty()) listOf(whole) else s.stages.filter { it.stage !in AWAKE }.map { Span(it.startTime, it.endTime) })
            }
        }
        val workoutMetrics = metrics + if (ok(DistanceRecord::class)) setOf(DistanceRecord.DISTANCE_TOTAL) else emptySet()
        val workouts = if (!ok(ExerciseSessionRecord::class)) null else attempt {
            all(client, ExerciseSessionRecord::class, range).filter { it.startTime >= from }.map { workout(client, it, workoutMetrics) }
        }
        return HourlyRead(from, now, hours, sleep, workouts)
    }

    private suspend fun workout(client: HealthConnectClient, w: ExerciseSessionRecord, metrics: Set<AggregateMetric<*>>): Workout {
        val r: AggregationResult? = if (metrics.isEmpty()) null else
            client.aggregate(AggregateRequest(metrics, TimeRangeFilter.between(w.startTime, w.endTime)))
        return Workout(
            id = w.metadata.id, type = TYPES[w.exerciseType] ?: "other (${w.exerciseType})", span = Span(w.startTime, w.endTime),
            recorded = when (w.metadata.recordingMethod) {
                Metadata.RECORDING_METHOD_ACTIVELY_RECORDED -> "started by you"
                Metadata.RECORDING_METHOD_AUTOMATICALLY_RECORDED -> "auto-detected"
                Metadata.RECORDING_METHOD_MANUAL_ENTRY -> "typed in"
                else -> ""
            },
            source = w.metadata.dataOrigin.packageName,
            steps = r?.get(StepsRecord.COUNT_TOTAL)?.toDouble(),
            calories = r?.get(TotalCaloriesBurnedRecord.ENERGY_TOTAL)?.inKilocalories,
            distanceKm = r?.get(DistanceRecord.DISTANCE_TOTAL)?.inKilometers,
            hrAvg = r?.get(HeartRateRecord.BPM_AVG)?.toDouble(), hrMax = r?.get(HeartRateRecord.BPM_MAX)?.toDouble(),
            notes = listOfNotNull(w.title, w.notes).joinToString(": "),
        )
    }

    private suspend fun <T : Record> all(client: HealthConnectClient, type: KClass<T>, range: TimeRangeFilter): List<T> {
        val out = mutableListOf<T>()
        var page: String? = null
        do {
            val r = client.readRecords(ReadRecordsRequest(recordType = type, timeRangeFilter = range, pageToken = page))
            out += r.records
            page = r.pageToken
        } while (page != null)
        return out
    }

    /** Null on failure, such as Health Connect's rate limit. The next sync tries again. */
    private suspend fun <T> attempt(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private companion object {
        val AWAKE = setOf(SleepSessionRecord.STAGE_TYPE_AWAKE, SleepSessionRecord.STAGE_TYPE_OUT_OF_BED, SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED)
        val TYPES = mapOf(
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING to "strength training",
            ExerciseSessionRecord.EXERCISE_TYPE_WEIGHTLIFTING to "weightlifting",
            ExerciseSessionRecord.EXERCISE_TYPE_WALKING to "walking",
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING to "running",
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL to "treadmill",
            ExerciseSessionRecord.EXERCISE_TYPE_HIKING to "hiking",
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING to "biking",
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY to "stationary bike",
            ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL to "elliptical",
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE to "rowing machine",
            ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING to "stair climbing",
            ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING to "interval training",
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL to "swimming",
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA to "yoga",
            ExerciseSessionRecord.EXERCISE_TYPE_PILATES to "pilates",
            ExerciseSessionRecord.EXERCISE_TYPE_STRETCHING to "stretching",
            ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT to "workout",
        )
    }
}
