package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.blocks.StepView
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Tone
import com.notakari.tsukuri.ui.screens.SourceImage
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val Strip = RoundedCornerShape(0.dp, 0.dp, 8.dp, 8.dp)

// The live value under a block: the page it fetched, or what it made, with pictures shown as pictures.
@Composable
fun StepStrip(step: StepView?, failed: String?, off: Boolean, running: Boolean, referer: String?, onPage: () -> Unit) {
    Column(Modifier.fillMaxWidth().clip(Strip).background(Ink.Bg).padding(horizontal = 10.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        when {
            off -> Body("Turned off", color = Ink.Text3)
            failed != null -> Body(failed, color = Ink.Bad)
            step == null -> Body(if (running) "Running…" else "Not reached", color = Ink.Text3)
            step.page != null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("HTTP ${step.page.status}", if (step.page.status in 200..299) Tone.Ok else Tone.Warn)
                Body("${step.page.size / 1024} KB  ${step.page.title}", Modifier.weight(1f), color = Ink.Text2, maxLines = 1)
                Body("show page", Modifier.clickable(onClick = onPage), color = Ink.Accent)
            }
            else -> Value(step.value, step.count, referer)
        }
    }
}

@Composable
private fun Value(value: JsonElement?, count: Int?, referer: String?) {
    when (value) {
        null, JsonNull -> Body("Nothing came out", color = Ink.Warn)
        is JsonArray -> {
            val total = count ?: value.size
            Pill(if (total == 0) "empty list" else "$total items", if (total == 0) Tone.Warn else Tone.Ok)
            if (value.firstOrNull() is JsonObject) Table(value.take(6).map { it as? JsonObject ?: JsonObject(emptyMap()) }, referer)
            else Values(value.take(12), referer)
        }
        is JsonObject -> Pairs(value, referer)
        is JsonPrimitive -> Mono(value.content.take(400), maxLines = 4)
    }
}

// Rows of objects, one column per field, so a wrong field shows at once.
@Composable
private fun Table(rows: List<JsonObject>, referer: String?) {
    val keys = rows.flatMap { it.keys }.distinct()
    if (keys.isEmpty()) return Body("The items have no fields yet", color = Ink.Warn)
    SelectionContainer {
        Column(Modifier.horizontalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { keys.forEach { Body(it, Modifier.width(width(it)), color = Ink.Text3) } }
            rows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    keys.forEach { key -> Cell(row[key], referer, Modifier.width(width(key))) }
                }
            }
        }
    }
}

private fun width(key: String) = when (key) {
    "image" -> 40.dp
    "number", "time", "status" -> 90.dp
    "title", "name", "desc" -> 220.dp
    else -> 170.dp
}

@Composable
private fun Cell(value: JsonElement?, referer: String?, modifier: Modifier) {
    val text = (value as? JsonPrimitive)?.content ?: value?.toString()
    when {
        value == null -> Mono("missing", modifier, color = Ink.Bad, maxLines = 1)
        looksLikePicture(text) -> SourceImage(text, referer, modifier.height(54.dp).clip(RoundedCornerShape(4.dp)))
        else -> Mono(text.orEmpty(), modifier, maxLines = 1)
    }
}

@Composable
private fun Values(values: List<JsonElement>, referer: String?) {
    val texts = values.map { (it as? JsonPrimitive)?.content ?: it.toString() }
    if (texts.isNotEmpty() && texts.all(::looksLikePicture)) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            texts.forEach { SourceImage(it, referer, Modifier.size(54.dp, 76.dp).clip(RoundedCornerShape(4.dp))) }
        }
    } else {
        SelectionContainer { Column { texts.take(8).forEach { Mono(it, maxLines = 1) } } }
    }
}

@Composable
private fun Pairs(value: JsonObject, referer: String?) {
    if (value.isEmpty()) return Body("The object has no fields yet", color = Ink.Warn)
    SelectionContainer {
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            value.forEach { (key, v) ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    Mono(key, Modifier.width(80.dp), color = Ink.Text3)
                    val text = (v as? JsonPrimitive)?.content
                    when {
                        looksLikePicture(text) -> SourceImage(text, referer, Modifier.size(54.dp, 76.dp).clip(RoundedCornerShape(4.dp)))
                        v is JsonArray -> Mono(v.joinToString { (it as? JsonPrimitive)?.content ?: named(it) }, Modifier.weight(1f), maxLines = 2)
                        else -> Mono(text ?: v.toString(), Modifier.weight(1f), maxLines = 3)
                    }
                }
            }
        }
    }
}

// A person of the cast or a related title, by its name instead of as JSON.
private fun named(value: JsonElement): String = (value as? JsonObject)?.let { o -> listOf("name", "title").firstNotNullOfOrNull { (o[it] as? JsonPrimitive)?.content } } ?: value.toString()

private val pictureEnd = Regex("(?i)\\.(jpe?g|png|webp|gif|avif)(\\?|$)")

fun looksLikePicture(text: String?): Boolean = text != null && text.startsWith("http") && (pictureEnd.containsMatchIn(text) || "/image" in text || "cover" in text.lowercase())
