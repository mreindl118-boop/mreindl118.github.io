package com.mattlabs.planlab.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattlabs.planlab.core.Checkin
import com.mattlabs.planlab.core.LogBook
import com.mattlabs.planlab.core.Options
import com.mattlabs.planlab.core.instant
import com.mattlabs.planlab.core.num
import com.mattlabs.planlab.core.str
import com.mattlabs.planlab.data.Store
import com.mattlabs.planlab.widget.FACES
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

private const val OTHER = "Other"
private const val NOTHING = "Nothing"
private val CLOCK = DateTimeFormatter.ofPattern("h:mm a")
fun clock(at: Instant): String = CLOCK.format(at.atZone(ZoneId.systemDefault()))
fun weekday(d: LocalDate, style: TextStyle = TextStyle.FULL): String = d.dayOfWeek.getDisplayName(style, Locale.getDefault())
private fun newId() = java.lang.Long.toString(System.currentTimeMillis(), 36) + (1000..9999).random()

/** Saves fields of a day. */
private fun put(day: LocalDate, vararg fields: Pair<String, Any?>) = Store.set("days/$day", "date" to "$day", *fields)

private fun pickTime(ctx: Context, at: Instant?, done: (LocalTime) -> Unit) {
    val t = (at ?: Instant.now()).atZone(ZoneId.systemDefault()).toLocalTime()
    TimePickerDialog(ctx, { _, h, m -> done(LocalTime.of(h, m)) }, t.hour, t.minute, DateFormat.is24HourFormat(ctx)).show()
}

/** A text field that saves as it is typed. [id] says which entry it belongs to. */
@Composable
private fun SavedField(id: String, saved: String, hint: String, modifier: Modifier, onChange: (String) -> Unit) {
    // Once typing starts, what is on screen wins over text that arrives by sync.
    var text by remember(id) { mutableStateOf<String?>(null) }
    OutlinedTextField(text ?: saved, { v -> text = v.take(500); onChange(v.take(500)) }, modifier, placeholder = { Text(hint) }, shape = RoundedCornerShape(12.dp))
}

@Composable
private fun Remove(label: String, onClick: () -> Unit) =
    Box(Modifier.size(46.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Text("×", color = t().muted, fontSize = 24.sp)
    }

// ---------- mood and the week

@Composable
fun MoodCard(log: LogBook, day: LocalDate, today: LocalDate, onDay: (LocalDate) -> Unit) {
    val tk = t()
    val mood = log.day(day)?.num("mood")
    PCard(color = tk.top) {
        Title(if (day == today) "How was today?" else "How was ${weekday(day)}?")
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
            Checkin.MOODS.forEachIndexed { i, name ->
                val on = mood == i + 1
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(if (on) tk.accent else Color.Transparent)
                        .selectable(selected = on, role = Role.Button) {
                            put(day, "mood" to if (on) null else i + 1, "moodAt" to if (on || day != today) null else Instant.now().toString())
                        }.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Image(painterResource(FACES[i]), null, Modifier.size(48.dp))
                    Text(name, color = if (on) tk.onAccent else tk.fg, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
        Text(if (mood != null) "Saved. That’s the day done." else "One tap counts. Everything below is a bonus.", color = tk.fg, style = MaterialTheme.typography.bodyMedium)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (back in 6L downTo 0L) {
                val d = today.minusDays(back)
                val done = Checkin.logged(log, d)
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(if (d == day) tk.surface else Color.Transparent)
                        .selectable(selected = d == day, role = Role.Tab) { onDay(d) }.padding(vertical = 8.dp)
                        .semantics { contentDescription = "${weekday(d)} ${d.dayOfMonth}, ${if (done) "logged" else "blank"}" },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(weekday(d, TextStyle.SHORT), color = tk.fg, fontSize = 12.sp)
                    Text("${d.dayOfMonth}", color = tk.fg, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (done) tk.accent else tk.fg.copy(alpha = 0.2f)))
                }
            }
        }
    }
}

// ---------- stress, energy, meds, food, note

