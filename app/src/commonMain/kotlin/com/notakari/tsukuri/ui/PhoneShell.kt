package com.notakari.tsukuri.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.SolveWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow

// Kept while the app runs, so turning the phone or leaving for a moment loses nothing.
internal val phoneState by lazy {
    AppState(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { state ->
        state.schedule.start(state.scope)
        PrefsStore.now.lastRepo?.let(::File)?.takeIf { it.isDirectory }?.let { state.open(it, Screen.Start) }
    }
}

// How many files are copied so far while a pick is being taken in, or null.
internal val filesCopied = MutableStateFlow<Int?>(null)

// The app on a phone, with a bot check and the copying of files over it.
@Composable
internal fun PhoneShell(app: AppState, solvePage: @Composable (address: String, modifier: Modifier) -> Unit) {
    val asked by SolveWindow.asked.collectAsState()
    val copied by filesCopied.collectAsState()
    Box(Modifier.fillMaxSize().background(Ink.Surface).safeDrawingPadding()) {
        Shell(app)
        if (app.palette) Palette(app)
        asked?.let { site ->
            // The real site, for a check only a person can pass. Its cookies count for the hidden pages after.
            Column(Modifier.fillMaxSize().background(Ink.Surface)) {
                Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Body("Pass the check on this page, then press Done.", Modifier.weight(1f))
                    KitButton("Done", primary = true) { site.close() }
                }
                solvePage(site.url, Modifier.fillMaxSize())
            }
        }
        copied?.let { Copying(it) }
    }
}

// Over everything while a picked folder is copied in.
@Composable
private fun Copying(count: Int) {
    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(MutableInteractionSource(), null) {}, contentAlignment = Alignment.Center) {
        Row(Modifier.clip(Corner).background(Ink.Raised).padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(Modifier.size(18.dp), color = Ink.Accent, strokeWidth = 2.dp)
            Body(if (count == 0) "Copying it into Tsukuri" else "Copying it into Tsukuri, $count files")
        }
    }
}
