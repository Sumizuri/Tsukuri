package com.notakari.tsukuri

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Construction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.foundation.window.WindowDraggableArea
import androidx.compose.ui.window.WindowPlacement
import com.notakari.tsukuri.ui.window.ResizeHandles
import com.notakari.tsukuri.ui.window.WindowBar
import com.notakari.tsukuri.ui.window.drawnFrame
import java.awt.Dimension
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Notification
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import com.notakari.tsukuri.cli.Cli
import com.notakari.tsukuri.core.Alerts
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Screen
import com.notakari.tsukuri.ui.Shell
import com.notakari.tsukuri.ui.TsukuriTheme
import java.io.File
import kotlin.system.exitProcess

// The number keys, so Ctrl and a number opens a screen.
private val digits = listOf(Key.Zero, Key.One, Key.Two, Key.Three, Key.Four, Key.Five, Key.Six, Key.Seven, Key.Eight, Key.Nine)

fun main(args: Array<String>) {
    // A Mac draws the title bar itself, so it is asked for its dark one, with the app's name in the menu bar.
    if (System.getProperty("os.name").lowercase().contains("mac")) {
        System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua")
        System.setProperty("apple.awt.application.name", "Tsukuri")
    }
    // The setup file starts the app with --setup, and Windows starts it with --uninstall to take it away. Mac and Linux install through their own packages.
    if (("--setup" in args || "--uninstall" in args) && System.getProperty("os.name").lowercase().contains("win")) {
        val splash = args.firstOrNull { it.startsWith("--splash=") }?.substringAfter('=')?.toLongOrNull()
        val later = args.firstOrNull { it.startsWith("--later=") }?.substringAfter('=')?.let(::File)
        com.notakari.tsukuri.setup.runSetup(if ("--setup" in args) com.notakari.tsukuri.setup.SetupMode.Install else com.notakari.tsukuri.setup.SetupMode.Uninstall, splash, later)
    }
    // A hidden run that only loads the code of the app, which the archive of classes is made from.
    if ("--warm" in args) com.notakari.tsukuri.setup.ClassArchive.warmUp()
    if ("--class-archive" in args) {
        com.notakari.tsukuri.setup.ClassArchive.makeNow()
        exitProcess(0)
    }
    if (args.isNotEmpty()) exitProcess(Cli.run(args))
    application {
        val scope = rememberCoroutineScope()
        val app = remember { AppState(scope) }
        var visible by remember { mutableStateOf(true) }
        val tray = rememberTrayState()
        val icon = rememberVectorPainter(Icons.Outlined.Construction)
        LaunchedEffect(Unit) {
            Alerts.desktop = { title, text -> tray.sendNotification(Notification(title, text, Notification.Type.Warning)) }
            app.schedule.start(scope)
            com.notakari.tsukuri.setup.ClassArchive.makeLater()
            PrefsStore.now.lastRepo?.let(::File)?.takeIf { it.isDirectory }?.let { app.open(it, runCatching { Screen.valueOf(PrefsStore.now.startScreen) }.getOrDefault(Screen.Start)) }
        }
        val keep = PrefsStore.now.keepInTray && PrefsStore.now.scheduleOn
        if (keep || !visible) {
            Tray(icon, tray, tooltip = "Tsukuri", onAction = { visible = true }) {
                Item("Open Tsukuri") { visible = true }
                Item("Check all sources now") {
                    val repo = PrefsStore.now.lastRepo?.let(::File) ?: return@Item
                    runCatching { Engine.open(repo) }.onSuccess { app.checks.start(repo.absolutePath, it.sources) }
                }
                Item("Quit") { exitApplication() }
            }
        }
        val state = rememberWindowState(size = DpSize(1320.dp, 860.dp))
        val close = { if (keep) visible = false else exitApplication() }
        Window(
            onCloseRequest = close,
            visible = visible,
            title = "Tsukuri",
            icon = icon,
            state = state,
            undecorated = drawnFrame,
            resizable = true,
            onPreviewKeyEvent = { e ->
                val ctrl = e.isCtrlPressed || e.isMetaPressed
                val digit = digits.indexOf(e.key)
                when {
                    e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || !ctrl -> false
                    e.key == Key.K || (e.isShiftPressed && e.key == Key.P) -> {
                        app.palette = !app.palette
                        true
                    }
                    e.key == Key.Comma -> {
                        app.screen = Screen.Alerts
                        true
                    }
                    digit >= 0 && !e.isShiftPressed -> {
                        com.notakari.tsukuri.ui.screenOfDigit(digit)?.let { app.screen = it; app.palette = false }
                        true
                    }
                    else -> false
                }
            },
        ) {
            LaunchedEffect(window) { window.minimumSize = Dimension(900, 600) }
            val opened by app.opened.collectAsState()
            TsukuriTheme {
                Box(Modifier.fillMaxSize()) {
                    Column(Modifier.fillMaxSize()) {
                        if (drawnFrame) WindowBar(window, state, opened?.title, close) { bar -> WindowDraggableArea(Modifier.fillMaxSize()) { bar() } }
                        Box(Modifier.weight(1f)) { Shell(app) }
                    }
                    if (drawnFrame && state.placement != WindowPlacement.Maximized) ResizeHandles(window)
                    if (app.palette) com.notakari.tsukuri.ui.Palette(app)
                }
            }
        }
    }
}
