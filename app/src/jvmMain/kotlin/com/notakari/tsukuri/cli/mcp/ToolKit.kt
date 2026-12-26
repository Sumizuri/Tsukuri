package com.notakari.tsukuri.cli.mcp

import com.notakari.hashiri.repo.RepoFolder
import com.notakari.tsukuri.core.Answer
import com.notakari.tsukuri.core.PrefsStore
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.io.File

// What a tool needs to be allowed. Settings turn the last three on or off.
enum class Need(val setting: String) {
    Read(""),
    Write("Let AI tools change files"),
    Git("Let AI tools commit, pull and push"),
    Delete("Let AI tools delete sources"),
    ;

    val allowed: Boolean
        get() = when (this) {
            Read -> true
            Write -> PrefsStore.now.mcpWrite
            Git -> PrefsStore.now.mcpGit
            Delete -> PrefsStore.now.mcpDelete
        }
}

// One MCP tool: its name, its argument shape, hints for the AI app, and the work it does.
class McpTool(
    val name: String,
    val title: String,
    val description: String,
    val need: Need,
    val readOnly: Boolean,
    val destructive: Boolean,
    val openWorld: Boolean,
    private val schema: Schema,
    val run: suspend Ctx.(Args) -> Answer,
) {
    fun describe(): JsonObject = buildJsonObject {
        put("name", name)
        put("title", title)
        put("description", description)
        put("inputSchema", schema.json())
        putJsonObject("annotations") {
            put("title", title)
            put("readOnlyHint", readOnly)
            put("destructiveHint", destructive)
            put("idempotentHint", readOnly)
            put("openWorldHint", openWorld)
        }
    }
}

// The arguments of a tool, written as a small list of fields.
class Schema {
    private class Field(val name: String, val type: String, val help: String, val required: Boolean, val items: String?, val options: List<String> = emptyList(), val default: JsonPrimitive? = null)

    private val fields = ArrayList<Field>()

    fun text(name: String, help: String, required: Boolean = true) = fields.add(Field(name, "string", help, required, null))
    fun list(name: String, help: String, required: Boolean = false) = fields.add(Field(name, "array", help, required, "string"))
    fun anyList(name: String, help: String, required: Boolean = false) = fields.add(Field(name, "array", help, required, null))
    fun bool(name: String, help: String, default: Boolean = false) = fields.add(Field(name, "boolean", help, false, null, default = JsonPrimitive(default)))
    fun int(name: String, help: String, default: Int? = null) = fields.add(Field(name, "integer", help, false, null, default = default?.let(::JsonPrimitive)))

    // Text that must be one of a few words.
    fun pick(name: String, help: String, options: List<String>, required: Boolean = true, default: String? = null) =
        fields.add(Field(name, "string", help, required && default == null, null, options, default?.let(::JsonPrimitive)))

    // For tools that give long lists: how many items each list shows.
    fun big() {
        int("max_items", "How many items each list shows, ${Results.Items} by default", Results.Items)
        bool("full", "Show everything, with no cutting")
    }
    fun obj(name: String, help: String, required: Boolean = true) = fields.add(Field(name, "object", help, required, null))

    // The repository folder most tools take. It falls back to the folder last opened in the window.
    fun repo() = text("repo", "A repository folder with versioning.json. Empty means the one last opened in Tsukuri.", required = false)

    fun source() = text("source", "The source id, which is also its folder name")

    fun json(): JsonObject = buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            fields.forEach { f ->
                putJsonObject(f.name) {
                    put("type", f.type)
                    put("description", f.help)
                    if (f.items != null) putJsonObject("items") { put("type", f.items) }
                    if (f.options.isNotEmpty()) putJsonArray("enum") { f.options.forEach { add(JsonPrimitive(it)) } }
                    f.default?.let { put("default", it) }
                }
            }
        }
        putJsonArray("required") { fields.filter { it.required }.forEach { add(JsonPrimitive(it.name)) } }
    }
}

// Reads the arguments a tool was called with.
class Args(val raw: JsonObject) {
    fun text(key: String): String = optional(key) ?: throw IllegalArgumentException("Missing the argument $key")
    fun optional(key: String): String? = (raw[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotEmpty() }
    // A list, also when an AI app sent one text or a comma list instead.
    fun list(key: String): List<String> = when (val v = raw[key]) {
        is JsonArray -> v.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
        is JsonPrimitive -> v.contentOrNull?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        else -> emptyList()
    }
    fun anyList(key: String): List<JsonElement> = (raw[key] as? JsonArray)?.toList().orEmpty()
    fun bool(key: String): Boolean = boolOrNull(key) == true
    fun boolOrNull(key: String): Boolean? = (raw[key] as? JsonPrimitive)?.let { it.booleanOrNull ?: it.contentOrNull?.lowercase()?.let { s -> s == "true" || s == "yes" || s == "1" } }
    fun int(key: String): Int? = (raw[key] as? JsonPrimitive)?.let { it.intOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull()?.toInt() }
    fun obj(key: String): JsonObject = raw[key] as? JsonObject ?: throw IllegalArgumentException("The argument $key must be an object")

    // The repository a tool works on.
    fun repo(): File {
        val path = optional("repo") ?: PrefsStore.now.lastRepo ?: throw IllegalArgumentException("Give repo, the folder with versioning.json")
        val folder = File(path).absoluteFile
        require(RepoFolder.isRepo(folder)) { "${folder.path} has no versioning.json" }
        return folder
    }

    // The repository, or a single source folder or index.js, for tools that run one source.
    fun path(): String = optional("path") ?: optional("repo") ?: repo().path
}

// What a running tool can tell the AI app on the way: progress and log lines.
class Ctx(val progress: (done: Int, total: Int, message: String) -> Unit, val log: (level: String, text: String) -> Unit)

// Builds a tool with its arguments in one place.
fun tool(
    name: String,
    title: String,
    description: String,
    need: Need = Need.Read,
    destructive: Boolean = false,
    openWorld: Boolean = false,
    args: Schema.() -> Unit = {},
    run: suspend Ctx.(Args) -> Answer,
) = McpTool(name, title, description, need, need == Need.Read, destructive, openWorld, Schema().apply(args), run)

private val pretty = Json { prettyPrint = true; encodeDefaults = true; explicitNulls = false }

fun ok(value: JsonElement) = Answer(true, "", pretty.encodeToString(JsonElement.serializer(), value))

fun okText(text: String) = Answer(true, text, "")

fun fail(text: String) = Answer(false, text, "")

// Files a tool may read or change: only inside a repository, never inside .git.
object Inside {
    fun file(path: String, repo: File? = null): File {
        val file = File(path).let { if (it.isAbsolute || repo == null) it else File(repo, path) }.canonicalFile
        val root = generateSequence(if (file.isDirectory) file else file.parentFile) { it.parentFile }.firstOrNull { RepoFolder.isRepo(it) }
            ?: throw IllegalArgumentException("${file.path} is not inside a repository with versioning.json")
        require(repo == null || file.startsWith(repo.canonicalFile)) { "${file.path} is outside ${repo?.path}" }
        val parts = file.relativeTo(root).invariantSeparatorsPath.split('/')
        require(".git" !in parts) { "Files inside .git are not opened" }
        return file
    }

    fun rootOf(file: File): File = generateSequence(file) { it.parentFile }.first { it.isDirectory && RepoFolder.isRepo(it) }
}
