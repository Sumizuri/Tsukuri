package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.Browser
import com.notakari.tsukuri.core.auto.Option
import com.notakari.tsukuri.core.auto.Part
import com.notakari.tsukuri.core.auto.RepairReport
import com.notakari.tsukuri.core.auto.SiteReport
import com.notakari.tsukuri.core.auto.WalkNote
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label

// The lines of a walk as it goes, with a way to stop it.
@Composable
fun WalkNotes(auto: AutoState) {
    // The rows under a finished report already tell how sure each part is.
    val notes = if (auto.running) auto.notes else auto.notes.filterNot { it.text.endsWith("% sure") }
    if (notes.isEmpty() && !auto.running) return
    Column(Modifier.fillMaxWidth().clip(Corner).background(Ink.Raised).padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        notes.forEach { note ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                when (note.state) {
                    WalkNote.State.Looking -> if (auto.running) CircularProgressIndicator(Modifier.size(13.dp), color = Ink.Accent, strokeWidth = 1.5.dp) else Box(Modifier.size(13.dp))
                    WalkNote.State.Found -> Icon(Icons.Outlined.Check, null, Modifier.size(13.dp), tint = Ink.Ok)
                    WalkNote.State.Missing -> Icon(Icons.Outlined.Close, null, Modifier.size(13.dp), tint = Ink.Warn)
                }
                Body(note.text, Modifier.weight(1f), color = if (note.state == WalkNote.State.Looking) Ink.Text2 else Ink.Text1)
            }
        }
        if (auto.running) KitButton("Stop", Icons.Outlined.Stop) { auto.stop() }
    }
}

// What came out: one row for each part with how sure it is. A row opens to show what was checked and the other ways found.
@Composable
fun SiteReportCard(auto: AutoState, report: SiteReport, use: ((Method, Option) -> Unit)?) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        report.problem?.let { Body(it, color = Ink.Warn) }
        report.check?.takeIf { Browser.broker != null }?.let { url ->
            KitButton(if (auto.passing) "Waiting for you" else "Pass the check", Icons.Outlined.VerifiedUser, primary = true, enabled = !auto.passing) { auto.pass(url) }
        }
        report.parts.forEach { PartRow(it, use) }
        report.listing?.let { l ->
            val kind = when (l.medium) { "anime" -> "Videos"; "novel" -> "Novels"; else -> "Comics" }
            Body("$kind in ${java.util.Locale.forLanguageTag(l.language).getDisplayLanguage(java.util.Locale.ENGLISH)}, rated ${l.rating}${if (l.bigCovers) ", with a setting for big covers" else ""}.")
        }
        if (report.parts.isNotEmpty()) Body("Made ${report.how}. ${report.pages} pages were loaded in ${report.millis / 1000} seconds.", color = Ink.Text3)
    }
}

@Composable
fun RepairCard(report: RepairReport, keep: () -> Unit, drop: () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            when {
                !report.broken -> "Everything still works"
                report.changes.isEmpty() -> "Nothing could be mended by itself"
                report.works -> "It works again with these changes"
                else -> "These changes mend a part of it"
            },
            style = Ink.body.copy(fontWeight = FontWeight.Medium),
        )
        report.changes.forEach { Body(it) }
        report.warning?.let { Body(it, color = Ink.Warn) }
        report.after.forEach { PartRow(it, null) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (report.changes.isNotEmpty()) KitButton("Use the changes", primary = true, onClick = keep)
            KitButton(if (report.changes.isNotEmpty()) "Leave it as it was" else "Close", onClick = drop)
        }
    }
}

@Composable
private fun PartRow(part: Part, use: ((Method, Option) -> Unit)?) {
    var open by remember(part) { mutableStateOf(!part.works) }
    val color = if (!part.works) Ink.Bad else if (part.sure >= 80) Ink.Ok else Ink.Warn
    Column(Modifier.fillMaxWidth().clip(Corner).border(1.dp, Ink.Line, Corner).clickable { open = !open }.padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(part.method.title, Modifier.width(130.dp), style = Ink.body)
            Box(Modifier.weight(1f).height(4.dp).clip(Corner).background(Ink.Neutral)) { Box(Modifier.fillMaxWidth(part.sure / 100f).height(4.dp).background(color)) }
            Body(if (part.works) "${part.sure}% sure" else "does not work", color = color)
        }
        if (!open) return@Column
        part.proofs.forEach { proof ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(if (proof.ok) Icons.Outlined.Check else Icons.Outlined.Close, null, Modifier.size(12.dp), tint = if (proof.ok) Ink.Ok else Ink.Bad)
                Body(proof.text, color = Ink.Text2)
            }
        }
        if (use != null && part.options.isNotEmpty()) {
            Label("other ways that were found")
            part.options.forEach { option ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Body(option.title, maxLines = 1)
                        Body(option.sample.joinToString("  ·  ") { it.take(50) }, color = Ink.Text3, maxLines = 1)
                    }
                    KitButton("Use") { use(part.method, option) }
                }
            }
        }
    }
}
