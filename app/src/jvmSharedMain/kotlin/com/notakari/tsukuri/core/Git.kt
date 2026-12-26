package com.notakari.tsukuri.core

import java.io.File
import java.util.concurrent.TimeUnit

// What one git command printed and how it ended.
data class GitResult(val code: Int, val out: String) {
    val ok: Boolean get() = code == 0
}

// One changed file from git status.
data class GitChange(val path: String, val state: String) {
    val label: String
        get() = when {
            state == "??" -> "new"
            'D' in state -> "deleted"
            'A' in state -> "added"
            'R' in state -> "renamed"
            else -> "changed"
        }
}

// Runs the git that is installed on this computer, so sign in and keys work the way they do in a terminal.
object Git {
    val installed: Boolean by lazy { runCatching { run(File("."), "--version").ok }.getOrDefault(false) }

    fun isRepo(folder: File): Boolean = File(folder, ".git").exists()

    fun run(folder: File, vararg args: String, timeoutSeconds: Long = 300): GitResult {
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

    // False in a folder made with git init that has no commit yet.
    fun hasCommits(folder: File): Boolean = run(folder, "rev-parse", "--verify", "-q", "HEAD").ok

    // The branch name, which works before the first commit too, or the short commit when no branch is checked out.
    fun branch(folder: File): String = run(folder, "symbolic-ref", "--short", "-q", "HEAD").takeIf { it.ok }?.out?.lines()?.firstOrNull()
        ?: run(folder, "rev-parse", "--short", "HEAD").takeIf { it.ok }?.out?.let { "detached at $it" }
        ?: "unknown"

    fun remote(folder: File): String? = run(folder, "remote", "get-url", "origin").takeIf { it.ok }?.out

    fun changes(folder: File): List<GitChange> =
        run(folder, "status", "--porcelain=v1", "--untracked-files=all").out.lines().filter { it.length > 3 }.map { line ->
            GitChange(line.substring(3).substringAfter(" -> ").trim('"'), line.substring(0, 2).trim().ifEmpty { "M" })
        }

    // How many commits this branch is ahead of and behind its upstream, after the last fetch.
    fun aheadBehind(folder: File): Pair<Int, Int>? {
        val result = run(folder, "rev-list", "--left-right", "--count", "HEAD...@{upstream}")
        if (!result.ok) return null
        val parts = result.out.split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }
        return if (parts.size == 2) parts[0] to parts[1] else null
    }

    // A new file, or any file before the first commit, shows as all added lines.
    fun diff(folder: File, change: GitChange): String = when {
        change.state == "??" || (change.label == "added" && !hasCommits(folder)) ->
            File(folder, change.path).takeIf { it.isFile }?.readText()?.lines()?.joinToString("\n") { "+$it" }.orEmpty()
        else -> run(folder, "diff", "HEAD", "--", change.path).out
    }

    fun log(folder: File, count: Int = 30): List<String> =
        run(folder, "log", "-n", "$count", "--format=%h  %ad  %s", "--date=short").takeIf { it.ok }?.out?.lines()?.filter { it.isNotBlank() }.orEmpty()

    fun commitAll(folder: File, message: String): GitResult {
        val add = run(folder, "add", "-A")
        if (!add.ok) return add
        return run(folder, "commit", "-m", message)
    }

    fun fetch(folder: File): GitResult = run(folder, "fetch", "--prune")

    fun pull(folder: File): GitResult = run(folder, "pull", "--ff-only")

    fun push(folder: File): GitResult = run(folder, "push")

    fun discard(folder: File, change: GitChange): GitResult =
        when {
            change.state == "??" -> GitResult(if (File(folder, change.path).delete()) 0 else 1, "")
            !hasCommits(folder) -> run(folder, "rm", "--cached", "-q", "--", change.path)
            else -> run(folder, "checkout", "HEAD", "--", change.path)
        }
}
