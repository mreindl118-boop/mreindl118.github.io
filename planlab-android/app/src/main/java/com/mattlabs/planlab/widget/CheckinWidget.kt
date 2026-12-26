package com.mattlabs.planlab.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.mattlabs.planlab.R
import com.mattlabs.planlab.core.Checkin
import com.mattlabs.planlab.core.num
import com.mattlabs.planlab.data.Store
import com.mattlabs.planlab.notify.Reminder
import java.time.Instant
import java.time.LocalDateTime

private val INK = ColorProvider(day = Color(0xFF1D1A2B), night = Color(0xFFF6F2E6))
private val TOP = ColorProvider(day = Color(0xFFFFC93C), night = Color(0xFF3D2F06))
private val PICKED = ColorProvider(day = Color(0xFFFFE9A8), night = Color(0xFF7A6118))
val FACES = listOf(R.drawable.face_1, R.drawable.face_2, R.drawable.face_3, R.drawable.face_4, R.drawable.face_5)
private val MOOD = ActionParameters.Key<Int>("mood")

/** Five faces. A tap logs that mood for today, without opening anything. */
class CheckinWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        Store.init(context)
        provideContent {
            val st by Store.state.collectAsState()
            val picked = st.log.day(Checkin.day(LocalDateTime.now()))?.num("mood")
            Column(GlanceModifier.fillMaxSize().background(TOP).cornerRadius(24.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
                Row(GlanceModifier.fillMaxWidth()) {
                    Checkin.MOODS.forEachIndexed { i, mood ->
                        val on = picked == i + 1
                        val cell = GlanceModifier.defaultWeight().padding(vertical = 2.dp).cornerRadius(14.dp).clickable(actionRunCallback<LogMood>(actionParametersOf(MOOD to i + 1)))
                        Column(if (on) cell.background(PICKED) else cell, horizontalAlignment = Alignment.CenterHorizontally) {
                            Image(ImageProvider(FACES[i]), if (on) "$mood, logged" else mood, GlanceModifier.size(40.dp))
                            Text(mood, style = TextStyle(color = INK, fontSize = 12.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium), maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

class LogMood : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val mood = parameters[MOOD] ?: return
        Store.init(context)
        val day = Checkin.day(LocalDateTime.now())
        Store.set("days/$day", "date" to "$day", "mood" to mood, "moodAt" to Instant.now().toString())
        Reminder.clear(context)
        CheckinWidget().update(context, glanceId)
    }
}

/** Keeps planLAB's class name, so a planLAB Today widget already on the home screen turns into this one. */
class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CheckinWidget()
}
