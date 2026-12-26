package com.notakari.tsukuri.cli.mcp

import com.notakari.tsukuri.core.Answer
import com.notakari.tsukuri.core.AppPaths
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.ConcurrentHashMap

// A local MCP server on stdin and stdout, so AI tools on this computer can make, run and check sources. It opens no port.
object Mcp {
    private val versions = listOf("2025-11-25", "2025-06-18", "2025-03-26", "2024-11-05")
    private val levels = listOf("debug", "info", "notice", "warning", "error", "critical", "alert", "emergency")
    private val out = System.out
    private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val running = ConcurrentHashMap<String, Job>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    // Tools that change things run one at a time, in the order they came, while reading tools run side by side.
    private val changes = Mutex()

    // The last change asked for. A read waits for it, so it sees every change sent before it.
    @Volatile private var lastChange: Job? = null

    @Volatile private var level = "info"

    // Every tool, in the order an AI app lists them.
    val tools: List<McpTool> = listOf(Guide.tool) + RunTools.all + FileTools.all + WebTools.all + WorkTools.git + WorkTools.blocks

    private val instructions = """
        Tsukuri makes, runs and checks sources in the Inkstone format on this computer. A repository is a folder with versioning.json and one folder per source with index.js.
        Start with the guide tool: topic workflow says which tools to call for each job, format and api say how a source is written, example is a whole file.
        Run methods with run_method and check with check_source. Change files with edit_file, and undo_change puts a file back.
        Most tools take repo. When it is left out, the repository last opened in the Tsukuri window is used.
        Some tools only show when the person allowed them in Tsukuri Settings, AI tools: changing files, git, deleting.
    """.trimIndent()

    fun serve(): Int {
        System.setOut(System.err)
        val input = System.`in`.bufferedReader(Charsets.UTF_8)
        while (true) {
            val line = input.readLine() ?: break
            if (line.isBlank()) continue
            when (val message = runCatching { Json.parseToJsonElement(line) }.getOrNull()) {
                is JsonObject -> receive(message) { reply -> reply?.let(::send) }
                is JsonArray -> batch(message)
                else -> send(failure(null, -32700, "The line is not JSON"))
            }
        }
        runBlocking { running.values.forEach { it.join() } }
        return 0
    }

    // Older clients may send many messages in one list, and get one list of answers back.
    private fun batch(items: JsonArray) {
        if (items.isEmpty()) return send(failure(null, -32600, "The list is empty"))
        val answers = items.map { item ->
            val done = CompletableDeferred<JsonObject?>()
            val message = item as? JsonObject
            if (message == null) done.complete(failure(null, -32600, "Not a request")) else if (!receive(message) { done.complete(it) }) done.complete(null)
            done
        }
        scope.launch {
            val replies = answers.awaitAll().filterNotNull()
            if (replies.isNotEmpty()) send(JsonArray(replies))
        }
    }

    // Starts one message. False when it is a notice, which gets no answer.
    private fun receive(message: JsonObject, answer: (JsonObject?) -> Unit): Boolean {
        val id = message["id"]
        val method = message["method"]?.jsonPrimitive?.contentOrNull
        if (method == null) {
            if (id != null && message["result"] == null && message["error"] == null) answer(failure(id, -32600, "No method"))
            return id != null && message["result"] == null && message["error"] == null
        }
        val params = message["params"] as? JsonObject ?: JsonObject(emptyMap())
        if (id == null) {
            notice(method, params)
            return false
        }
        // Each request runs on its own, so a long check never holds up a ping or a cancel.
        val key = id.toString()
        val changing = method == "tools/call" && tools.firstOrNull { it.name == (params["name"] as? JsonPrimitive)?.contentOrNull }?.readOnly == false
        val before = if (changing) null else lastChange
        val job = scope.launch(start = if (changing) CoroutineStart.UNDISPATCHED else CoroutineStart.DEFAULT) {
            before?.join()
            val reply = try {
                success(id, if (changing) changes.withLock { withContext(Dispatchers.IO) { handle(method, params) } } else handle(method, params))
            } catch (_: CancellationException) {
                null
            } catch (error: UnknownMethod) {
                failure(id, -32601, error.message ?: "Unknown method")
            } catch (error: IllegalArgumentException) {
                failure(id, -32602, error.message ?: "wrong arguments")
            } catch (error: Exception) {
                failure(id, -32603, error.message ?: error.toString())
            } finally {
                running.remove(key)
            }
            answer(reply)
        }
        if (job.isActive) running[key] = job
        if (changing) lastChange = job
        return true
    }

    private fun notice(method: String, params: JsonObject) {
        if (method == "notifications/cancelled") {
            params["requestId"]?.let { running.remove(it.toString())?.cancel() }
        }
    }

