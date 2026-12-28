package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.Extensions
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Panel
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.Tone

// Asks about a key the first time something signed by it is opened. Nothing of the extension has run yet.
@Composable
fun StrangerPanel(app: AppState) {
    val asked = app.stranger ?: return
    val named = asked.listKey
    Panel(Modifier.fillMaxWidth().padding(top = 10.dp), border = Ink.Accent) {
        Label("New signer")
        Body("${asked.found.info.name} ${asked.found.info.version} is signed and unchanged, but you have not trusted its signer yet.")
        Body("An extension is a program somebody else wrote. Trust a signer only when you know whose key this is. Everything signed by it opens from then on.", Modifier.padding(top = 4.dp), color = Ink.Text3)
        asked.found.signers.forEach { Mono(it, Modifier.padding(top = 6.dp)) }
        if (named != null) {
            if (named in asked.found.signers) Body("This is the key the list names.", Modifier.padding(top = 6.dp), color = Ink.Ok)
            else Body("The list names another key: $named", Modifier.padding(top = 6.dp), color = Ink.Bad)
        }
        FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            KitButton("Trust this signer", Icons.Outlined.VerifiedUser) {
                Extensions.trust(asked.found.signers, asked.found.info.name)
                app.stranger = null
                app.open(asked.found.file)
            }
            KitButton("Cancel", primary = true) { app.stranger = null }
        }
    }
}

// Opens an extension from a file, or gets many from a list on the web.
@Composable
fun ExtensionPanel(app: AppState) {
    val shop = app.shop
    LaunchedEffect(app.notice, app.stranger, shop.turn) { shop.look() }
    Panel(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Extension in a JAR")
            Pill("Testing", Tone.Warn)
        }
        Body("This is here for testing only, for now. Some extensions will not work.", Modifier.padding(top = 4.dp), color = Ink.Text2)
        Body("Tsukuri turns the code of an extension into JavaScript and runs it like a source. The code itself can not be edited here.", color = Ink.Text3)
        KitButton("Open a JAR file", Icons.Outlined.Extension, Modifier.padding(top = 8.dp)) { Files.pickFile("Open an extension", "jar") { app.open(it) } }
        Label("Or from a list", Modifier.padding(top = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(shop.url, { shop.url = it }, Modifier.weight(1f), placeholder = "https://the-list.com/index.json", mono = true, onDone = { if (shop.url.isNotBlank()) shop.read() })
            KitButton("Read the list", Icons.Outlined.Link, primary = shop.list == null, enabled = !shop.busy && shop.url.isNotBlank()) { shop.read() }
        }
        if (shop.reading) Body("Reading the list", Modifier.padding(top = 6.dp), color = Ink.Text2)
        shop.said?.let { Body(it, Modifier.padding(top = 6.dp), color = Ink.Text2) }
        shop.problem?.let { Body(it, Modifier.padding(top = 6.dp), color = Ink.Bad) }
        shop.list?.let { ListedExtensions(shop, it) }
    }
}
