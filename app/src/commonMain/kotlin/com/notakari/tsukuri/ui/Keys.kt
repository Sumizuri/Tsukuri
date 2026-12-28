package com.notakari.tsukuri.ui

import com.notakari.tsukuri.core.Platform

// Key hints the way this system writes them. A Mac says Cmd and Option where Windows and Linux say Ctrl and Alt.
object Keys {
    val mac: Boolean = Platform.mac

    private val alt = Regex("\\bAlt\\b")

    fun say(text: String): String = if (mac) alt.replace(text.replace("Ctrl", "Cmd"), "Option") else text
}
