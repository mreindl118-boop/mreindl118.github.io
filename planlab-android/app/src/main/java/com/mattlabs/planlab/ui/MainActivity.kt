package com.mattlabs.planlab.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import com.mattlabs.planlab.BuildConfig
import com.mattlabs.planlab.R
import com.mattlabs.planlab.core.Checkin
import com.mattlabs.planlab.data.GitHub
import com.mattlabs.planlab.data.Store
import com.mattlabs.planlab.data.UiState
import com.mattlabs.planlab.health.HealthReader
import com.mattlabs.planlab.update.AutoUpdate
import java.time.LocalDateTime
import kotlinx.coroutines.launch

/** One screen: open today's check-in, see that health data is syncing, see the version. */
class MainActivity : ComponentActivity() {
    private val askNotifications = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Store.init(this)
        if (Build.VERSION.SDK_INT >= 33 && !Store.prefs().getBoolean("asked_notif", false)) {
            Store.prefs().edit().putBoolean("asked_notif", true).apply()
            askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent {
            PlanTheme {
                val st by Store.state.collectAsState()
                LaunchedEffect(Unit) { AutoUpdate.checkSoon(this@MainActivity) }
                Home(st)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        Store.syncAsync()
    }
}

@Composable
private fun Home(st: UiState) {
    val tk = t()
    Column(
        Modifier.fillMaxSize().background(tk.bg).verticalScroll(rememberScrollState()).safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Health Coach", Modifier.padding(start = 4.dp, top = 8.dp), style = MaterialTheme.typography.displaySmall, color = tk.fg)
        CheckinCard()
        HealthCard(st)
        if (!st.hasKey || st.error.contains("key")) KeyCard()
        UpdateCard()
    }
}

private val FACES = listOf(R.drawable.face_1, R.drawable.face_2, R.drawable.face_3, R.drawable.face_4, R.drawable.face_5)

@Composable
private fun CheckinCard() {
    val ctx = LocalContext.current
    PCard(color = t().top) {
        Text("How was today?", style = MaterialTheme.typography.headlineSmall, color = t().fg)
        Row(Modifier.fillMaxWidth().padding(vertical = 14.dp)) {
            Checkin.MOODS.forEachIndexed { i, mood ->
                Column(Modifier.weight(1f).clickable { openUrl(ctx, Checkin.url(i + 1, LocalDateTime.now())) }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(FACES[i]), null, Modifier.size(48.dp))
                    Text(mood, color = t().fg, fontSize = 13.sp)
                }
            }
        }
        PButton("Open my log", Modifier.fillMaxWidth()) { openUrl(ctx, Checkin.PAGE) }
    }
}

@Composable
private fun HealthCard(st: UiState) {
    val tk = t()
    val connect = rememberHealthConnect()
    val all = HealthReader.TYPES.size
    PCard {
        Text("Google health data", style = MaterialTheme.typography.titleMedium, color = tk.fg)
        val line = when {
            st.syncing -> "Syncing…"
            !st.health.connected -> "Not connected yet."
            !st.share -> "Saving is off."
            st.syncedAt == 0L -> "Connected. Nothing saved yet."
            else -> "Saved ${ago(st.syncedAt)}."
        }
        Text(line, color = tk.muted, style = MaterialTheme.typography.bodyLarge)
        if (st.health.connected && st.health.granted < all) Text("${st.health.granted} of $all kinds of data allowed.", color = tk.muted, style = MaterialTheme.typography.bodyMedium)
        if (st.error.isNotEmpty()) Text(st.error, color = tk.warn, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (!st.health.connected || st.health.granted < all)
                PButton(if (st.health.connected) "Allow more" else "Connect", Modifier.weight(1f), if (st.health.connected) tk.sunk else tk.accent, if (st.health.connected) tk.fg else tk.onAccent, connect)
            if (st.health.connected) PButton("Sync now", Modifier.weight(1f), tk.sunk, tk.fg) { Store.syncAsync(manual = true) }
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Save to my private GitHub", Modifier.weight(1f), color = tk.fg, style = MaterialTheme.typography.bodyMedium)
            Switch(st.share, { Store.setShare(it) })
        }
    }
}

@Composable
private fun KeyCard() {
    val tk = t()
    val ctx = LocalContext.current
    var key by remember { mutableStateOf("") }
    PCard {
        Text("GitHub key", style = MaterialTheme.typography.titleMedium, color = tk.fg)
        Text("Health data is saved to your private GeneralStorage repo with this key.", color = tk.muted, style = MaterialTheme.typography.bodyMedium)
        OutlinedTextField(key, { key = it }, Modifier.fillMaxWidth().padding(vertical = 10.dp), placeholder = { Text("github_pat_…") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PButton("Make a key", Modifier.weight(1f), tk.sunk, tk.fg) { openUrl(ctx, GitHub.KEY_URL) }
            PButton("Save", Modifier.weight(1f)) { if (key.isNotBlank()) { Store.setKey(key); key = "" } }
        }
    }
}

@Composable
private fun UpdateCard() {
    val tk = t()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var said by remember { mutableStateOf("Updates install on their own.") }
    PCard {
        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium, color = tk.fg)
        Text(said, color = tk.muted, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(12.dp))
        PButton("Check for updates", Modifier.fillMaxWidth(), tk.sunk, tk.fg) {
            said = "Checking…"
            scope.launch { said = AutoUpdate.check(ctx, 0)?.let { "Installing $it…" } ?: "No newer version found." }
        }
    }
}

private fun ago(at: Long): String = DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()

/** Asks Health Connect for every read permission the app uses, then syncs. */
@Composable
private fun rememberHealthConnect(): () -> Unit {
    val ctx = LocalContext.current
    val launcher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { Store.syncAsync(manual = true) }
    return { if (HealthReader.status(ctx) == HealthConnectClient.SDK_AVAILABLE) launcher.launch(HealthReader.ALL) else openHealthConnectStore(ctx) }
}

private fun openHealthConnectStore(ctx: Context) {
    val i = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${HealthReader.PROVIDER}&url=healthconnect%3A%2F%2Fonboarding")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { ctx.startActivity(i) }.onFailure { openUrl(ctx, "https://play.google.com/store/apps/details?id=${HealthReader.PROVIDER}") }
}
