package com.notakari.tsukuri.core

import java.io.File
import java.util.concurrent.TimeUnit

internal actual fun runGit(folder: File, args: List<String>, timeoutSeconds: Long): GitResult {
    val process = ProcessBuilder(listOf("git", "-c", "core.quotepath=false") + args)
        .directory(folder)
        .redirectErrorStream(true)
        .apply { environment()["GIT_TERMINAL_PROMPT"] = "0" }
        .start()
    val out = process.inputStream.bufferedReader().readText()
    if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
        process.destroyForcibly()
        return GitResult(-1, out + "\ngit took too long and was stopped")
    }
    return GitResult(process.exitValue(), out.trimEnd())
}
