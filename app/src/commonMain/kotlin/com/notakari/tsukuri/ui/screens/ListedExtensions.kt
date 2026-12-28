package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBox
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.ExtensionList
import com.notakari.tsukuri.core.ListedExtension
import com.notakari.tsukuri.core.Standing
import com.notakari.tsukuri.core.Trash
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.ExtensionShop
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.HLine
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Panel
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Tone

// More than this many at once is asked about first.
private const val Many = 50

// How many languages are shown before the rest is asked for.
private const val Languages = 8

// What a list offers, with filters, boxes to pick and one button for all that is picked or shown.
@Composable
fun ListedExtensions(shop: ExtensionShop, list: ExtensionList) {
    var asked by remember(shop.picked, shop.find, shop.language, shop.standing, shop.adult) { mutableStateOf<Ask?>(null) }
    Field(shop.find, { shop.find = it }, Modifier.fillMaxWidth().padding(top = 8.dp), placeholder = "Find in ${list.items.size} extensions by name or language")
    Filters(shop, list)
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val get = shop.toGet
        val picked = shop.picked.size
        val updates = get.isNotEmpty() && get.all { shop.standingOf(it) == Standing.Update }
        val word = if (updates) "Update" else "Install"
        val what = when {
            get.isEmpty() -> if (picked == 0 && shop.items.isNotEmpty()) "All installed" else "Install"
            picked > 0 -> "$word ${get.size} picked"
            get.size == 1 -> word
            else -> "$word all ${get.size}"
        }
        KitButton(what, Icons.Outlined.FileDownload, primary = true, enabled = !shop.busy && get.isNotEmpty()) { if (get.size > Many) asked = Ask.Get else shop.get(get) }
        if (shop.toRemove.isNotEmpty()) KitButton("Remove ${shop.toRemove.size} picked", Icons.Outlined.Delete, enabled = !shop.busy) { asked = Ask.Remove }
        if (picked == 0) KitButton("Pick all shown", enabled = shop.items.isNotEmpty()) { shop.picked = shop.items.map { it.packageName }.toSet() }
        else KitButton("Pick none") { shop.picked = emptySet() }
    }
    asked?.let { ask ->
        val things = if (ask == Ask.Get) shop.toGet else shop.toRemove
        Panel(Modifier.fillMaxWidth().padding(top = 8.dp), border = Ink.Accent) {
            Body(
                if (ask == Ask.Get) "Install ${things.size} extensions? Each one is a download of its own, so this can take some minutes. You can stop at any time."
                else "Move ${things.size} installed extensions to the ${Trash.name}?",
            )
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KitButton(if (ask == Ask.Get) "Install ${things.size}" else "Remove ${things.size}", primary = ask == Ask.Get) {
                    asked = null
                    if (ask == Ask.Get) shop.get(things) else shop.remove(things)
                }
                KitButton("Cancel") { asked = null }
            }
        }
    }
    shop.run?.let { Progress(shop, it) }
    // The list scrolls by itself, so thousands of lines cost no more than the ones in sight.
    LazyColumn(Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(max = 440.dp).clip(Corner).border(1.dp, Ink.Line, Corner)) {
        items(shop.items, key = { it.packageName + it.version + it.jarUrl }) { item -> Line(shop, item) }
        if (shop.items.isEmpty()) item { Body("Nothing in this list matches", Modifier.padding(10.dp), color = Ink.Text3) }
    }
}

private enum class Ask { Get, Remove }

@Composable
private fun Filters(shop: ExtensionShop, list: ExtensionList) {
    var all by remember(list) { mutableStateOf(false) }
    val tight = Arrangement.spacedBy(4.dp)
    FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = tight, verticalArrangement = tight) {
        val counts = shop.counts
        Choice("All ${counts.values.sum()}", shop.standing == null) { shop.standing = null }
        Standing.entries.forEach { standing ->
            val count = counts[standing] ?: 0
            if (count > 0 || shop.standing == standing) Choice("${standing.title} $count", shop.standing == standing) { shop.standing = standing }
        }
        if (list.items.any { it.adult }) Choice(if (shop.adult) "Hide 18+" else "18+ is hidden", !shop.adult) { shop.adult = !shop.adult }
    }
    if (list.languages.size < 2) return
    FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = tight, verticalArrangement = tight) {
        Choice("Every language", shop.language == null) { shop.language = null }
        list.languages.filterIndexed { at, (language, _) -> all || at < Languages || language == shop.language }.forEach { (language, count) ->
            Choice("$language $count", shop.language == language) { shop.language = language.takeIf { it != shop.language } }
        }
        if (list.languages.size > Languages) Choice(if (all) "Fewer" else "${list.languages.size - Languages} more", false) { all = !all }
    }
}

@Composable
private fun Progress(shop: ExtensionShop, run: ExtensionShop.Run) {
    val done = run.done + run.failed
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Body("$done of ${run.total}" + if (run.failed > 0) ", ${run.failed} failed" else "", color = Ink.Text2)
            Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(4.dp).clip(Corner).background(Ink.Neutral)) {
                Box(Modifier.fillMaxWidth(done.toFloat() / run.total).height(4.dp).background(Ink.Accent))
            }
        }
        KitButton("Stop", Icons.Outlined.Stop) { shop.stop() }
    }
}

@Composable
private fun Line(shop: ExtensionShop, item: ListedExtension) {
    val picked = item.packageName in shop.picked
    val standing = shop.standingOf(item)
    Column {
        Row(Modifier.fillMaxWidth().clickable { shop.pick(item) }.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(if (picked) Icons.Outlined.CheckBox else Icons.Outlined.CheckBoxOutlineBlank, if (picked) "Picked" else "Not picked", Modifier.size(17.dp), tint = if (picked) Ink.Accent else Ink.Text3)
            Column(Modifier.weight(1f)) {
                Body(item.name, maxLines = 1)
                val version = when {
                    item.version == ListedExtension.OneFile -> ""
                    standing == Standing.Update -> "${shop.versionOf(item)} here, ${item.version} in the list"
                    else -> item.version
                }
                val languages = item.languages.take(6).joinToString() + if (item.languages.size > 6) " and more" else ""
                Mono(listOf(version, languages).filter { it.isNotBlank() }.joinToString("  "), color = Ink.Text3, maxLines = 1)
                shop.broken[item.packageName]?.let { Body(it, color = Ink.Bad, maxLines = 2) }
            }
            if (item.adult) Pill("18+", Tone.Warn)
            when (standing) {
                Standing.Here -> KitButton("Open") { shop.open(item) }
                Standing.Update -> KitButton("Update", enabled = !shop.busy) { shop.get(listOf(item)) }
                Standing.New -> KitButton("Install", enabled = !shop.busy) { shop.get(listOf(item)) }
            }
        }
        HLine()
    }
}
