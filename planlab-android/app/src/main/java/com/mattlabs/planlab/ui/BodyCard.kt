package com.mattlabs.planlab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattlabs.planlab.core.Checkin
import com.mattlabs.planlab.core.HealthData
import com.mattlabs.planlab.core.LogBook
import com.mattlabs.planlab.core.Metric
import com.mattlabs.planlab.core.instant
import com.mattlabs.planlab.core.str
import com.mattlabs.planlab.health.HourlyRead
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

private fun whole(v: Double) = "%,d".format(v.roundToInt())
private fun hours(v: Double) = (v * 60).roundToInt().let { "${it / 60}h ${it % 60}m" }
private val SHOWN: List<Pair<Metric, (Double) -> String>> = listOf(
    Metric.SLEEP to { v -> hours(v) },
    Metric.STEPS to { v -> whole(v) },
    Metric.RHR to { v -> "${whole(v)} bpm" },
    Metric.HRV to { v -> "${whole(v)} ms" },
    Metric.HR_AVG to { v -> "${whole(v)} bpm" },
    Metric.ACTIVE_KCAL to { v -> "${whole(v)} kcal" },
    Metric.EXERCISE to { v -> "${whole(v)} min" },
    Metric.DISTANCE to { v -> "%.1f mi".format(v / 1.609344) },
    Metric.FLOORS to { v -> whole(v) },
    Metric.SPO2 to { v -> "${whole(v)}%" },
    Metric.RESP to { v -> "%.1f a minute".format(v) },
    Metric.WEIGHT to { v -> "%.1f lb".format(v * 2.20462262) },
    Metric.BODY_FAT to { v -> "%.1f%%".format(v) },
    Metric.BP_SYS to { v -> "${whole(v)} mmHg" },
    Metric.BP_DIA to { v -> "${whole(v)} mmHg" },
    Metric.KCAL_IN to { v -> "${whole(v)} kcal" },
    Metric.PROTEIN to { v -> "${whole(v)} g" },
)

