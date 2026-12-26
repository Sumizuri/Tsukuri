package com.notakari.tsukuri.ui.blocks

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.DropdownMenu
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
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.blocks.Arrange
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.Choose
import com.notakari.tsukuri.core.blocks.Combine
import com.notakari.tsukuri.core.blocks.Dig
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.Given
import com.notakari.tsukuri.core.blocks.Pick
import com.notakari.tsukuri.core.blocks.Streams
import com.notakari.tsukuri.core.blocks.Keep
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.MakeValues
import com.notakari.tsukuri.core.blocks.MyBlocks
import com.notakari.tsukuri.core.blocks.Prose
import com.notakari.tsukuri.core.blocks.Save
import com.notakari.tsukuri.core.blocks.Script
import com.notakari.tsukuri.core.blocks.Unscramble
import com.notakari.tsukuri.core.blocks.Visit
import com.notakari.tsukuri.core.blocks.fresh
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Corner
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label

private class Offer(val group: String, val title: String, val about: String, val make: () -> List<Block>)

private fun offers(page: Boolean): List<Offer> = listOf(
    Offer("get", "Fetch a page", "Loads an address, or all its next pages at once") { listOf(Fetch()) },
    Offer("get", "Dig in the scripts", "JSON or addresses hidden in the page's scripts") { listOf(Dig()) },
    Offer("get", "Open each item", "Opens every item of a list and reads more") { listOf(Visit()) },
    Offer("read", "Make a list", "Items that repeat, each with its fields") { listOf(MakeList()) },
    Offer("read", "Make an object", "One thing with fields, like the details") { listOf(MakeObject()) },
    Offer("read", "Make a list of values", "Plain values, like picture addresses") { listOf(MakeValues()) },
    Offer("read", "Take the chapter text", "The paragraphs of a novel chapter") { listOf(Prose()) },
    Offer("read", "Find the videos", "Videos in the page and the players in it") { listOf(Streams()) },
    Offer("read", "Write the choices", "Genres or orders written by hand") { listOf(Given(picks = listOf(Pick("", "")))) },
    Offer("change", "Keep only", "Leaves out items that do not fit") { listOf(Keep(field = if (page) "title" else "")) },
    Offer("change", "Change the order", "Turns a list around or sorts it") { listOf(Arrange()) },
    Offer("change", "Unscramble pages", "Puts cut up pictures back together") { listOf(Unscramble()) },
    Offer("steps", "If", "Two ways, picked by a test") { listOf(Choose()) },
    Offer("steps", "Remember", "Keeps a value for later") { listOf(Save()) },
    Offer("steps", "Combine", "Joins a remembered value with this one") { listOf(Combine()) },
    Offer("steps", "JavaScript", "Your own code") { listOf(Script()) },
)

// The small button between blocks that puts new ones there, with a search and the blocks the person kept.
@Composable
fun AddBlock(page: Boolean, add: (List<Block>) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(Modifier.clip(Corner).clickable { open = true }.padding(horizontal = 10.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.Add, null, Modifier.size(13.dp), tint = Ink.Text3)
            Body("block", color = Ink.Text3)
        }
        DropdownMenu(open, { open = false }) {
            var find by remember { mutableStateOf("") }
            Column(Modifier.width(330.dp).padding(horizontal = 10.dp)) {
                Field(find, { find = it }, Modifier.fillMaxWidth(), placeholder = "find a block")
                val all = offers(page) + MyBlocks.all().map { mine -> Offer("mine", mine.name, "${mine.blocks.size} blocks you kept") { mine.blocks.map { it.fresh() } } }
                val shown = all.filter { find.isBlank() || it.title.contains(find, true) || it.about.contains(find, true) }
                shown.groupBy { it.group }.forEach { (group, some) ->
                    Label(if (group == "mine") "my blocks" else group, Modifier.padding(top = 8.dp))
                    some.forEach { offer ->
                        Row(Modifier.fillMaxWidth().clip(Corner).clickable { add(offer.make()); open = false }.padding(horizontal = 6.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(offer.title, style = Ink.body)
                                Body(offer.about, color = Ink.Text3, maxLines = 1)
                            }
                            if (group == "mine") Body("remove", Modifier.clickable { MyBlocks.remove(offer.title); open = false }, color = Ink.Text3)
                        }
                    }
                }
                if (shown.isEmpty()) Body("No block fits", Modifier.padding(vertical = 8.dp), color = Ink.Text3)
            }
        }
    }
}

// Keeps the blocks of this chain under a name, to add them to any other source.
@Composable
fun KeepBlocks(chain: List<Block>) {
    if (chain.isEmpty()) return
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        if (naming) {
            Field(name, { name = it }, Modifier.width(220.dp), placeholder = "name for these blocks")
            KitButton("Keep", enabled = name.isNotBlank()) { MyBlocks.keep(name.trim(), chain); naming = false; name = "" }
            KitButton("Cancel") { naming = false }
        } else {
            Body("Keep these blocks for other sources", Modifier.clip(Corner).clickable { naming = true }.padding(horizontal = 8.dp, vertical = 3.dp), color = Ink.Text3)
        }
    }
}
