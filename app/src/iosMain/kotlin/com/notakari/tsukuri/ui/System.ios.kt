package com.notakari.tsukuri.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.viewinterop.UIKitView

private val families = linkedMapOf("Sans" to FontFamily.SansSerif, "Serif" to FontFamily.Serif, "Monospace" to FontFamily.Monospace, "Cursive" to FontFamily.Cursive)

actual fun installedFonts(): List<String> = families.keys.toList()

actual fun systemFont(name: String): FontFamily? = families[name]

// There is no mouse to rest here, and every icon says its name to a screen reader by itself.
@Composable
actual fun Tip(text: String, below: Boolean, content: @Composable () -> Unit) = content()

@Composable
actual fun SitePane(address: String?, modifier: Modifier) {
    val view = remember { siteView() }
    LaunchedEffect(address) { view.open(address ?: "about:blank") }
    UIKitView(factory = { view }, modifier = modifier, onRelease = { it.stopLoading() })
}
