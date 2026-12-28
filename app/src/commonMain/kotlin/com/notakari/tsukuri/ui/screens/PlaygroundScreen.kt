package com.notakari.tsukuri.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Science
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.Browser
import com.notakari.tsukuri.core.LoadState
import com.notakari.tsukuri.core.Platform
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.SourceSession
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Body
import com.notakari.tsukuri.ui.Choice
import com.notakari.tsukuri.ui.Field
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.KitButton
import com.notakari.tsukuri.ui.Label
import com.notakari.tsukuri.ui.Mono
import com.notakari.tsukuri.ui.Pill
import com.notakari.tsukuri.ui.ScreenBar
import com.notakari.tsukuri.ui.Sides
import com.notakari.tsukuri.ui.SourcePicker
import com.notakari.tsukuri.ui.Tone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun PlaygroundScreen(app: AppState) {
    val session by app.session.collectAsState()
    val current = session
    if (current == null) {
        NoSource(app)
        return
    }
    val load by current.load.collectAsState()
    Column(Modifier.fillMaxSize()) {
        val prefs by PrefsStore.prefs.collectAsState()
        val shownPath = if (current.source.isJar) current.source.file?.name.orEmpty() else current.source.file?.let { f -> app.opened.value?.path?.let { f.relativeToOrNull(it)?.path } ?: f.path }.orEmpty()
        ScreenBar(Icons.Outlined.Science, "Playground", shownPath) {
            SourcePicker(app)
            when (val l = load) {
                is LoadState.Ready -> Pill("${l.methods.size} methods", Tone.Ok)
                is LoadState.Broken -> Pill("does not load", Tone.Bad)
                LoadState.Loading -> Pill("loading", Tone.Accent)
                LoadState.Idle -> Pill("not loaded", Tone.Off)
            }
            if (prefs.watchFile) Pill("watching file", Tone.Ok)
            current.source.entry.website?.takeIf { Browser.broker != null }?.let { site ->
                if (app.solving) Pill(if (Platform.phone) "pass the check, then press Done" else "pass the check in the window, then close it", Tone.Accent)
                KitButton("Pass a bot check", Icons.Outlined.VerifiedUser, enabled = !app.solving) {
                    app.scope.launch {
                        app.solving = true
                        try {
                            Browser.broker?.solve(site)
                        } catch (_: Exception) {
                        } finally {
                            app.solving = false
                        }
                        current.reload()
                    }
                }
            }
            if (current.source.isJar && !prefs.checkSigners) Pill("signature not checked", Tone.Bad)
            current.source.file?.takeIf { !current.source.isJar }?.let { f -> KitButton("Edit code", Icons.Outlined.Code) { app.edit(f) } }
            KitButton("Reload", Icons.Outlined.Refresh) { app.scope.launch { current.reload(); app.play.loadFeeds(app.scope, current) } }
        }
        WatchFile(app, current, prefs.watchFile)
        LaunchedEffect(current) {
            current.reload()
            app.play.loadFeeds(app.scope, current)
        }
        var at by remember { mutableIntStateOf(0) }
        LaunchedEffect(app.play.busy) { if (app.play.busy) at = 1 }
        Sides("Run", "Result", at, { at = it }, firstWidth = 230.dp, firstSide = { side -> Inputs(app, current, (load as? LoadState.Ready)?.methods.orEmpty(), side) }) { side ->
            Column(side) {
                (load as? LoadState.Broken)?.let { broken ->
                    Column(Modifier.padding(12.dp)) {
                        Body("The file did not load: ${broken.message}", color = Ink.Bad)
                        broken.stack?.let { Mono(it, Modifier.padding(top = 6.dp), color = Ink.Text2) }
                        StackLink(app, listOfNotNull(broken.message, broken.stack).joinToString("\n"), current.source.file?.takeIf { !current.source.isJar })
                    }
                }
                ResultPane(app, current, Modifier.weight(1f))
                ConsolePane(app, current)
            }
        }
    }
}

