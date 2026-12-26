package com.mattlabs.planlab.data

import android.content.Context
import android.content.SharedPreferences
import com.mattlabs.planlab.BuildConfig
import com.mattlabs.planlab.core.HealthData
import com.mattlabs.planlab.core.LogBook
import com.mattlabs.planlab.health.HealthReader
import com.mattlabs.planlab.health.Hourly
import com.mattlabs.planlab.health.HourlyRead
import com.mattlabs.planlab.health.HourlyReader
import com.mattlabs.planlab.notify.Notifier
import com.mattlabs.planlab.notify.Reminder
import com.mattlabs.planlab.widget.CheckinWidget
import android.os.Build
import androidx.glance.appwidget.updateAll
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class UiState(
    val hasKey: Boolean = false,
    /** What Matt logged. */
    val log: LogBook = LogBook(),
    /** One number per metric per day. */
    val health: HealthData = HealthData.EMPTY,
    /** The last days hour by hour, once read. */
    val hourly: HourlyRead? = null,
    val syncing: Boolean = false,
    /** When data last reached GitHub, or 0. */
    val syncedAt: Long = 0,
    val error: String = "",
    val share: Boolean = true,
)

/** Matt's log and health data: kept on the phone, and copied to his private GeneralStorage repo. */
object Store {
    private const val HOURLY_GAP = 150 * 60_000L
    private lateinit var app: Context
    private lateinit var prefs: SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Mutex()
    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> get() = _state

