package com.notakari.tsukuri.setup

import java.io.File

// What the setup puts in the folder of the app.
private val AppItems = listOf("Tsukuri.exe", "app", "runtime")

// Takes Tsukuri away. It runs from the folder it removes, which Windows will not let it delete while it runs, so a short script in the temporary folder waits for this process and its launcher to end, then deletes the app, its shortcuts, its record in the apps of Windows, the settings when asked, and lastly itself. Repositories are never touched.
internal object SetupRemoval {
    private val script = """
        ${'$'}ErrorActionPreference = 'SilentlyContinue'
        while (${'$'}waitFor | Where-Object { Get-Process -Id ${'$'}_ }) { Start-Sleep -Milliseconds 200 }
        Start-Sleep -Milliseconds 300
        foreach (${'$'}name in ${'$'}appItems) { Remove-Item -LiteralPath (Join-Path ${'$'}app ${'$'}name) -Recurse -Force }
        if (-not (Get-ChildItem -LiteralPath ${'$'}app -Force)) { Remove-Item -LiteralPath ${'$'}app -Force }
        foreach (${'$'}link in ${'$'}links) { Remove-Item -LiteralPath ${'$'}link -Force }
        if (${'$'}dropRecord) { Remove-Item -LiteralPath 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\Tsukuri' -Recurse -Force }
        if (${'$'}data) { Remove-Item -LiteralPath ${'$'}data -Recurse -Force }
        Remove-Item -LiteralPath ${'$'}PSCommandPath -Force
    """.trimIndent()

    // Whether a folder is really an install of Tsukuri, which is all the removal will ever touch.
    fun isInstall(folder: File): Boolean = File(folder, WindowsSetup.Exe).isFile && File(folder, "app").isDirectory && File(folder, "runtime").isDirectory

    // Starts the script, which goes on after this process ends. Only shortcuts that start this copy go, and the record only when it is the one of this copy.
    fun schedule(folder: File, dataFolder: File?) {
        check(isInstall(folder)) { "${folder.absolutePath} is not an install of Tsukuri" }
        val links = WindowsSetup.shortcutFiles().filter { link -> link.isFile && ShellLinks.target(link)?.let { inside(it, folder) } == true }
        val waitFor = WindowsSetup.lineage().filter {
            it.pid() == ProcessHandle.current().pid() || it.info().command().orElse(null)?.let { command -> inside(File(command), folder) } == true
        }.map { it.pid() }

        fun text(value: String) = "'" + value.replace("'", "''") + "'"
        fun list(values: List<String>) = "@(" + values.joinToString(", ", transform = ::text) + ")"
        val values = listOf(
            "${'$'}waitFor = @(${waitFor.joinToString(", ")})",
            "${'$'}app = ${text(folder.absolutePath)}",
            "${'$'}appItems = ${list(AppItems)}",
            "${'$'}links = ${list(links.map { it.absolutePath })}",
            "${'$'}dropRecord = ${if (WindowsSetup.registeredAt(folder)) "${'$'}true" else "${'$'}false"}",
            "${'$'}data = ${text(dataFolder?.absolutePath ?: "")}",
        )
        val file = File.createTempFile("tsukuri-remove-", ".ps1")
        // PowerShell reads a script with a byte order mark as UTF-8, so folders in any language come through.
        file.writeText("\uFEFF" + values.joinToString("\n") + "\n" + script, Charsets.UTF_8)
        SetupLog.info("setup", "removing ${folder.absolutePath}" + (dataFolder?.let { " and the settings in ${it.absolutePath}" } ?: "") + ", ${links.size} shortcuts")
        val command = StartApart.scriptCommand(file)
        if (!StartApart.start(command, file.parentFile, hidden = true)) {
            ProcessBuilder(StartApart.powerShell.absolutePath, "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden", "-File", file.absolutePath).start()
        }
    }

    private fun inside(file: File, folder: File): Boolean = file.absoluteFile.toPath().normalize().startsWith(folder.absoluteFile.toPath().normalize())
}