/** The day's numbers from Health Connect, and the hours behind them. */
@Composable
fun BodyCard(health: HealthData, hourly: HourlyRead?, log: LogBook, day: LocalDate) {
    val tk = t()
    val numbers = health.days[day].orEmpty()
    val shown = SHOWN.mapNotNull { (m, say) -> numbers[m]?.let { m.label to say(it) } }
    PCard {
        Title("Your body that day")
        if (shown.isEmpty()) Soft(if (health.connected) "No readings for this day yet." else "Connect your health data below and it shows here.", Modifier.padding(top = 4.dp))
        for (pair in shown.chunked(2)) Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for ((label, value) in pair) Column(Modifier.weight(1f)) {
                Text(value, color = tk.fg, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                Soft(label)
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
        if (hourly != null) Hours(hourly, log, day)
    }
}

/** The workouts Google recorded that day, as text. */
fun watchWorkouts(hourly: HourlyRead?, day: LocalDate): List<String> = hourly?.workouts.orEmpty()
    .filter { Checkin.day(it.span.start.atZone(ZoneId.systemDefault()).toLocalDateTime()) == day }.sortedBy { it.span.start }
    .map { w -> listOfNotNull(w.type.replaceFirstChar { it.uppercase() }, "${Duration.between(w.span.start, w.span.end).toMinutes()} min", clock(w.span.start), w.hrAvg?.let { "${it.roundToInt()} bpm" }).joinToString(", ") }

/** 4am to 4am: heart rate as a line, steps as bars, sleep as a band, and a dashed mark at each thing taken. */
@Composable
private fun Hours(read: HourlyRead, log: LogBook, day: LocalDate) {
    val tk = t()
    val start = day.atTime(4, 0).atZone(ZoneId.systemDefault()).toInstant()
    fun x(at: Instant) = Duration.between(start, at).toMinutes() / 60f
    val rows = read.hours.map { (at, r) -> x(at) to r }.filter { it.first >= 0f && it.first < 24f }.sortedBy { it.first }
    val hr = rows.mapNotNull { (h, r) -> r.hrAvg?.let { h to it.toFloat() } }
    val steps = rows.mapNotNull { (h, r) -> r.steps?.takeIf { it > 0 }?.let { h to it.toFloat() } }
    val asleep = read.sleep.orEmpty().flatMap { it.asleep }.map { x(it.start) to x(it.end) }.filter { it.second > 0f && it.first < 24f }
    val taken = log.list("intake").filter { it.str("s") != Checkin.NONE }.mapNotNull { d -> d.instant("t")?.let { it to d.str("s") } }.filter { x(it.first) >= 0f && x(it.first) < 24f }.sortedBy { it.first }
    if (hr.isEmpty() && steps.isEmpty() && asleep.isEmpty()) return
    val lo = hr.minOfOrNull { it.second } ?: 0f
    val hi = maxOf(hr.maxOfOrNull { it.second } ?: 1f, lo + 10f)
    val most = steps.maxOfOrNull { it.second } ?: 1f
    val said = listOfNotNull(
        if (hr.isNotEmpty()) "heart rate ${lo.roundToInt()} to ${hr.maxOf { it.second }.roundToInt()} bpm" else null,
        if (steps.isNotEmpty()) "busiest hour ${whole(most.toDouble())} steps" else null,
        if (asleep.isNotEmpty()) "sleep" else null,
    )
    Ask("Hour by hour")
    Canvas(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = "Chart from 4 am to 4 am: ${said.joinToString(", ")}" }) {
        val w = size.width / 24f
        val sleepTop = size.height - 10.dp.toPx()
        val base = sleepTop - 8.dp.toPx()
        for (h in 0..24 step 6) drawLine(tk.line, Offset(h * w, 0f), Offset(h * w, size.height), 1.dp.toPx())
        for ((h, v) in steps) {
            val tall = v / most * base * 0.45f
            drawRoundRect(tk.steps, Offset(h * w + w * 0.15f, base - tall), Size(w * 0.7f, tall), CornerRadius(3.dp.toPx()))
        }
        for ((a, b) in asleep) {
            val from = a.coerceAtLeast(0f)
            drawRoundRect(tk.sleep, Offset(from * w, sleepTop), Size((b.coerceAtMost(24f) - from) * w, 10.dp.toPx()), CornerRadius(3.dp.toPx()))
        }
        val path = Path()
        var before = -9f
        for ((h, v) in hr) {
            val p = Offset((h + 0.5f) * w, base - 4.dp.toPx() - (v - lo) / (hi - lo) * (base - 12.dp.toPx()))
            // A gap in the readings stays a gap in the line.
            if (h - before > 1.5f) { path.moveTo(p.x, p.y); drawCircle(tk.accent, 2.dp.toPx(), p) } else path.lineTo(p.x, p.y)
            before = h
        }
        drawPath(path, tk.accent, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        for ((at, _) in taken) drawLine(tk.fg, Offset(x(at) * w, 0f), Offset(x(at) * w, base), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)))
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.SpaceBetween) { for (l in listOf("4 AM", "10 AM", "4 PM", "10 PM", "4 AM")) Text(l, color = tk.muted, fontSize = 11.sp) }
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        val style = MaterialTheme.typography.bodyMedium
        if (hr.isNotEmpty()) Text("Heart rate, ${lo.roundToInt()} to ${hr.maxOf { it.second }.roundToInt()}", color = tk.accent, style = style, fontWeight = FontWeight.SemiBold)
        if (steps.isNotEmpty()) Text("Steps", color = tk.steps, style = style, fontWeight = FontWeight.SemiBold)
        if (asleep.isNotEmpty()) Text("Asleep", color = tk.sleep, style = style, fontWeight = FontWeight.SemiBold)
    }
    if (taken.isNotEmpty()) Soft("Dashed: " + taken.joinToString(", ") { (at, s) -> "$s ${clock(at)}" }, Modifier.padding(top = 4.dp))
}