@Composable
fun DetailsCard(log: LogBook, day: LocalDate) {
    val d = log.day(day)
    PCard {
        for ((key, ask) in listOf("stress" to "Stress, 1 calm to 5 maxed out", "energy" to "Energy, 1 drained to 5 full")) {
            Ask(ask)
            ChipRow((1..5).map { "$it" }, { d?.num(key) == it + 1 }) { i -> put(day, key to if (d?.num(key) == i + 1) null else i + 1) }
        }
        for ((key, ask, options) in listOf(Triple("meds", "Meds", Checkin.MEDS), Triple("food", "Food", Checkin.FOOD))) {
            Ask(ask)
            ChipRow(options, { d?.str(key) == options[it] }) { i -> put(day, key to if (d?.str(key) == options[i]) null else options[i]) }
        }
        SavedField("note-$day", d?.str("note") ?: "", "One line about the day, if you want", Modifier.fillMaxWidth().padding(top = 16.dp)) { put(day, "note" to it.ifEmpty { null }) }
    }
}

// ---------- what was taken

@Composable
fun TookCard(log: LogBook, day: LocalDate, today: LocalDate) {
    val tk = t()
    val ctx = LocalContext.current
    val mine = Options.of(log)
    val entries = log.on("intake", day)
    val none = entries.any { it.str("s") == Checkin.NONE }
    val doses = entries.filter { it.str("s") != Checkin.NONE }.sortedWith(compareBy({ it.str("t") ?: "~" }, { it.str("id") }))
    PCard {
        Title("Take anything?")
        Soft("Tap when you take it and the time fills in.", Modifier.padding(top = 2.dp, bottom = 12.dp))
        val options = (mine.taken.keys + OTHER).toList() + NOTHING
        ChipFlow(options, { i -> if (options[i] == NOTHING) none else doses.any { it.str("s") == options[i] } }) { i ->
            if (options[i] == NOTHING) {
                if (none) Store.remove("intake/none-$day")
                else if (doses.isEmpty()) Store.set("intake/none-$day", "date" to "$day", "s" to Checkin.NONE, "t" to null, "amt" to "")
            } else {
                if (none) Store.remove("intake/none-$day")
                Store.set("intake/i${System.currentTimeMillis()}", "date" to "$day", "s" to options[i], "t" to if (day == today) Instant.now().toString() else null, "amt" to "")
            }
        }
        for (x in doses) {
            val path = "intake/${x.str("id")}"
            val name = x.str("s") ?: ""
            val amounts = mine.taken[name].orEmpty()
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(tk.sunk).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Line {
                    Text(name, Modifier.weight(1f), color = tk.fg, fontWeight = FontWeight.Bold)
                    PButton(x.instant("t")?.let(::clock) ?: "Set time", color = tk.surface, fg = tk.fg) {
                        pickTime(ctx, x.instant("t")) { Store.set(path, "t" to Checkin.at(day, it, ZoneId.systemDefault()).toString()) }
                    }
                    Remove("Remove $name") { Store.remove(path) }
                }
                if (amounts.isNotEmpty()) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (a in amounts) {
                        val on = x.str("amt") == a
                        Box(Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) tk.accent else tk.surface).selectable(selected = on, role = Role.Button) { Store.set(path, "amt" to if (on) "" else a) }.padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                            Text(a, color = if (on) tk.onAccent else tk.fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
                else SavedField(path, x.str("amt") ?: "", if (name == OTHER) "What was it, and how much?" else "How much, if you want", Modifier.fillMaxWidth()) { Store.set(path, "amt" to it) }
            }
        }
        val warning = Checkin.warning(log, day)
        if (warning.isNotEmpty()) Text(warning, Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(tk.warnSoft).padding(12.dp), color = tk.fg, fontWeight = FontWeight.SemiBold)
        mine.course?.let { Course(it, log, day, today) }
        if (mine.notes.isNotEmpty()) Notes(mine)
    }
}

/** On or off, changed only on the day it starts or stops. */
@Composable
private fun Course(name: String, log: LogBook, day: LocalDate, today: LocalDate) {
    val ctx = LocalContext.current
    val now = Checkin.course(log, day)
    Ask("$name right now")
    ChipRow(listOf("Off", "On"), { now?.second == (it == 1) }) { i ->
        val on = i == 1
        if (now?.second != on) {
            // A change made and undone on the same day leaves no trace.
            if (now?.first == day && Checkin.course(log, day.minusDays(1))?.second == on) Store.remove("courses/$day")
            else Store.set("courses/$day", "date" to "$day", "on" to on)
        }
    }
    if (now == null) Soft("Change it only when you start or stop.", Modifier.padding(top = 6.dp))
    else Line {
        Soft("Since ${now.first.format(DateTimeFormatter.ofPattern("MMMM d, yyyy"))}", Modifier.weight(1f))
        Link("Change date") {
            DatePickerDialog(ctx, { _, y, m, d ->
                val to = LocalDate.of(y, m + 1, d)
                if (to != now.first && to <= today) { Store.remove("courses/${now.first}"); Store.set("courses/$to", "date" to "$to", "on" to now.second) }
            }, now.first.year, now.first.monthValue - 1, now.first.dayOfMonth).show()
        }
    }
}

