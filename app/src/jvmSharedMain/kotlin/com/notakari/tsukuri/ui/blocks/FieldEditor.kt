package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.blocks.FieldRead
import com.notakari.tsukuri.core.blocks.Fix
import com.notakari.tsukuri.core.blocks.FixKinds
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.Takes
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.Label

// The field names each method's apps read, offered first.
fun namesFor(method: Method): List<String> = com.notakari.tsukuri.core.blocks.IntoBlock.names(method)

// The fields of a list or object block, each on its own line.
@Composable
fun FieldsEditor(fields: List<FieldRead>, page: Boolean, method: Method, names: List<String> = namesFor(method), change: (List<FieldRead>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Label("name", Modifier.width(104.dp))
            Label(if (page) "selector inside the item" else "JSON path inside the item", Modifier.weight(1f))
        }
        fields.forEachIndexed { i, f ->
            FieldLine(f, page, method, named = true, remove = { change(fields.filterIndexed { at, _ -> at != i }) }) { new ->
                change(fields.toMutableList().also { it[i] = new })
            }
        }
        val missing = names.filter { name -> fields.none { it.name == name } }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("add", Modifier.padding(end = 4.dp))
            (missing.take(5).ifEmpty { listOf("field") }).forEach { name ->
                Choice("+ $name", false) { change(fields + FieldRead(name, take = if (name == "image") "image" else "text")) }
            }
        }
    }
}

// The parts of a field that holds small objects, such as a related title or a person of the cast.
private fun parts(name: String): List<FieldRead> =
    if (name == "cast") listOf(FieldRead("name"), FieldRead("image", "img", "image"), FieldRead("role")) else listOf(FieldRead("mangaId", "a", "link"), FieldRead("title", "a"), FieldRead("image", "img", "image"))

// One field: its name, where it is, what to take, and the fixes after.
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FieldLine(f: FieldRead, page: Boolean, method: Method, named: Boolean, remove: (() -> Unit)?, change: (FieldRead) -> Unit) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (named) NamePick(f.name, method, Modifier.width(98.dp)) { change(f.copy(name = it)) }
            Field(f.css, { change(f.copy(css = it)) }, Modifier.weight(1f), placeholder = if (page) "the item itself" else "the item itself", mono = true)
            if (page) TakePick(f.take) { change(f.copy(take = it)) }
            if (remove != null) Icon(Icons.Outlined.Close, "Remove", Modifier.size(16.dp).clickable(onClick = remove), tint = Ink.Text3)
        }
        if (f.or.isNotEmpty()) Column(Modifier.padding(start = if (named) 104.dp else 0.dp, top = 3.dp)) { Fallbacks(f.or) { change(f.copy(or = it)) } }
        FlowRow(Modifier.padding(start = if (named) 104.dp else 0.dp, top = 3.dp), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (page && f.take == "attr") Field(f.attr, { change(f.copy(attr = it)) }, Modifier.width(110.dp), placeholder = "attribute", mono = true)
            if (named) Choice(if (f.many) "all matches" else "first match", f.many) { change(f.copy(many = !f.many)) }
            f.fixes.forEachIndexed { i, fix ->
                FixChip(fix, change = { new -> change(f.copy(fixes = f.fixes.toMutableList().also { it[i] = new })) }) {
                    change(f.copy(fixes = f.fixes.filterIndexed { at, _ -> at != i }))
                }
            }
            if (f.name in setOf("related", "cast") && f.fields.isEmpty()) Choice("+ parts", false) { change(f.copy(many = true, fields = parts(f.name))) }
            Choice("+ or", false) { change(f.copy(or = f.or + "")) }
            AddFix { kind -> change(f.copy(fixes = f.fixes + Fix(kind))) }
        }
        if (f.fields.isNotEmpty()) {
            Column(Modifier.padding(start = 14.dp, top = 5.dp)) {
                Label("what each ${f.name} has", Modifier.padding(bottom = 3.dp))
                FieldsEditor(f.fields, page, method, parts(f.name).map { it.name }) { change(f.copy(fields = it)) }
            }
        }
    }
}

@Composable
private fun NamePick(name: String, method: Method, modifier: Modifier, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Field(name, change, Modifier, placeholder = "name", mono = true)
        Box(Modifier.align(Alignment.CenterEnd).size(18.dp).clickable { open = true }, contentAlignment = Alignment.Center) {
            Text("▾", style = Ink.small.copy(color = Ink.Text3))
        }
        DropdownMenu(open, { open = false }) {
            namesFor(method).forEach { n -> DropdownMenuItem({ Text(n, style = Ink.code) }, { change(n); open = false }) }
        }
    }
}

@Composable
private fun TakePick(take: String, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Choice((Takes.page.firstOrNull { it.first == take }?.second ?: take) + " ▾", true) { open = true }
        DropdownMenu(open, { open = false }) {
            Takes.page.forEach { (id, title) -> DropdownMenuItem({ Text(title, style = Ink.body) }, { change(id); open = false }) }
        }
    }
}

@Composable
private fun FixChip(fix: Fix, change: (Fix) -> Unit, remove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Choice(FixKinds.title(fix.kind) + "  ×", true) { remove() }
        if (FixKinds.needs(fix.kind) >= 1) Field(fix.a, { change(fix.copy(a = it)) }, Modifier.width(110.dp), placeholder = if (fix.kind == "regex") "pattern" else "text", mono = true)
        if (FixKinds.needs(fix.kind) >= 2) Field(fix.b, { change(fix.copy(b = it)) }, Modifier.width(90.dp), placeholder = "with", mono = true)
    }
}

@Composable
private fun AddFix(add: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.clickable { open = true }.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Add, null, Modifier.size(13.dp), tint = Ink.Text3)
            Text("fix", style = Ink.small.copy(color = Ink.Text3))
        }
        DropdownMenu(open, { open = false }) {
            FixKinds.all.forEach { (id, title) -> DropdownMenuItem({ Text(title, style = Ink.body) }, { add(id); open = false }) }
        }
    }
}
