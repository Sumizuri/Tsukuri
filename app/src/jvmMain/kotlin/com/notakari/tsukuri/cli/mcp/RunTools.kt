package com.notakari.tsukuri.cli.mcp

import com.notakari.hashiri.check.CheckDepth
import com.notakari.hashiri.check.Outcome
import com.notakari.hashiri.check.SourceCheck
import com.notakari.hashiri.check.SourceReport
import com.notakari.hashiri.repo.SourceEntry
import com.notakari.hashiri.shape.Issue
import com.notakari.hashiri.shape.ShapeCheck
import com.notakari.tsukuri.core.Answer
import com.notakari.tsukuri.core.CheckAll
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.History
import com.notakari.tsukuri.core.RowStatus
import com.notakari.tsukuri.core.SourceStore
import com.notakari.tsukuri.core.Tools
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

// Tools that run sources, check them and read past runs.
object RunTools {
    private val json = Json { encodeDefaults = true; explicitNulls = false }
    private const val Methods = "browse, search, details, chapters, pages, videos, genres, feeds, dates or call"

    val all: List<McpTool> = listOf(
        tool("list_sources", "List sources", "Every source in a repository with id, name, medium, version, language, hosts and capabilities. find narrows it by id or name.", args = {
            repo()
            text("find", "Only sources whose id or name has this text", required = false)
            pick("medium", "Only sources of this medium", listOf("comics", "novel", "anime", "both"), required = false); big()
        }) { a ->
            val find = a.optional("find")?.lowercase()
            val medium = a.optional("medium")
            val list = Engine.open(a.repo()).sources.map { it.entry }
                .filter { find == null || find in it.id.lowercase() || find in it.name.lowercase() }
                .filter { medium == null || it.medium == medium }
            ok(buildJsonArray { list.forEach { add(json.encodeToJsonElement(SourceEntry.serializer(), it.copy(settingsSchema = emptyList(), description = null))) } })
        },
        tool("source_info", "Source info", "One source's versioning.json entry, file path, size and whether the file matches its sha256.", args = { repo(); source() }) { a ->
            val s = Tools.source(a.path(), a.text("source"))
            ok(buildJsonObject {
                put("file", s.file?.absolutePath)
                put("bytes", s.file?.length() ?: 0)
                put("hashMatches", s.hashMatches())
                put("hasBlocks", s.file?.let { java.io.File(it.parentFile, "blocks.json").isFile } ?: false)
                put("entry", json.encodeToJsonElement(SourceEntry.serializer(), s.entry))
            })
        },
        tool("source_settings", "Source settings", "The settings a source offers (settingsSchema) and the values Tsukuri runs it with.", args = { repo(); source() }) { a ->
            val s = Tools.source(a.path(), a.text("source"))
            val values = SourceStore.settingsOf(s.entry.id).value
            ok(buildJsonObject {
                put("schema", json.encodeToJsonElement(kotlinx.serialization.builtins.ListSerializer(com.notakari.hashiri.repo.SettingField.serializer()), s.entry.settingsSchema))
                put("values", buildJsonObject { values.forEach { (k, v) -> put(k, v) } })
            })
        },
        tool("set_source_setting", "Set a source setting", "Sets the value Tsukuri runs a source with, as App.getSourceSetting reads it. Empty value clears it.", Need.Write, args = {
            source()
            text("key", "The setting key from settingsSchema")
            text("value", "The value as text, empty to clear", required = false)
        }) { a ->
            SourceStore.setSetting(a.text("source"), a.text("key"), a.optional("value"))
            okText("Set ${a.text("key")} of ${a.text("source")} to ${a.optional("value") ?: "nothing"}")
        },
        tool(
            "run_method", "Run a method",
            "Run one method like an app would: the result, field problems, console lines and requests. method is $Methods. " +
                "args: browse [feed], search [words], details [mangaId], chapters [mangaId], pages [mangaId, chapterId], videos [mangaId, chapterId], call [methodName, jsonArgsList].",
            openWorld = true,
            args = {
                repo(); source()
                pick("method", Methods, listOf("browse", "search", "details", "chapters", "pages", "videos", "genres", "feeds", "dates", "call"))
                list("args", "The method's arguments as text")
                text("path", "A source folder or index.js to run instead of a repository source", required = false)
                big()
            },
        ) { a -> Tools.callMethod(Tools.source(a.path(), a.text("source")), a.text("method"), a.list("args")) },
        tool("call_method", "Call any method", "Call any method of the Source class with JSON arguments, such as getSearchResults with [{\"title\":\"one\"}].", openWorld = true, args = {
            repo(); source()
            text("method", "The method name")
            anyList("args", "The arguments as a JSON list")
            text("path", "A source folder or index.js instead of a repository source", required = false)
            big()
        }) { a -> Tools.call(Tools.source(a.path(), a.text("source")), a.text("method"), a.anyList("args")) },
        tool("eval_js", "Run JavaScript", "Run JavaScript inside a loaded source. source is the Source instance, and App, cheerio and CryptoJS are there. await works.", openWorld = true, args = {
            repo(); source()
            text("code", "The JavaScript")
        }) { a -> Tools.eval(Tools.source(a.path(), a.text("source")), a.text("code")) },
        tool("shape_check", "Check a result shape", "Checks a JSON result against the fields the apps read, without running anything. kind is search, details, chapters, pages, feeds, genres or videos.", args = {
            pick("kind", "Which result it is", listOf("search", "details", "chapters", "pages", "feeds", "genres", "videos"))
            text("json", "The result as JSON text")
            bool("prose", "A novel chapter, which has text instead of pages")
        }) { a -> shape(a.text("kind"), Json.parseToJsonElement(a.text("json")), a.bool("prose")) },
        tool("check_source", "Check a source", "Checks one source end to end: load, feeds, browse, paging, genres, search, details, chapters, pages and network rules.", openWorld = true, args = {
            repo(); source()
            bool("quick", "Only the main steps")
        }) { a -> checkOne(a) },
        tool("check_all", "Check all sources", "Checks many sources at once, each in its own engine, and gives the broken and warning ones with what changed since the last run. Sends progress. Can take minutes.", openWorld = true, args = {
            repo()
            list("only", "Only these source ids")
            int("parallel", "How many run at once, 8 by default", 8)
            bool("quick", "Only the main steps")
            big()
        }) { a -> checkAll(a) },
        tool("last_run", "Last run", "The last saved Check all run of a repository: what works, what is broken and why. A run of only some sources counts too.", args = { repo(); big() }) { a ->
            val run = History.list(a.repo().path).firstOrNull() ?: return@tool fail("No run saved for that repository yet")
            ok(summary(run.reports, run.startedAt, History.changes(run.reports, History.list(run.repo).firstOrNull { it.startedAt < run.startedAt && !it.partial && !it.stopped }).mapValues { it.value.label }))
        },
        tool("run_history", "Run history", "The saved runs of a repository, newest first, with counts.", args = { repo(); int("count", "How many runs", 10) }) { a ->
            ok(buildJsonArray {
                History.list(a.repo().path).take(a.int("count") ?: 10).forEach { r ->
                    add(buildJsonObject {
                        put("startedAt", r.startedAt)
                        put("seconds", (r.finishedAt - r.startedAt) / 1000)
                        put("sources", r.reports.size)
                        put("broken", r.reports.count { it.outcome == Outcome.Fail })
                        put("warnings", r.reports.count { it.outcome == Outcome.Warn })
                        put("full", r.full)
                        put("partial", r.partial)
                        put("stopped", r.stopped)
                    })
                }
            })
        },
        tool("source_history", "Source history", "How one source did in each saved run, newest first.", args = { repo(); source(); int("count", "How many runs", 10) }) { a ->
            val id = a.text("source")
            ok(buildJsonArray {
                History.list(a.repo().path).take(a.int("count") ?: 10).forEach { r ->
                    val report = r.reports.firstOrNull { it.sourceId == id } ?: return@forEach
                    add(buildJsonObject { put("startedAt", r.startedAt); put("outcome", report.outcome.name); put("version", report.version); put("problem", report.summary) })
                }
            })
        },
    )