@Composable
private fun Notes(mine: Options) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    Link(if (open) "Hide mixes worth knowing about" else "Mixes worth knowing about") { open = !open }
    if (open) Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        for (line in mine.notes) Text(line, color = t().fg, style = MaterialTheme.typography.bodyMedium)
        for ((name, url) in mine.links) Link(name) { openUrl(ctx, url) }
    }
}

// ---------- exercise on purpose

private fun running(s: JSONObject) = s.str("timeSource") == "timed" && s.str("start") != null && s.str("end") == null

@Composable
fun ExerciseCard(log: LogBook, day: LocalDate, today: LocalDate, watch: List<String>) {
    val tk = t()
    val sessions = log.on("sessions", day).sortedBy { it.str("start") ?: it.str("at") ?: "" }
    var open by remember(day) { mutableStateOf<String?>(null) }
    val rest = log.day(day)?.str("move") == "Rest"
    PCard {
        Title("Exercise on purpose")
        Soft("One tap logs it. Details are optional.", Modifier.padding(top = 2.dp, bottom = 12.dp))
        val types = Checkin.EXERCISE.entries.toList()
        val options = types.map { it.value } + "Rest day"
        ChipFlow(options, { i -> if (i == types.size) rest && sessions.isEmpty() else sessions.any { it.str("type") == types[i].key } }) { i ->
            if (i == types.size) { if (sessions.isEmpty()) put(day, "move" to if (rest) null else "Rest") }
            else {
                if (rest) put(day, "move" to null)
                val id = newId()
                Store.set("sessions/$id", "date" to "$day", "type" to types[i].key, "start" to null, "end" to null, "mins" to null, "timeSource" to "none", "effort" to null, "sets" to JSONArray(), "note" to "", "source" to "manual", "at" to Instant.now().toString())
                open = id
            }
        }
        for (s in sessions) {
            val id = s.str("id")!!
            val details = listOfNotNull(s.num("mins")?.let { "$it min" }, sets(s).size.takeIf { it > 0 }?.let { if (it == 1) "1 set" else "$it sets" }, s.instant("start")?.let(::clock))
            Column(Modifier.fillMaxWidth().padding(top = 12.dp).clip(RoundedCornerShape(14.dp)).background(tk.sunk)) {
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) {
                    if (running(s)) { finish(id, s); open = id } else open = if (open == id) null else id
                }.padding(12.dp)) {
                    Text(s.str("name") ?: Checkin.EXERCISE[s.str("type")] ?: "Exercise", color = tk.fg, fontWeight = FontWeight.Bold)
                    Soft(if (running(s)) "Started ${s.instant("start")?.let(::clock)}. Tap to finish." else details.joinToString(", ").ifEmpty { "Logged." })
                }
                if (open == id) SessionEditor(log, id, s, day, today) { open = null }
            }
        }
        if (watch.isNotEmpty()) {
            Ask("Recorded by your watch")
            for (w in watch) Soft(w, color = tk.fg)
        }
    }
}

private fun finish(id: String, s: JSONObject) {
    val start = s.instant("start") ?: return
    val mins = Duration.between(start, Instant.now()).toMinutes().coerceAtLeast(1)
    // A timer left running for hours says nothing about the workout, so the length is left to fill in.
    if (mins > 240) Store.set("sessions/$id", "timeSource" to "edited")
    else Store.set("sessions/$id", "end" to Instant.now().toString(), "mins" to mins.toInt())
}

private fun sets(s: JSONObject): List<JSONObject> = s.optJSONArray("sets")?.let { a -> (0 until a.length()).map { a.getJSONObject(it) } } ?: emptyList()
private fun say(s: JSONObject): String {
    val lb = s.optDouble("lb", 0.0)
    return if (lb > 0) "${if (lb == Math.rint(lb)) "${lb.toInt()}" else "$lb"} lb x ${s.optInt("reps")}" else "${s.optInt("reps")} reps"
}

