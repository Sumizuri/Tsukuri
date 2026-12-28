package com.notakari.tsukuri.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import com.notakari.hashiri.files.*

// System dialogs, the clipboard and other apps. A pick answers later, and not at all when the person closes it.
expect object Files {
    fun pickFolder(title: String, then: (File) -> Unit)

    // A null extension shows every file, for programs on Mac and Linux, which have none.
    fun pickFile(title: String, extension: String?, then: (File) -> Unit)

    // Asks where to save a text, and says how it went.
    fun saveText(title: String, name: String, text: String, said: (String) -> Unit)

    fun copy(text: String)

    // Opens an address in the person's own web browser.
    fun browse(address: String): Boolean

    // What showing a folder does here, for its button.
    val showsAs: String

    // Shows a folder in the file manager, or gives it to another app on a phone.
    fun show(folder: File)
}

// The fonts of this device, for the pickers in Appearance.
expect fun installedFonts(): List<String>

expect fun systemFont(name: String): FontFamily?

// The small dark label shown when the mouse rests on something.
@Composable
expect fun Tip(text: String, below: Boolean = false, content: @Composable () -> Unit)

// The picked page shown inside Tsukuri, in a web view that runs in the app.
@Composable
expect fun SitePane(address: String?, modifier: Modifier)
