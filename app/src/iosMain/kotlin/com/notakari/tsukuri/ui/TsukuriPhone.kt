package com.notakari.tsukuri.ui

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.viewinterop.UIKitView
import androidx.compose.ui.window.ComposeUIViewController
import platform.UIKit.UIViewController

// What the iPhone app shows, called from its small Swift part.
fun tsukuriPhone(): UIViewController = ComposeUIViewController {
    TsukuriTheme {
        PhoneShell(phoneState) { address, modifier ->
            val view = remember { siteView() }
            LaunchedEffect(address) { view.open(address) }
            UIKitView(factory = { view }, modifier = modifier, onRelease = { it.stopLoading() })
        }
    }
}
