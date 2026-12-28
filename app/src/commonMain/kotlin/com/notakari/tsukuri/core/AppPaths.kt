package com.notakari.tsukuri.core

import com.notakari.hashiri.files.*

// Where Tsukuri keeps its settings, run history and logs on this device.
object AppPaths {
    val root: File get() = Platform.data

    val prefs: File get() = File(root, "prefs.json")
    val runs: File get() = File(root, "runs").apply { mkdirs() }
    val sourceData: File get() = File(root, "sources").apply { mkdirs() }
    val toolUse: File get() = File(root, "tool-use.log")
}
