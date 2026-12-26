package com.notakari.tsukuri.ui

import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.notakari.hashiri.browser.readyForSites
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.SolveWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

// Kept while the app runs, so turning the phone or leaving for a moment loses nothing.
private val app by lazy {
    AppState(CoroutineScope(SupervisorJob() + Dispatchers.Main)).also { state ->
        state.schedule.start(state.scope)
        PrefsStore.now.lastRepo?.let(::File)?.takeIf { it.isDirectory }?.let { state.open(it, Screen.Start) }
    }
}

@Composable
fun PhoneApp() {
    val asked by SolveWindow.asked.collectAsState()
    val copied by FileDialogs.copied.collectAsState()
    TsukuriTheme {
        Box(Modifier.fillMaxSize().background(Ink.Surface).safeDrawingPadding()) {
            BackHandler(app.screen != Screen.Start || app.more || app.palette) {
                when {
                    app.palette -> app.palette = false
                    app.more -> app.more = false
                    else -> app.screen = Screen.Start
                }
            }
            Shell(app)
            if (app.palette) Palette(app)
            asked?.let { SolvePage(it) }
            copied?.let { Copying(it) }
        }
    }
    LaunchedEffect(Unit) { app }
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

// The real site over the app, for a bot check only a person can pass. Its cookies count for the hidden pages after.
@Composable
private fun SolvePage(asked: SolveWindow.Asked) {
    BackHandler { asked.close() }
    Column(Modifier.fillMaxSize().background(Ink.Surface)) {
        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Body("Pass the check on this page, then press Done.", Modifier.weight(1f))
            KitButton("Done", primary = true) { asked.close() }
        }
        AndroidView(
            factory = { context ->
                WebView(context).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    readyForSites()
                    webViewClient = WebViewClient()
                    loadUrl(asked.url)
                }
            },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.destroy() },
        )
    }
}
