package com.notakari.tsukuri.core

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.concurrent.TimeUnit

// The AI apps Tsukuri can add itself to as an MCP server, each with its own config file and shape.
enum class AiClient(val title: String, private val key: String) {
    ClaudeDesktop("Claude desktop", "mcpServers"),
    ClaudeCode("Claude Code", ""),
    Cursor("Cursor", "mcpServers"),
    VsCode("VS Code", "servers"),
    Windsurf("Windsurf", "mcpServers"),
    Codex("Codex", ""),
    Gemini("Gemini CLI", "mcpServers"),
    LmStudio("LM Studio", "mcpServers"),
    ;

    val id: String get() = name.lowercase()

    // Where the config file lives. Claude Code has none, it is set through its own command.
    val file: File?
        get() {
            val home = File(System.getProperty("user.home"))
            val os = System.getProperty("os.name").lowercase()
            val appData = when {
                os.contains("win") -> File(System.getenv("APPDATA") ?: "$home/AppData/Roaming")
                os.contains("mac") -> File(home, "Library/Application Support")
                else -> File(System.getenv("XDG_CONFIG_HOME") ?: "$home/.config")
            }
            return when (this) {
                ClaudeDesktop -> AiSetup.storeCopy(home)?.takeIf { it.isFile } ?: File(appData, "Claude/claude_desktop_config.json")
                ClaudeCode -> null
                Cursor -> File(home, ".cursor/mcp.json")
                VsCode -> File(appData, "Code/User/mcp.json")
                Windsurf -> File(home, ".codeium/windsurf/mcp_config.json")
                Codex -> File(System.getenv("CODEX_HOME") ?: "$home/.codex", "config.toml")
                Gemini -> File(home, ".gemini/settings.json")
                LmStudio -> File(home, ".lmstudio/mcp.json")
            }
        }

    // The app looks installed when its config folder is there.
    fun installed(): Boolean = if (this == ClaudeCode) AiSetup.claude("--version").first == 0 else file?.parentFile?.isDirectory == true

    fun added(file: File? = this.file): Boolean = when (this) {
        ClaudeCode -> AiSetup.claude("mcp", "get", "tsukuri").first == 0
        Codex -> file?.takeIf { it.isFile }?.readText()?.contains("[mcp_servers.tsukuri]") == true
        else -> AiSetup.read(file)?.let { (it[key] as? JsonObject)?.containsKey("tsukuri") } == true
    }

    // Whether the entry starts this copy of Tsukuri. An old install path or a moved build gives false.
    fun current(file: File? = this.file): Boolean = when (this) {
        ClaudeCode -> true
        Codex -> file?.takeIf { it.isFile }?.readText()?.contains(JsonPrimitive(Access.parts("mcp").first()).toString()) == true
        else -> ((AiSetup.read(file)?.get(key) as? JsonObject)?.get("tsukuri") as? JsonObject)?.get("command")?.let { (it as? JsonPrimitive)?.content } == Access.parts("mcp").first()
    }

    // Adds or replaces the tsukuri entry and keeps everything else in the file.
    fun add(file: File? = this.file): String {
        val command = Access.parts("mcp")
        return when (this) {
            ClaudeCode -> AiSetup.claude("mcp", "add", "--scope", "user", "tsukuri", "--", *command.toTypedArray()).let { (code, out) ->
                if (code == 0) "Added to Claude Code" else throw IllegalStateException(out.ifBlank { "The claude command was not found" })
            }
            Codex -> {
                val f = file!!
                val kept = AiSetup.dropToml(f.takeIf { it.isFile }?.readText().orEmpty())
                val args = command.drop(1).joinToString(", ") { JsonPrimitive(it).toString() }
                val section = "[mcp_servers.tsukuri]\ncommand = ${JsonPrimitive(command.first())}\nargs = [$args]\n"
                AiSetup.write(f, kept.trimEnd().let { if (it.isEmpty()) section else "$it\n\n$section" })
                "Added to ${f.path}"
            }
            else -> {
                val f = file!!
                val now = if (f.isFile) AiSetup.read(f) ?: throw IllegalStateException("${f.path} is not plain JSON, so it was left alone. Add the entry by hand.") else JsonObject(emptyMap())
                val entry = buildJsonObject {
                    if (this@AiClient == VsCode) put("type", "stdio")
                    put("command", command.first())
                    put("args", JsonArray(command.drop(1).map(::JsonPrimitive)))
                }
                val servers = JsonObject((now[key] as? JsonObject).orEmpty() + ("tsukuri" to entry))
                AiSetup.write(f, AiSetup.pretty.encodeToString(JsonObject.serializer(), JsonObject(now + (key to servers))) + "\n")
                "Added to ${f.path}"
            }
        }
    }