    @Synchronized
    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        // The name and keys are planLAB's, so the GitHub key and sync settings carry over.
        prefs = app.getSharedPreferences("planlab", Context.MODE_PRIVATE)
        _state.value = UiState(
            hasKey = token() != null, log = readLog(),
            health = HealthData.fromJson(runCatching { healthFile().readText() }.getOrNull()),
            syncedAt = prefs.getLong("synced_at", 0), share = prefs.getBoolean("share_health", true),
        )
    }

    fun prefs(): SharedPreferences = prefs
    private fun healthFile() = File(app.filesDir, "health.json")
    private fun logFile() = File(app.filesDir, "checkin.json")
    private fun token(): String? = prefs.getString("key", null)?.takeIf { it.isNotBlank() }

    fun setKey(k: String) {
        prefs.edit().putString("key", k.trim()).apply()
        _state.update { it.copy(hasKey = true, error = "") }
        SyncWorker.now(app, manual = true)
    }

    fun setShare(on: Boolean) {
        prefs.edit().putBoolean("share_health", on).apply()
        _state.update { it.copy(share = on) }
        if (on) SyncWorker.now(app, manual = true)
    }

    // ---------- the log
    private fun readLog(): LogBook {
        val f = logFile()
        if (!f.exists()) return LogBook()
        return runCatching { LogBook.parse(JSONObject(f.readText())) }.getOrElse {
            // Never write over a log that can't be read: set it aside and start from the copy on GitHub.
            f.renameTo(File(app.filesDir, "checkin-unreadable-${System.currentTimeMillis()}.json"))
            LogBook()
        }
    }

    @Synchronized
    private fun changeLog(change: (LogBook) -> LogBook) {
        val next = change(_state.value.log)
        val tmp = File(app.filesDir, "checkin.tmp")
        tmp.writeText(next.toJson().toString())
        tmp.renameTo(logFile())
        _state.update { it.copy(log = next) }
    }

    fun set(path: String, vararg fields: Pair<String, Any?>) = logged { it.set(path, fields.toMap(), System.currentTimeMillis()) }
    fun remove(path: String) = logged { it.remove(path, System.currentTimeMillis()) }

    private fun logged(change: (LogBook) -> LogBook) {
        changeLog(change)
        SyncWorker.logSoon(app)
        scope.launch { runCatching { CheckinWidget().updateAll(app) } }
    }

    /** log/checkin.json holds the whole log. Both copies are merged, so neither side loses an entry. */
    private fun pushLog(gh: GitHub) {
        val remote = gh.json(LOG)
        val saved = remote?.let { LogBook.parse(it.first) }
        if (saved != null) changeLog { it.merge(saved) }
        val mine = _state.value.log
        if (mine.docs.isEmpty() || (saved != null && mine.same(saved))) return
        gh.put(LOG, mine.toJson().toString(), remote?.second, "Health Coach: log")
    }

    /** Sends only the log. True when there is nothing left to send. */
    suspend fun syncLog(): Boolean = withContext(Dispatchers.IO) {
        val k = token()
        if (k == null || !_state.value.share) return@withContext true
        lock.withLock { attempt { pushLog(GitHub(k)) } == null }
    }

    // ---------- sync
    /** Reads Health Connect for the screen, without uploading. */
    fun readAsync() { scope.launch { lock.withLock { attempt { readHealth() }; attempt { readHourly() } } } }

    /** Reads Health Connect, then uploads what's new. [manual] skips the wait between uploads. One failed part never stops the others. */
    suspend fun sync(manual: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        lock.withLock {
            _state.update { it.copy(syncing = true) }
            val failed = linkedMapOf<String, Exception>()
            suspend fun part(name: String, block: suspend () -> Unit) { attempt(block)?.let { failed[name] = it } }
            try {
                val k = token()
                val gh = if (k != null && _state.value.share) GitHub(k) else null
                if (gh != null) part("your log") { pushLog(gh) }
                part("reading daily health data") { readHealth() }
                part("reading hourly health data") { readHourly() }
                if (gh != null) {
                    if (_state.value.health.connected) {
                        part("daily health data") { pushDaily(gh, manual) }
                        part("hourly health data") { pushHourly(gh, manual) }
                    }
                    part("the sync report") { report(gh, failed) }
                    if (failed.isEmpty()) {
                        val now = System.currentTimeMillis()
                        prefs.edit().putLong("synced_at", now).apply()
                        _state.update { it.copy(syncedAt = now) }
                    }
                }
            } finally {
                _state.update { it.copy(syncing = false, error = failed.entries.firstOrNull()?.let { (part, e) -> describe(part, e) } ?: "") }
            }
            failed.isEmpty()
        }
    }

    private suspend fun attempt(block: suspend () -> Unit): Exception? = try {
        block(); null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        e
    }

    private suspend fun readHealth() {
        val h = HealthReader(app).read(LocalDate.now())
        val old = _state.value.health
        // A read that comes back empty (no permission, or refused in the background) never replaces saved numbers.
        if (h.days.isEmpty()) {
            _state.update { it.copy(health = old.copy(connected = h.connected, granted = h.granted)) }
            return
        }
        healthFile().writeText(h.toJson().toString())
        _state.update { it.copy(health = h) }
    }

    private suspend fun readHourly() {
        val read = HourlyReader(app).read(LocalDate.now(), Instant.now(), if (prefs.getBoolean("hourly_loaded", false)) 7 else 30) ?: return
        _state.update { it.copy(hourly = read) }
    }

    /** log/health.json: one number per metric per day for 30 days. Sent in the morning and again in the evening. */
    private fun pushDaily(gh: GitHub, manual: Boolean) {
        val h = _state.value.health
        if (h.days.isEmpty()) return
        val slot = "${LocalDate.now()}-${if (LocalTime.now().hour >= 18) "pm" else "am"}"
        if (!manual && prefs.getString("health_pushed", "") == slot) return
        val doc = h.toJson().put("updated", System.currentTimeMillis()).put("app", BuildConfig.VERSION_NAME)
        gh.put("log/health.json", doc.toString(1), gh.json("log/health.json")?.second, "Health Coach: daily health summary ${LocalDate.now()}")
        prefs.edit().putString("health_pushed", slot).apply()
    }

    /** Hour-by-hour rows and workouts, one file per month: log/hourly/2026-12.json. */
    private fun pushHourly(gh: GitHub, manual: Boolean) {
        val now = System.currentTimeMillis()
        if (!manual && now - prefs.getLong("hourly_at", 0) < HOURLY_GAP) return
        val read = _state.value.hourly ?: return
        val shas = mutableMapOf<String, String>()
        // gh.json throws when offline and returns null only for 404, so a bad connection can't overwrite a month.
        val months = Hourly.months(read, ZoneId.systemDefault(), Instant.now()) { m ->
            gh.json("log/hourly/$m.json")?.also { shas[m] = it.second }?.first
        }
        for ((m, doc) in months) gh.put("log/hourly/$m.json", doc.toString(), shas[m], "Health Coach: hourly data $m")
        prefs.edit().putLong("hourly_at", now).apply()
        if (read.hours.isNotEmpty() && read.sleep != null && read.workouts != null) prefs.edit().putBoolean("hourly_loaded", true).apply()
    }

    /** log/sync-status.json: which parts failed and why, so Claude can see it without a screenshot. Holds no health numbers. Sent when it changes. */
    private fun report(gh: GitHub, failed: Map<String, Exception>) {
        val read = _state.value.hourly
        val doc = JSONObject().put("app", BuildConfig.VERSION_NAME).put("android", Build.VERSION.SDK_INT)
            .put("kinds_allowed", _state.value.health.granted)
            .put("hourly", JSONObject().put("read", read != null).put("hours", read?.hours?.isNotEmpty() == true).put("sleep", read?.sleep != null).put("workouts", read?.workouts != null))
            .put("reminder", JSONObject().put("allowed", Notifier.allowed(app)).put("last_shown", prefs.getString(Reminder.SHOWN, null) ?: JSONObject.NULL))
            .put("failed", JSONObject().also { o -> failed.forEach { (part, e) -> o.put(part, "${e.javaClass.simpleName}: ${e.message?.take(200)}") } })
        val text = doc.toString(1)
        if (prefs.getString("reported", "") == text) return
        gh.put("log/sync-status.json", doc.put("updated", Instant.now().toString()).toString(1), gh.json("log/sync-status.json")?.second, "Health Coach: sync status")
        prefs.edit().putString("reported", text).apply()
    }

    private fun describe(part: String, e: Exception): String = when {
        e is GitHub.HttpError && (e.code == 401 || e.code == 403) -> "GitHub refused the key. Paste a new one below."
        e is GitHub.HttpError && e.code == 404 -> "The key can't see GeneralStorage. Paste a new one below."
        e is java.io.IOException && e !is GitHub.HttpError -> "No connection to GitHub. It tries again on its own."
        else -> "A problem with $part: ${e.javaClass.simpleName} ${e.message?.take(120) ?: ""}".trim()
    }

    private const val LOG = "log/checkin.json"
}