    private suspend fun handle(method: String, params: JsonObject): JsonElement = when (method) {
        "initialize" -> buildJsonObject {
            val asked = params["protocolVersion"]?.jsonPrimitive?.contentOrNull
            put("protocolVersion", if (asked in versions) asked else versions.first())
            putJsonObject("capabilities") {
                putJsonObject("tools") { put("listChanged", false) }
                putJsonObject("resources") { put("subscribe", false); put("listChanged", false) }
                putJsonObject("prompts") { put("listChanged", false) }
                putJsonObject("logging") {}
                putJsonObject("completions") {}
            }
            putJsonObject("serverInfo") {
                put("name", "tsukuri")
                put("title", "Tsukuri")
                put("version", System.getProperty("tsukuri.version") ?: System.getProperty("jpackage.app-version") ?: "dev")
            }
            put("instructions", instructions)
        }
        "ping" -> JsonObject(emptyMap())
        "logging/setLevel" -> {
            params["level"]?.jsonPrimitive?.contentOrNull?.takeIf { it in levels }?.let { level = it }
            JsonObject(emptyMap())
        }
        "tools/list" -> buildJsonObject { put("tools", buildJsonArray { tools.filter { it.need.allowed }.forEach { add(it.describe()) } }) }
        "tools/call" -> call(params)
        "resources/list" -> Guide.resources()
        "resources/templates/list" -> Guide.templates()
        "resources/read" -> Guide.read(params["uri"]?.jsonPrimitive?.contentOrNull ?: throw IllegalArgumentException("Missing uri"))
        "prompts/list" -> Guide.promptList()
        "prompts/get" -> Guide.prompt(
            params["name"]?.jsonPrimitive?.contentOrNull ?: throw IllegalArgumentException("Missing name"),
            (params["arguments"] as? JsonObject)?.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull.orEmpty() }.orEmpty(),
        )
        "completion/complete" -> Guide.complete(params)
        else -> throw UnknownMethod(method)
    }

    private class UnknownMethod(method: String) : Exception("Unknown method $method")

    private suspend fun call(params: JsonObject): JsonObject {
        val name = params["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
        val args = params["arguments"] as? JsonObject ?: JsonObject(emptyMap())
        val token = (params["_meta"] as? JsonObject)?.get("progressToken")
        val tool = tools.firstOrNull { it.name == name } ?: throw IllegalArgumentException("Unknown tool $name")
        logUse(name, args)
        val answer = if (!tool.need.allowed) {
            fail("${tool.title} is off. The person can turn on \"${tool.need.setting}\" in Tsukuri Settings, AI tools.")
        } else {
            val ctx = Ctx(
                progress = { done, total, text -> if (token != null) progress(token, done, total, text) },
                log = { lvl, text -> log(lvl, name, text) },
            )
            try {
                tool.run(ctx, Args(args))
            } catch (error: CancellationException) {
                throw error
            } catch (error: IllegalArgumentException) {
                fail(error.message ?: "wrong arguments")
            } catch (error: Exception) {
                fail("${error::class.simpleName}: ${error.message}")
            }
        }
        return Results.of(answer, (args["max_items"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull(), (args["full"] as? JsonPrimitive)?.contentOrNull == "true")
    }

    private fun progress(token: JsonElement, done: Int, total: Int, message: String) = send(buildJsonObject {
        put("jsonrpc", "2.0")
        put("method", "notifications/progress")
        putJsonObject("params") {
            put("progressToken", token)
            put("progress", done)
            if (total > 0) put("total", total)
            put("message", message)
        }
    })

    private fun log(lvl: String, logger: String, text: String) {
        if (levels.indexOf(lvl) < levels.indexOf(level)) return
        send(buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "notifications/message")
            putJsonObject("params") { put("level", lvl); put("logger", logger); put("data", text) }
        })
    }

    private fun logUse(name: String, args: JsonObject) {
        val shown = args.entries.joinToString(" ") { (k, v) -> "$k=${(v as? JsonPrimitive)?.content ?: v.toString()}".take(200) }
        try {
            AppPaths.toolUse.appendText("${LocalDateTime.now().format(stamp)}  $name  $shown\n")
        } catch (_: IOException) {
        }
    }

    private fun send(message: JsonElement) {
        synchronized(out) {
            out.write((message.toString() + "\n").toByteArray(Charsets.UTF_8))
            out.flush()
        }
    }

    private fun success(id: JsonElement, result: JsonElement) = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id)
        put("result", result)
    }

    private fun failure(id: JsonElement?, code: Int, message: String) = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", id ?: JsonNull)
        putJsonObject("error") { put("code", code); put("message", message) }
    }
}
