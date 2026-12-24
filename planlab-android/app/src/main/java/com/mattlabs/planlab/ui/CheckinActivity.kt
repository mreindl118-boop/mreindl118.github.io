package com.mattlabs.planlab.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.mattlabs.planlab.core.Checkin
import java.time.LocalDateTime

/** Opens the Daily check-in page. The widget goes through here so the date is right when it's tapped, not when it was drawn. */
class CheckinActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        openUrl(this, Checkin.url(intent.getIntExtra(MOOD, 0), LocalDateTime.now()))
        finish()
    }

    companion object { const val MOOD = "mood" }
}

fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, "No app here can open that link", Toast.LENGTH_LONG).show() }
}