    private fun shape(kind: String, value: JsonElement, prose: Boolean): Answer {
        val issues: List<Issue> = when (kind) {
            "search", "browse" -> ShapeCheck.searchResults(value)
            "details" -> ShapeCheck.details(value)
            "chapters" -> ShapeCheck.chapters(value)
            "pages" -> ShapeCheck.chapterDetails(value, prose)
            "feeds" -> ShapeCheck.feeds(value, false)
            "genres", "tags" -> ShapeCheck.tags(value)
            "videos" -> ShapeCheck.videos(value)
            else -> throw IllegalArgumentException("Unknown kind $kind")
        }
        return ok(buildJsonObject {
            put("ok", issues.none { it.severity == com.notakari.hashiri.shape.Severity.Fail })
            putJsonArray("issues") { issues.forEach { add(buildJsonObject { put("severity", it.severity.name); put("path", it.path); put("message", it.message) }) } }
        })
    }

    private suspend fun Ctx.checkOne(a: Args): Answer {
        val source = Tools.source(a.path(), a.text("source"))
        val transport = Engine.transport()
        var done = 0
        val report = try {
            SourceCheck(source.entry, source.body(com.notakari.tsukuri.core.Extensions.signers()), Engine.options(transport), if (a.bool("quick")) CheckDepth.Quick else CheckDepth.Full, source.hashMatches()) { step ->
                done++
                progress(done, 0, "${step.name}: ${step.outcome.name.lowercase()}")
            }.run()
        } finally {
            transport.close()
        }
        // The verdict first, then only the steps that did not pass in full, then the rest by name.
        val body = buildJsonObject {
            put("source", report.sourceId)
            put("version", report.version)
            put("outcome", report.outcome.name)
            put("summary", report.summary)
            put("seconds", report.millis / 1000.0)
            put("requests", report.requests)
            put("problems", buildJsonArray {
                report.steps.filter { it.outcome == Outcome.Fail || it.outcome == Outcome.Warn }.forEach { s ->
                    add(json.encodeToJsonElement(com.notakari.hashiri.check.CheckStep.serializer(), s))
                }
            })
            put("passed", buildJsonArray { report.steps.filter { it.outcome == Outcome.Pass }.forEach { add(JsonPrimitive("${it.name}: ${it.detail}")) } })
        }
        return Answer(report.outcome != Outcome.Fail, "", body.toString())
    }

