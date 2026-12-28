package com.notakari.tsukuri.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.notakari.tsukuri.core.Extensions
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Panel

// Whose extensions may run, and the switch for running any of them.
@Composable
fun ExtensionSettings() {
    val p by PrefsStore.prefs.collectAsState()
    var sure by remember { mutableStateOf(false) }
    Group("Extensions in a JAR (testing)")
    Toggle("Check who signed an extension", "Only unchanged files from signers you trust can run.", p.checkSigners) { on ->
        if (on) PrefsStore.update { it.copy(checkSigners = true) } else sure = true
    }
    if (sure && p.checkSigners) {
        Panel(Modifier.fillMaxWidth(), border = Ink.Bad) {
            Body("Turn the check off?", color = Ink.Bad)
            Body("Then any JAR runs, also one that somebody changed on the way. Its code could read what you type into a source and send it to any site.", Modifier.padding(top = 4.dp), color = Ink.Text2)
            FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                KitButton("Keep it on", primary = true) { sure = false }
                KitButton("Turn it off") {
                    sure = false
                    PrefsStore.update { it.copy(checkSigners = false) }
                }
            }
        }
    }
    if (!p.checkSigners) Body("The check is off. Any JAR you open runs.", color = Ink.Bad)
    Setting("Trusted signers", if (p.trustedSigners.isEmpty()) "None yet. Tsukuri asks when you open an extension from a new one." else "The name is the extension you first trusted it with.", wide = true) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            p.trustedSigners.forEach { (signer, name) ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f)) {
                        Body(name)
                        Mono(signer, color = Ink.Text3, maxLines = 2)
                    }
                    KitButton("Remove") { Extensions.forget(signer) }
                }
            }
        }
    }
}
