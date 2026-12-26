package com.notakari.tsukuri.ui

import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.viewinterop.AndroidView
import com.notakari.hashiri.browser.readyForSites

private val families = linkedMapOf("Sans" to FontFamily.SansSerif, "Serif" to FontFamily.Serif, "Monospace" to FontFamily.Monospace, "Cursive" to FontFamily.Cursive)

actual fun installedFonts(): List<String> = families.keys.toList()

actual fun systemFont(name: String): FontFamily? = families[name]

// There is no mouse to rest here, and every icon says its name to a screen reader by itself.
@Composable
actual fun Tip(text: String, below: Boolean, content: @Composable () -> Unit) = content()

@Composable
actual fun SitePane(address: String?, modifier: Modifier) {
    AndroidView(
        factory = { context ->
            WebView(context).apply {
                // Without a full size a page counts its own height as zero.
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                readyForSites()
                setBackgroundColor(android.graphics.Color.WHITE)
                settings.builtInZoomControls = true
                settings.displayZoomControls = false
                webViewClient = WebViewClient()
            }
        },
        modifier = modifier,
        update = { view ->
            val wanted = address ?: "about:blank"
            if (view.tag != wanted) {
                view.tag = wanted
                view.loadUrl(wanted)
            }
        },
        onRelease = { it.destroy() },
    )
}
