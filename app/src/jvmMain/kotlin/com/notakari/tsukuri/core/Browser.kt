package com.notakari.tsukuri.core

import com.notakari.hashiri.browser.BrowserBroker
import com.notakari.hashiri.browser.BrowserLog
import com.notakari.hashiri.browser.HelperChallengeSolver
import com.notakari.hashiri.browser.WebHelper
import com.notakari.hashiri.browser.HelperRenderPageFactory
import com.notakari.hashiri.browser.webHelperFor
import com.notakari.hashiri.browser.webHelperName
import java.io.File

// The one hidden browser every screen, the command line and MCP share: Hashiri's helper on the web view of the system.
object Browser {
    private const val Keep = 300

    private val kept = ArrayDeque<String>()

    // The helper program: the one picked in Settings, the dev build's, the packaged one, or a built one in a folder beside the project.
    val program: File? by lazy {
        val name = webHelperName ?: return@lazy null
        val windows = name.endsWith(".exe")
        val near = generateSequence(File(System.getProperty("user.dir")).absoluteFile) { it.parentFile }.take(4).flatMap { dir ->
            sequenceOf(
                File(dir, "hashiri/webhelper/target/release/$name"),
                File(dir, "sumizuri/app/desktop/build/app-resources/windows/sumizuri-web.exe").takeIf { windows },
            )
        }
        val installed = System.getenv("LOCALAPPDATA")?.takeIf { windows }?.let { File(it, "Programs/Sumizuri/app/resources/sumizuri-web.exe") }
        (
            sequenceOf(PrefsStore.now.webHelper.takeIf { it.isNotBlank() }?.let(::File), System.getProperty("tsukuri.webhelper")?.let(::File)) +
                sequenceOf(System.getProperty("compose.application.resources.dir")?.let { File(it, name) }) + near + sequenceOf(installed)
            ).filterNotNull().firstOrNull { it.isFile }
    }

    // The helper itself, for windows a person uses, such as picking parts of a site.
    val helper: WebHelper? by lazy {
        BrowserLog.sink = ::note
        val exe = program ?: return@lazy null
        // Windows keeps the folder name of its first version, so passed bot checks are kept.
        webHelperFor(exe, File(AppPaths.root, if (exe.name.endsWith(".exe")) "browser-edge" else "browser"))
    }

    val broker: BrowserBroker? by lazy {
        val web = helper ?: return@lazy null
        BrowserBroker(HelperRenderPageFactory(web), HelperChallengeSolver(web))
    }

    // Why there is no browser, or null when there is one.
    val missing: String?
        get() = when {
            webHelperName == null -> "The hidden browser does not run on this system"
            program == null -> "No browser helper found. Build $webHelperName with cargo (Rust) in hashiri/webhelper, or pick a helper file in Settings."
            else -> null
        }

    // The latest lines the browser wrote, oldest first.
    fun lines(): List<String> = synchronized(kept) { kept.toList() }

    private fun note(text: String) {
        synchronized(kept) {
            kept.addLast(text)
            while (kept.size > Keep) kept.removeFirst()
        }
    }
}
