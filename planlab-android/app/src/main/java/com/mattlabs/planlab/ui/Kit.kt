package com.mattlabs.planlab.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

@Composable
fun t(): Tokens = LocalTokens.current

@Composable
fun PCard(modifier: Modifier = Modifier, color: Color = t().surface, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(color).padding(16.dp), content = content)

@Composable
fun PButton(text: String, modifier: Modifier = Modifier, color: Color = t().accent, fg: Color = t().onAccent, onClick: () -> Unit) =
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(color).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 13.dp), contentAlignment = Alignment.Center) {
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge)
    }

@Composable
fun Title(text: String) = Text(text, style = MaterialTheme.typography.headlineSmall, color = t().fg)

@Composable
fun Soft(text: String, modifier: Modifier = Modifier, color: Color = t().muted) = Text(text, modifier, color = color, style = MaterialTheme.typography.bodyMedium)

/** A small heading over a row of choices. */
@Composable
fun Ask(text: String) = Text(text, Modifier.padding(top = 14.dp, bottom = 8.dp), color = t().fg, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyLarge)

@Composable
fun Chip(text: String, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(if (on) t().accent else t().sunk)
            .selectable(selected = on, role = Role.Button, onClick = onClick).heightIn(min = 46.dp).widthIn(min = 46.dp).padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (on) t().onAccent else t().fg, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center) }

/** Choices of equal width in one row. */
@Composable
fun ChipRow(options: List<String>, isOn: (Int) -> Boolean, onPick: (Int) -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, o -> Chip(o, isOn(i), Modifier.weight(1f)) { onPick(i) } }
    }

/** Choices that wrap onto more rows. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipFlow(options: List<String>, isOn: (Int) -> Boolean, onPick: (Int) -> Unit) =
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, o -> Chip(o, isOn(i)) { onPick(i) } }
    }

@Composable
fun Line(content: @Composable RowScope.() -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

/** Text that acts as a small button. */
@Composable
fun Link(text: String, onClick: () -> Unit) = Text(text, Modifier.clickable(role = Role.Button, onClick = onClick).padding(vertical = 14.dp), color = t().accent, fontWeight = FontWeight.SemiBold)

fun openUrl(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { Toast.makeText(ctx, "No app here can open that link", Toast.LENGTH_LONG).show() }
}
