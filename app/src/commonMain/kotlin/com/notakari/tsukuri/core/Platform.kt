package com.notakari.tsukuri.core

import com.notakari.hashiri.browser.BrowserBroker
import com.notakari.hashiri.files.*
import com.notakari.hashiri.jar.PictureTool
import com.notakari.tsukuri.core.auto.Shade
import com.notakari.tsukuri.core.blocks.PickWindow

// What a computer and a phone do in their own way.
expect object Platform {
    // True on a phone or tablet, where there is no terminal, no git and no window to resize.
    val phone: Boolean

    // True where the keyboard has Cmd and Option.
    val mac: Boolean

    // Where Tsukuri keeps its settings, run history and logs.
    val data: File

    // Where repositories and new sources go until the person picks another folder.
    val workspace: File

    // The version of the app and the names of the system, for the About page.
    val version: String
    val system: String

    // Asks to reach servers in the home network where the system wants that, once.
    suspend fun allowHome()

    // How bright the dots of a picture are, or null when it could not be read.
    fun shade(bytes: ByteArray): Shade?

    // A picture as PNG when the page view here cannot show its kind, or null when it could not be read.
    fun asPng(bytes: ByteArray): ByteArray?

    // True when the page view shows WebP and AVIF by itself.
    val showsEveryPicture: Boolean

    // Opens and draws pictures for extensions, where the engine has nothing of its own for this system.
    val pictures: PictureTool?
}

// Moves files to the trash, so a delete can be undone.
expect object Trash {
    // What the system calls its trash.
    val name: String

    fun available(): Boolean

    fun move(file: File): Boolean
}

// The hidden browser of the system.
expect object BrowserSystem {
    // Hidden pages for sources, or null when there is no browser.
    val broker: BrowserBroker?

    // Why there is no browser, or null when there is one.
    val missing: String?

    // Which browser it is, for the settings.
    val about: String?

    // Whether parts can be picked in a window of the real site.
    val hasWindow: Boolean

    fun window(): PickWindow?
}