@Composable
private fun SessionEditor(log: LogBook, id: String, s: JSONObject, day: LocalDate, today: LocalDate, onDone: () -> Unit) {
    val tk = t()
    val ctx = LocalContext.current
    val path = "sessions/$id"
    fun times(start: Instant?, mins: Int?) = Store.set(path, "start" to start?.toString(), "mins" to mins,
        "end" to if (start != null && mins != null) start.plusSeconds(mins * 60L).toString() else null, "timeSource" to if (start != null) "edited" else "none")
    Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
        Text("How long, in minutes", Modifier.padding(bottom = 8.dp), color = tk.fg, fontWeight = FontWeight.SemiBold)
        val lengths = Checkin.MINUTES
        ChipFlow(lengths.map { "$it" }, { s.num("mins") == lengths[it] }) { i -> times(s.instant("start"), lengths[i].takeIf { it != s.num("mins") }) }
        Ask("How hard, 1 easy to 5 all out")
        ChipRow((1..5).map { "$it" }, { s.num("effort") == it + 1 }) { i -> Store.set(path, "effort" to if (s.num("effort") == i + 1) null else i + 1) }
        if (s.str("type") == "lift") Sets(log, path, s, day)
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PButton(s.instant("start")?.let { "Started ${clock(it)}" } ?: "Set start time", Modifier.weight(1f), tk.surface, tk.fg) {
                pickTime(ctx, s.instant("start")) { times(Checkin.at(day, it, ZoneId.systemDefault()), s.num("mins")) }
            }
            if (day == today && s.str("start") == null && s.num("mins") == null) PButton("Start now", Modifier.weight(1f), tk.surface, tk.fg) {
                Store.set(path, "start" to Instant.now().toString(), "end" to null, "timeSource" to "timed"); onDone()
            }
        }
        SavedField(path, s.str("note") ?: "", if (s.str("type") == "climb") "Hardest route, V4" else "How it went, if you want", Modifier.fillMaxWidth().padding(vertical = 12.dp)) { Store.set(path, "note" to it) }
        Line {
            PButton("Done", Modifier.weight(1f), onClick = onDone)
            PButton("Remove", Modifier.weight(1f), tk.surface, tk.warn) { Store.remove(path); onDone() }
        }
    }
}

@Composable
private fun Sets(log: LogBook, path: String, s: JSONObject, day: LocalDate) {
    val tk = t()
    var name by remember(path) { mutableStateOf("") }
    var lb by remember(path) { mutableStateOf("") }
    var reps by remember(path) { mutableStateOf("") }
    val mine = sets(s)
    val earlier = log.list("sessions").filter { it.str("id") != s.str("id") && (it.str("date") ?: "") <= "$day" }.sortedBy { it.str("date") }
    fun lift(x: JSONObject) = x.str("ex").equals(name.trim(), ignoreCase = true)
    Ask("Sets")
    mine.forEachIndexed { i, x ->
        Line {
            Text("${x.str("ex")} ${say(x)}", Modifier.weight(1f), color = tk.fg)
            Remove("Remove set ${i + 1}") { Store.set(path, "sets" to JSONArray(mine.filterIndexed { n, _ -> n != i })) }
        }
    }
    OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), placeholder = { Text("Bench press") }, singleLine = true, shape = RoundedCornerShape(12.dp))
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(lb, { lb = it.take(6) }, Modifier.weight(1f), placeholder = { Text("lb") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), shape = RoundedCornerShape(12.dp))
        OutlinedTextField(reps, { reps = it.take(3) }, Modifier.weight(1f), placeholder = { Text("reps") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), shape = RoundedCornerShape(12.dp))
        PButton("Add") {
            val n = reps.toIntOrNull() ?: 0
            if (name.isNotBlank() && n > 0) Store.set(path, "sets" to JSONArray(mine + JSONObject().put("ex", name.trim()).put("lb", lb.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0).put("reps", n)))
        }
    }
    val last = earlier.lastOrNull { e -> sets(e).any(::lift) }
    if (name.isNotBlank() && last != null) Soft("Last time: " + sets(last).filter(::lift).joinToString(", ") { say(it) }, Modifier.padding(top = 6.dp))
    val again = earlier.lastOrNull { it.str("type") == "lift" && sets(it).isNotEmpty() }
    if (mine.isEmpty() && again != null) PButton("Same as last time", Modifier.fillMaxWidth().padding(top = 8.dp), tk.surface, tk.fg) { Store.set(path, "sets" to JSONArray(sets(again))) }
}
