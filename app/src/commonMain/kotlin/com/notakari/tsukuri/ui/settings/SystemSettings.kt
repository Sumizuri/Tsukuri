package com.notakari.tsukuri.ui.settings

import androidx.compose.runtime.Composable

// Which program is the hidden browser, where a person can pick one.
@Composable
expect fun BrowserProgramSettings()

// Adding Tsukuri to AI apps and to the command line.
@Composable
expect fun AccessSettings()
