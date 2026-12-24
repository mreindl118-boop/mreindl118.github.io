package com.mattlabs.planlab.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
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
import com.mattlabs.planlab.ui.CheckinActivity

private val INK = ColorProvider(day = Color(0xFF1D1A2B), night = Color(0xFFF6F2E6))
private val TOP = ColorProvider(day = Color(0xFFFFC93C), night = Color(0xFF3D2F06))
private val FACES = listOf(R.drawable.face_1, R.drawable.face_2, R.drawable.face_3, R.drawable.face_4, R.drawable.face_5)

/** Five faces. A tap opens the Daily check-in page and logs that mood for today. */
class CheckinWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) = provideContent {
        Column(GlanceModifier.fillMaxSize().background(TOP).cornerRadius(24.dp).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalAlignment = Alignment.CenterHorizontally) {
            Row(GlanceModifier.fillMaxWidth()) {
                Checkin.MOODS.forEachIndexed { i, mood ->
                    // Each face needs its own action, or Android treats the five taps as the same one.
                    val open = Intent(context, CheckinActivity::class.java).setAction("checkin.${i + 1}").putExtra(CheckinActivity.MOOD, i + 1).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    Column(GlanceModifier.defaultWeight().padding(vertical = 2.dp).clickable(actionStartActivity(open)), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(ImageProvider(FACES[i]), mood, GlanceModifier.size(40.dp))
                        Text(mood, style = TextStyle(color = INK, fontSize = 12.sp, fontWeight = FontWeight.Medium), maxLines = 1)
                    }
                }
            }
        }
    }
}

/** Keeps planLAB's class name, so a planLAB Today widget already on the home screen turns into this one. */
class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = CheckinWidget()
}
