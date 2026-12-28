package com.notakari.tsukuri.ui

import android.view.ViewGroup
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.viewinterop.AndroidView
import com.notakari.hashiri.browser.readyForSites
import com.notakari.tsukuri.core.SolveWindow

@Composable
fun PhoneApp() {
    val app = phoneState
    val asked by SolveWindow.asked.collectAsState()
    TsukuriTheme {
        BackHandler(app.screen != Screen.Start || app.more || app.palette) {
            when {
                app.palette -> app.palette = false
                app.more -> app.more = false
                else -> app.screen = Screen.Start
            }
        }
        asked?.let { site -> BackHandler { site.close() } }
        PhoneShell(app) { address, modifier ->
            AndroidView(
                factory = { context ->
                    WebView(context).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        readyForSites()
                        webViewClient = WebViewClient()
                        loadUrl(address)
                    }
                },
                modifier = modifier,
                onRelease = { it.destroy() },
            )
        }
    }
}
