package com.notakari.tsukuri.core

import com.notakari.hashiri.files.File

// An app on iPhone can not start other programs, so repositories come as a zip there.
internal actual fun runGit(folder: File, args: List<String>, timeoutSeconds: Long): GitResult = GitResult(-1, "There is no git on iPhone")