@Composable
private fun WatchFile(app: AppState, session: SourceSession, on: Boolean) {
    LaunchedEffect(session, on) {
        if (!on) return@LaunchedEffect
        while (true) {
            delay(700)
            if (session.changedOnDisk) {
                session.reload()
                app.play.loadFeeds(app.scope, session)
                if (app.play.result != null) app.play.run(app.scope, session)
            }
        }
    }
}

@Composable
private fun Inputs(app: AppState, session: SourceSession, methods: List<String>, modifier: Modifier) {
    val play = app.play
    val video = session.source.entry.isVideo
    val run = { play.run(app.scope, session) }
    Column(
        modifier.verticalScroll(rememberScrollState()).padding(10.dp)
            .onPreviewKeyEvent { e -> (e.type == KeyEventType.KeyDown && (e.isCtrlPressed || e.isMetaPressed) && e.key == Key.Enter).also { if (it) run() } },
    ) {
        Label("Methods")
        PlayMethod.entries.forEach { m ->
            val has = m == PlayMethod.Custom || m.js in methods || methods.isEmpty()
            val hidden = (m == PlayMethod.Videos && !video) || (m == PlayMethod.Open && video && "getChapterDetails" !in methods)
            if (!hidden && (has || m.js == "getSearchResults")) {
                Choice(m.label, play.method == m, Modifier.fillMaxWidth()) { play.method = m }
            }
        }
        Spacer(Modifier.height(12.dp))
        when (play.method) {
            PlayMethod.Browse -> {
                Label("Feed")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (play.feeds.isEmpty()) Body("No feeds yet", color = Ink.Text3)
                    play.feeds.forEach { feed -> Choice(feed.name, play.feed == feed.id && play.genre == null) { play.feed = feed.id; play.genre = null } }
                }
                play.genre?.let { g -> Row(Modifier.padding(top = 6.dp)) { Pill("genre $g", Tone.Accent) } }
            }
            PlayMethod.Search -> {
                Label("Search for")
                Field(play.query, { play.query = it }, Modifier.fillMaxWidth(), placeholder = "a title", onDone = run)
            }
            PlayMethod.Details, PlayMethod.Chapters, PlayMethod.Dates -> {
                Label("mangaId")
                Field(play.mangaId, { play.mangaId = it }, Modifier.fillMaxWidth(), mono = true, onDone = run)
            }
            PlayMethod.Open, PlayMethod.Videos -> {
                Label("mangaId")
                Field(play.mangaId, { play.mangaId = it }, Modifier.fillMaxWidth(), mono = true)
                Label("chapterId", Modifier.padding(top = 8.dp))
                Field(play.chapterId, { play.chapterId = it }, Modifier.fillMaxWidth(), mono = true, onDone = run)
            }
            PlayMethod.Custom -> {
                Label("Method")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    methods.forEach { name -> Choice(name, play.custom == name) { play.custom = name } }
                }
                Label("Arguments as a JSON list", Modifier.padding(top = 8.dp))
                Field(play.customArgs, { play.customArgs = it }, Modifier.fillMaxWidth().height(90.dp), mono = true, singleLine = false)
            }
            PlayMethod.Genres -> Body("Lists the genres. Pick one in the result to browse by it.", color = Ink.Text3)
        }
        Spacer(Modifier.height(12.dp))
        KitButton(if (play.busy) "Running" else "Run", Icons.Outlined.PlayArrow, Modifier.fillMaxWidth(), primary = true, enabled = !play.busy, onClick = run)
        Body(if (Platform.phone) "Tap a title, a chapter or a genre in the result to go on." else com.notakari.tsukuri.ui.Keys.say("Ctrl+Enter runs too. Click a title, a chapter or a genre in the result to go on."), Modifier.padding(top = 10.dp), color = Ink.Text3)
    }
}

@Composable
private fun NoSource(app: AppState) {
    Column(Modifier.fillMaxSize()) {
        ScreenBar(Icons.Outlined.Science, "Playground")
        Column(Modifier.padding(16.dp)) {
            Body("Open a repository or a source file on Start first.", color = Ink.Text2)
            KitButton("Go to Start", modifier = Modifier.padding(top = 10.dp)) { app.screen = com.notakari.tsukuri.ui.Screen.Start }
        }
    }
}
