package com.notakari.tsukuri.ui

// Key hints the way this system writes them. A Mac says Cmd and Option where Windows and Linux say Ctrl and Alt.
object Keys {
    val mac: Boolean = System.getProperty("os.name").lowercase().contains("mac")

    private val alt = Regex("\\bAlt\\b")

    fun say(text: String): String = if (mac) alt.replace(text.replace("Ctrl", "Cmd"), "Option") else text
}
