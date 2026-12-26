package com.notakari.tsukuri.ui.settings

import androidx.compose.runtime.Composable
import com.notakari.tsukuri.core.BrowserSystem
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.Mono

@Composable
actual fun BrowserProgramSettings() {
    Setting("Browser", BrowserSystem.missing ?: "Ready", wide = true) {
        Mono(BrowserSystem.about ?: "none found", color = if (BrowserSystem.missing == null) Ink.Ok else Ink.Warn)
    }
}

// Other apps on a phone cannot start a program, so there is nothing to set up.
@Composable
actual fun AccessSettings() = Unit
