package com.notakari.tsukuri.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.browser.webHelperName
import com.notakari.tsukuri.core.Browser
import com.notakari.tsukuri.core.BrowserSystem
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Files
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Mono

@Composable
actual fun BrowserProgramSettings() {
    val p by PrefsStore.prefs.collectAsState()
    Setting("Helper", Browser.missing ?: "Ready", wide = true) { Mono(BrowserSystem.about ?: "none found", color = if (Browser.missing == null) Ink.Ok else Ink.Warn) }
    Setting("Helper file", "Pick another helper, like ${webHelperName ?: "hashiri-web"}. Used after a restart.", wide = true) {
        Field(p.webHelper, { v -> PrefsStore.update { it.copy(webHelper = v.trim().trim('"')) } }, Modifier.weight(1f), placeholder = "Empty finds one by itself", mono = true)
        KitButton("Pick", Icons.Outlined.FolderOpen, Modifier.padding(start = 6.dp)) {
            Files.pickFile("Pick the browser helper", webHelperName?.substringAfterLast('.', "")?.takeIf { it.isNotEmpty() }) { f -> PrefsStore.update { it.copy(webHelper = f.absolutePath) } }
        }
    }
    Body("Tsukuri looks in its own resources, then beside the project for hashiri/webhelper/target/release/${webHelperName ?: "hashiri-web"}.", Modifier.padding(top = 4.dp), color = Ink.Text3)
}