    private suspend fun Ctx.checkAll(a: Args): Answer {
        val repo = a.repo()
        val only = a.list("only").toSet().takeIf { it.isNotEmpty() }
        val sources = Engine.open(repo).sources.filter { only == null || it.entry.id in only }
        val checks = CheckAll()
        val job = checks.start(repo.path, sources, alerts = false, partial = only != null, parallel = a.int("parallel"), full = a.boolOrNull("quick")?.not())
            ?: return fail("A run is already going")
        var told = -1
        try {
            while (job.isActive) {
                val done = checks.run.value.rows.count { it.status == RowStatus.Done }
                if (done != told) {
                    told = done
                    progress(done, sources.size, "$done of ${sources.size} sources checked")
                }
                delay(500)
            }
        } catch (cancel: kotlinx.coroutines.CancellationException) {
            checks.stop()
            throw cancel
        }
        val state = checks.run.value
        return ok(summary(state.rows.mapNotNull { it.report }, state.startedAt, state.rows.associate { it.entry.id to it.change?.label }))
    }

    fun summary(reports: List<SourceReport>, startedAt: Long, changes: Map<String, String?> = emptyMap()): JsonObject = buildJsonObject {
        put("startedAt", startedAt)
        put("working", reports.count { it.outcome != Outcome.Fail })
        put("broken", reports.count { it.outcome == Outcome.Fail })
        put("warnings", reports.count { it.outcome == Outcome.Warn })
        put("problems", buildJsonArray {
            reports.filter { it.outcome != Outcome.Pass }.sortedBy { it.outcome }.forEach { r ->
                add(buildJsonObject {
                    put("source", r.sourceId)
                    put("outcome", r.outcome.name)
                    changes[r.sourceId]?.let { put("change", it) }
                    put("problem", r.summary)
                })
            }
        })
    }
}