    fun remove(file: File? = this.file): String = when (this) {
        ClaudeCode -> AiSetup.claude("mcp", "remove", "--scope", "user", "tsukuri").let { (code, out) -> if (code == 0) "Removed from Claude Code" else throw IllegalStateException(out) }
        Codex -> {
            val f = file!!
            if (f.isFile) AiSetup.write(f, AiSetup.dropToml(f.readText()).trimEnd() + "\n")
            "Removed from ${f.path}"
        }
        else -> {
            val f = file!!
            val now = AiSetup.read(f) ?: throw IllegalStateException("${f.path} is missing or not plain JSON")
            val servers = JsonObject((now[key] as? JsonObject).orEmpty() - "tsukuri")
            AiSetup.write(f, AiSetup.pretty.encodeToString(JsonObject.serializer(), JsonObject(now + (key to servers))) + "\n")
            "Removed from ${f.path}"
        }
    }

    companion object {
        fun of(name: String): AiClient = entries.firstOrNull { it.id == name.lowercase().replace("-", "").replace(" ", "") }
            ?: throw IllegalArgumentException("No AI app $name. Known: ${entries.joinToString { it.id }}")
    }
}

// File work shared by the AI apps.
object AiSetup {
    @OptIn(ExperimentalSerializationApi::class)
    val pretty = Json { prettyPrint = true; prettyPrintIndent = "  " }

    fun read(file: File?): JsonObject? = file?.takeIf { it.isFile }?.let { runCatching { Json.parseToJsonElement(it.readText()) as? JsonObject }.getOrNull() }

    // The Store version of Claude on Windows may read its own copy of the config under Packages.
    fun storeCopy(home: File): File? {
        val packages = File(System.getenv("LOCALAPPDATA") ?: "$home/AppData/Local", "Packages")
        return packages.listFiles { f -> f.name.startsWith("Claude_") }?.firstOrNull()?.let { File(it, "LocalCache/Roaming/Claude/claude_desktop_config.json") }
    }

    // Keeps a copy of the old file beside it before every change.
    fun write(file: File, text: String) {
        file.parentFile.mkdirs()
        if (file.isFile) file.copyTo(File(file.path + ".bak"), overwrite = true)
        val temp = File(file.path + ".tmp")
        temp.writeText(text)
        if (!temp.renameTo(file)) {
            file.writeText(text)
            temp.delete()
        }
    }

    // Takes the [mcp_servers.tsukuri] table out of a TOML file and keeps every other line.
    fun dropToml(text: String): String {
        val out = StringBuilder()
        var skipping = false
        text.lines().forEach { line ->
            val head = line.trim()
            if (head.startsWith("[")) skipping = head == "[mcp_servers.tsukuri]" || head.startsWith("[mcp_servers.tsukuri.")
            if (!skipping) out.appendLine(line)
        }
        return out.toString()
    }

    // Starts the MCP server the way an AI app would and asks it for its tools.
    fun test(): String {
        val process = ProcessBuilder(Access.parts("mcp")).redirectError(ProcessBuilder.Redirect.DISCARD).start()
        try {
            process.outputStream.bufferedWriter().use { w ->
                w.write("""{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"tsukuri-test","version":"1"}}}""" + "\n")
                w.write("""{"jsonrpc":"2.0","method":"notifications/initialized"}""" + "\n")
                w.write("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""" + "\n")
            }
            val lines = process.inputStream.bufferedReader().readLines()
            process.waitFor(30, TimeUnit.SECONDS)
            val tools = lines.mapNotNull { runCatching { Json.parseToJsonElement(it) as JsonObject }.getOrNull() }
                .firstNotNullOfOrNull { ((it["result"] as? JsonObject)?.get("tools") as? JsonArray)?.size }
                ?: throw IllegalStateException("The server gave no tool list. Its first line: ${lines.firstOrNull() ?: "nothing"}")
            return "The MCP server started and offers $tools tools"
        } finally {
            process.destroy()
        }
    }

    // Runs the claude command, which is a script on Windows, and gives its exit code and output.
    fun claude(vararg args: String): Pair<Int, String> = runCatching {
        val windows = System.getProperty("os.name").lowercase().contains("win")
        val command = if (windows) listOf("cmd", "/c", "claude") + args else listOf("claude") + args
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        process.outputStream.close()
        val out = process.inputStream.bufferedReader().readText()
        if (!process.waitFor(20, TimeUnit.SECONDS)) {
            process.destroyForcibly()
            -1 to "claude did not answer"
        } else {
            process.exitValue() to out.trim()
        }
    }.getOrElse { -1 to (it.message ?: "claude was not found") }
}
