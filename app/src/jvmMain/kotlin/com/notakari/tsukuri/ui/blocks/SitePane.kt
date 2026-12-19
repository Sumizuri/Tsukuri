package com.notakari.tsukuri.ui.blocks

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.awt.SwingPanel
import javafx.application.Platform
import javafx.embed.swing.JFXPanel
import javafx.scene.Scene
import javafx.scene.paint.Color
import javafx.scene.web.WebView

// The picked page shown inside Tsukuri, in a web view that runs in the app.
@Composable
fun SitePane(address: String?, modifier: Modifier) {
    val page = remember { FxPage() }
    DisposableEffect(page) { onDispose { page.blank() } }
    LaunchedEffect(address) { page.load(address) }
    SwingPanel(factory = { page.panel }, modifier = modifier)
}

// One JavaFX web view in a Swing panel. Every change to it runs on the JavaFX thread.
class FxPage {
    val panel = JFXPanel()
    private var view: WebView? = null
    private var wanted: String? = null

    init {
        Platform.setImplicitExit(false)
        Platform.runLater {
            val made = WebView()
            made.isContextMenuEnabled = false
            made.pageFill = Color.web("#111214")
            view = made
            panel.scene = Scene(made, Color.web("#111214"))
            wanted?.let { made.engine.load(it) }
        }
    }

    fun load(address: String?) {
        wanted = address
        Platform.runLater { view?.engine?.load(address ?: "about:blank") }
    }

    fun blank() = load(null)
}
