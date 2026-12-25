package com.mattlabs.planlab.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** What Health Connect shows when Matt asks why Health Coach wants his data. Required for the permission screen. */
class PrivacyActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PlanTheme {
                val tk = t()
                Column(Modifier.fillMaxSize().background(tk.bg).statusBarsPadding().padding(24.dp)) {
                    Text("How Health Coach uses your health data", style = MaterialTheme.typography.headlineSmall, color = tk.fg)
                    Spacer(Modifier.height(12.dp))
                    for (line in listOf(
                        "Health Coach reads sleep, heart, activity, body and nutrition data so you and Claude can see patterns in your days.",
                        "It only reads. It never writes to Health Connect.",
                        "It saves what you log, daily and hourly numbers, sleep and workouts to your own private GeneralStorage repository on GitHub, where Claude can read them. You can turn that off on the app's main screen.",
                        "No ads, no analytics, no other servers.",
                    )) { Text(line, color = tk.fg, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(bottom = 12.dp)) }
                }
            }
        }
    }
}
