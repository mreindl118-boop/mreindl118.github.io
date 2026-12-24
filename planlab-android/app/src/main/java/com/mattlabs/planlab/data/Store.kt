package com.mattlabs.planlab.data

import android.content.Context
import android.content.SharedPreferences
import com.mattlabs.planlab.BuildConfig
import com.mattlabs.planlab.core.HealthData
import com.mattlabs.planlab.health.HealthReader
import com.mattlabs.planlab.health.Hourly
import com.mattlabs.planlab.health.HourlyReader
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

data class UiState(
    val hasKey: Boolean = false,
    val health: HealthData = HealthData.EMPTY,
    val syncing: Boolean = false,
    /** When data last reached GitHub, or 0. */
    val syncedAt: Long = 0,
    val error: String = "",
    val share: Boolean = true,
)

/** Reads Health Connect and saves it to Matt's private GeneralStorage repo. */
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
            hasKey = token() != null, health = HealthData.fromJson(runCatching { file().readText() }.getOrNull()),
            syncedAt = prefs.getLong("synced_at", 0), share = prefs.getBoolean("share_health", true),
        )
    }

    fun prefs(): SharedPreferences = prefs
    private fun file() = File(app.filesDir, "health.json")
    private fun token(): String? = prefs.getString("key", null)?.takeIf { it.isNotBlank() }

    fun setKey(k: String) {
        prefs.edit().putString("key", k.trim()).apply()
        _state.update { it.copy(hasKey = true, error = "") }
        syncAsync(manual = true)
    }

    fun setShare(on: Boolean) {
        prefs.edit().putBoolean("share_health", on).apply()
        _state.update { it.copy(share = on) }
        if (on) syncAsync(manual = true)
    }

    fun syncAsync(manual: Boolean = false) { scope.launch { sync(manual) } }

    /** Reads Health Connect, then uploads what's new. [manual] skips the wait between uploads. */
    suspend fun sync(manual: Boolean = false) = withContext(Dispatchers.IO) {
        lock.withLock {
            _state.update { it.copy(syncing = true) }
            var error = ""
            try {
                readHealth()
                val k = token()
                if (k != null && _state.value.share && _state.value.health.connected) {
                    val gh = GitHub(k)
                    val sent = pushDaily(gh, manual)
                    if (pushHourly(gh, manual) || sent) {
                        val now = System.currentTimeMillis()
                        prefs.edit().putLong("synced_at", now).apply()
                        _state.update { it.copy(syncedAt = now) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = describe(e)
            } finally {
                _state.update { it.copy(syncing = false, error = error) }
            }
        }
    }

    private suspend fun readHealth() {
        val h = HealthReader(app).read(LocalDate.now())
        val old = _state.value.health
        // A read that comes back empty (no permission, or refused in the background) never replaces saved numbers.
        if (h.days.isEmpty()) {
            _state.update { it.copy(health = old.copy(connected = h.connected, granted = h.granted)) }
            return
        }
        file().writeText(h.toJson().toString())
        _state.update { it.copy(health = h) }
    }

    /** log/health.json: one number per metric per day for 30 days. Sent in the morning and again in the evening. */
    private fun pushDaily(gh: GitHub, manual: Boolean): Boolean {
        val h = _state.value.health
        if (h.days.isEmpty()) return false
        val slot = "${LocalDate.now()}-${if (LocalTime.now().hour >= 18) "pm" else "am"}"
        if (!manual && prefs.getString("health_pushed", "") == slot) return false
        val doc = h.toJson().put("updated", System.currentTimeMillis()).put("app", BuildConfig.VERSION_NAME)
        gh.put("log/health.json", doc.toString(1), gh.json("log/health.json")?.second, "Health Coach: daily health summary ${LocalDate.now()}")
        prefs.edit().putString("health_pushed", slot).apply()
        return true
    }

    /** Hour-by-hour rows and workouts, one file per month: log/hourly/2026-12.json. Returns true when it checked GitHub. */
    private suspend fun pushHourly(gh: GitHub, manual: Boolean): Boolean {
        val now = System.currentTimeMillis()
        if (!manual && now - prefs.getLong("hourly_at", 0) < HOURLY_GAP) return false
        val first = !prefs.getBoolean("hourly_loaded", false)
        val read = HourlyReader(app).read(LocalDate.now(), Instant.now(), if (first) 30 else 7) ?: return false
        val shas = mutableMapOf<String, String>()
        // gh.json throws when offline and returns null only for 404, so a bad connection can't overwrite a month.
        val months = Hourly.months(read, ZoneId.systemDefault(), Instant.now()) { m ->
            gh.json("log/hourly/$m.json")?.also { shas[m] = it.second }?.first
        }
        for ((m, doc) in months) gh.put("log/hourly/$m.json", doc.toString(), shas[m], "Health Coach: hourly data $m")
        prefs.edit().putLong("hourly_at", now).apply()
        if (first && read.hours.isNotEmpty() && read.sleep != null && read.workouts != null) prefs.edit().putBoolean("hourly_loaded", true).apply()
        return true
    }

    private fun describe(e: Exception): String = when {
        e is GitHub.HttpError && (e.code == 401 || e.code == 403) -> "GitHub refused the key. Paste a new one below."
        e is GitHub.HttpError && e.code == 404 -> "The key can't see GeneralStorage. Paste a new one below."
        e is GitHub.HttpError -> "GitHub answered with error ${e.code}. The next sync tries again."
        else -> "Couldn't sync. The next sync tries again."
    }
}
