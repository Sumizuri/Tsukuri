package com.notakari.tsukuri.ui.settings

import androidx.compose.runtime.Composable
import com.notakari.tsukuri.core.BrowserSystem
import com.notakari.tsukuri.ui.Ink
import com.notakari.tsukuri.ui.Mono

@Composable
actual fun BrowserProgramSettings() {
    Setting("Browser", "Ready", wide = true) { Mono(BrowserSystem.about.orEmpty(), color = Ink.Ok) }
}

// Other apps on iPhone can not start a program, so there is nothing to set up.
@Composable
actual fun AccessSettings() = Unit
