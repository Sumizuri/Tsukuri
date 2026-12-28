package com.notakari.tsukuri.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Article
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DataObject
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.LocalNarrow

private val skipped = setOf(".git", "node_modules", ".idea", ".gradle", "build")

private class TreeRow(val file: File, val depth: Int)

// The folder as a tree of files, or a flat list of matches while a name is typed.
@Composable
fun FileTree(root: File, current: File?, stamp: Int, expanded: Set<String>, onToggle: (File) -> Unit, onOpen: (File) -> Unit, modifier: Modifier = Modifier) {
    var find by remember { mutableStateOf("") }
    var making by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }
    val rows = remember(root, expanded, find, stamp) {
        if (find.isBlank()) rowsOf(root, expanded, 0) else matches(root, find)
    }
    Column(modifier.fillMaxHeight().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Field(find, { find = it }, Modifier.weight(1f), placeholder = "Go to file")
            Icon(Icons.Outlined.Add, "New file", Modifier.padding(start = 4.dp).size(26.dp).clip(Corner).clickable { making = !making }.padding(5.dp), tint = Ink.Text2)
        }
        if (making) {
            val base = current?.parentFile?.takeIf { it.startsWith(root) } ?: root
            Body("New file in ${base.relativeToOrNull(root)?.path?.ifEmpty { root.name } ?: base.name}", Modifier.padding(top = 6.dp), color = Ink.Text3)
            fun create() {
                val file = File(base, name.trim())
                problem = when {
                    name.isBlank() -> "Type a name"
                    !file.canonicalFile.startsWith(root.canonicalFile) -> "That is outside the folder"
                    file.exists() -> "That file already exists"
                    else -> runCatching { file.parentFile?.mkdirs(); file.writeText(""); null }.getOrElse { it.message }
                }
                if (problem == null) { making = false; name = ""; onOpen(file) }
            }
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Field(name, { name = it }, Modifier.weight(1f), placeholder = "name.js or folder/name.js", mono = true, onDone = ::create)
                KitButton("Create", enabled = name.isNotBlank()) { create() }
            }
            problem?.let { Body(it, color = Ink.Bad) }
        }
        LazyColumn(Modifier.weight(1f).padding(top = 6.dp)) {
            items(rows, key = { it.file.path }) { row ->
                val dir = row.file.isDirectory
                val open = row.file.path in expanded
                val picked = row.file == current
                Row(
                    Modifier.fillMaxWidth().clip(Corner).background(if (picked) Ink.Picked else Color.Transparent)
                        .clickable { if (dir) onToggle(row.file) else onOpen(row.file) }
                        .padding(start = (4 + row.depth * 12).dp, top = if (LocalNarrow.current) 9.dp else 3.dp, bottom = if (LocalNarrow.current) 9.dp else 3.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (dir) Icon(if (open) Icons.Outlined.ExpandMore else Icons.Outlined.ChevronRight, null, Modifier.size(14.dp), tint = Ink.Text3)
                    Icon(iconOf(row.file), null, Modifier.size(14.dp), tint = if (dir) Ink.Text2 else colorOf(row.file))
                    Text(
                        if (find.isBlank()) row.file.name else row.file.relativeTo(root).invariantSeparatorsPath,
                        style = Ink.small.copy(color = if (picked) Ink.Text1 else Ink.Text2),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun rowsOf(folder: File, expanded: Set<String>, depth: Int): List<TreeRow> {
    val children = folder.listFiles().orEmpty()
        .filter { it.name !in skipped && !(it.isDirectory && it.name.startsWith(".")) }
        .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
    return children.flatMap { child ->
        listOf(TreeRow(child, depth)) + if (child.isDirectory && child.path in expanded) rowsOf(child, expanded, depth + 1) else emptyList()
    }
}

private fun matches(root: File, find: String): List<TreeRow> {
    val words = find.lowercase().split(' ', '/').filter { it.isNotBlank() }
    return root.walkTopDown { it == root || it.name !in skipped && !it.name.startsWith(".") }
        .filter { it.isFile }
        .filter { f -> val path = f.relativeTo(root).invariantSeparatorsPath.lowercase(); words.all { it in path } }
        .sortedBy { it.relativeTo(root).path.length }
        .take(300)
        .map { TreeRow(it, 0) }
        .toList()
}

private fun iconOf(file: File): ImageVector = when {
    file.isDirectory -> Icons.Outlined.Folder
    file.extension in setOf("js", "mjs", "cjs", "ts") -> Icons.Outlined.Code
    file.extension == "json" -> Icons.Outlined.DataObject
    file.extension in setOf("md", "txt") -> Icons.AutoMirrored.Outlined.Article
    file.extension in setOf("png", "jpg", "jpeg", "webp", "gif", "svg") -> Icons.Outlined.Image
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

private fun colorOf(file: File): Color = when (file.extension) {
    "js", "mjs", "cjs" -> Ink.Warn
    "json" -> Ink.Accent
    "md" -> Ink.Ok
    else -> Ink.Text3
}
