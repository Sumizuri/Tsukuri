package com.notakari.tsukuri.cli.mcp

import com.fleeksoft.ksoup.Ksoup
import com.notakari.hashiri.browser.RenderRequest
import com.notakari.hashiri.net.HostRules
import com.notakari.hashiri.net.HttpRequest
import com.notakari.hashiri.net.SourceHttp
import com.notakari.tsukuri.core.Browser
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.Kind
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.RepoFetch
import com.notakari.tsukuri.core.Shelves
import com.notakari.tsukuri.core.Tools
import com.notakari.tsukuri.core.Workspaces
import com.notakari.tsukuri.core.blocks.SearchFinder
import java.io.File
import kotlin.time.Duration.Companion.seconds
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

// Tools that look at sites the way a source does, and that get repositories.
object WebTools {
    val all: List<McpTool> = listOf(
        tool("fetch_url", "Fetch a page", "Fetches an address the way a source would, with its user agent, redirects and retries. Gives status, headers and the body, cut to max_chars.", openWorld = true, args = {
            text("url", "The address")
            pick("method", "The request method", listOf("GET", "POST", "PUT", "DELETE", "HEAD"), default = "GET")
            obj("headers", "Request headers as an object", required = false)
            text("body", "A request body", required = false)
            int("max_chars", "How much of the body to give back", 20000)
            repo()
            text("source", "Apply this source's hosts list", required = false)
        }) { a ->
            val hosts = a.optional("source")?.let { Tools.source(a.repo().path, it).entry.hosts }
            val headers = (a.raw["headers"] as? kotlinx.serialization.json.JsonObject)?.mapValues { (_, v) -> (v as? JsonPrimitive)?.content.orEmpty() }.orEmpty()
            val limit = a.int("max_chars") ?: 20_000
            Engine.transport().use { transport ->
                val page = SourceHttp("mcp", transport, HostRules(hosts)).send(HttpRequest(a.text("url"), a.optional("method") ?: "GET", headers, a.optional("body")))
                ok(buildJsonObject {
                    put("status", page.status)
                    put("url", page.url)
                    put("chars", page.data.length)
                    putJsonObject("headers") { page.headers.forEach { (k, v) -> put(k, v) } }
                    put("body", page.data.take(limit))
                    if (page.data.length > limit) put("cut", true)
                })
            }
        },
        tool("test_selector", "Try a selector", "Fetches a page the way a source would and runs a CSS selector with the same cheerio. Gives the count and the first matches.", openWorld = true, args = {
            text("url", "The page address")
            text("selector", "The CSS selector")
            text("attr", "An attribute to read from each match, such as href", required = false)
            repo()
            text("source", "Apply this source's hosts list", required = false)
        }) { a -> Tools.select(a.text("url"), a.text("selector"), a.optional("attr"), a.optional("source")?.let { a.repo().path }, a.optional("source")) },
        tool("find_search", "Find the search address", "Reads a site's search form or its JSON-LD search action and gives the search address, with {base} for the site and {query} for the words.", openWorld = true, args = {
            text("url", "The site address")
        }) { a ->
            val url = a.text("url")
            Engine.transport().use { transport ->
                val page = SourceHttp("mcp", transport, HostRules(null)).send(HttpRequest(url))
                val found = SearchFinder.find(Ksoup.parse(page.data, page.url), page.url)
                if (found == null) fail("No search form or search action found on ${page.url}") else okText(found)
            }
        },
        tool("render_page", "Load in the browser", "Loads a page in the hidden browser, waits out a bot check, and gives the title, the result of a script and the page if asked.", openWorld = true, args = {
            text("url", "The address")
            text("wait", "A CSS selector to wait for", required = false)
            text("script", "JavaScript to run in the page. Its value comes back.", required = false)
            bool("html", "Give back the page after it ran")
            int("max_chars", "How much of the page to give back", 30000)
        }) { a ->
            val broker = Browser.broker ?: return@tool fail(Browser.missing ?: "No browser")
            val result = broker.render(RenderRequest(a.text("url"), waitFor = a.optional("wait"), script = a.optional("script"), timeout = 40.seconds))
            val title = Regex("<title[^>]*>([^<]*)</title>", RegexOption.IGNORE_CASE).find(result.html)?.groupValues?.get(1)?.trim()
            ok(buildJsonObject {
                put("url", result.url)
                put("title", title)
                put("timedOut", result.timedOut)
                put("chars", result.html.length)
                result.result?.let { put("script", it) }
                if (a.bool("html")) put("html", result.html.take(a.int("max_chars") ?: 30_000))
            })
        },
        tool("solve_check", "Pass a bot check", "Opens a window on the site so the person at the computer can pass a bot check. Waits until they close it. The hidden browser keeps the pass.", openWorld = true, args = {
            text("url", "The address")
        }) { a ->
            val broker = Browser.broker ?: return@tool fail(Browser.missing ?: "No browser")
            broker.solve(a.text("url"))
            okText("The window was closed. The hidden browser keeps what was passed.")
        },
        tool("browser_log", "Browser log", "The last lines the hidden browser wrote, for when a page does not load.", args = { int("count", "How many lines", 40) }) { a ->
            okText(Browser.lines().takeLast(a.int("count") ?: 40).joinToString("\n").ifEmpty { Browser.missing ?: "The browser has written nothing yet" })
        },
        tool("recent_repos", "Recent repositories", "The repositories opened in Tsukuri and the ones it downloaded, with where they came from.", args = {}) { _ ->
            val kept = Workspaces.all()
            ok(buildJsonObject {
                put("last", PrefsStore.now.lastRepo)
                put("recent", buildJsonArray { PrefsStore.now.recent.forEach { add(JsonPrimitive(it)) } })
                put("downloaded", buildJsonArray { kept.forEach { w -> add(buildJsonObject { put("path", w.path); put("from", w.origin); put("kind", w.kind) }) } })
            })
        },
        tool("get_repo", "Get a repository", "Downloads a repository from GitHub or a published link as a local folder: git clone, or every index.js of a published site.", Need.Write, openWorld = true, args = {
            text("link", "A GitHub page, owner/name, or a published site with versioning.json")
            text("into", "The folder to put it in. Tsukuri's repository folder by default.", required = false)
        }) { a ->
            val parent = a.optional("into")?.let(::File) ?: Shelves.folder(Kind.Repository)
            val folder = Engine.transport().use { transport -> RepoFetch.get(transport, a.text("link"), parent) { line -> log("info", line) } }
            PrefsStore.remember(folder.absolutePath)
            okText("Saved to ${folder.path}")
        },
        tool("update_repo", "Update a repository", "Updates a repository Tsukuri downloaded: git pull, or a fresh download that keeps files you edited.", Need.Write, openWorld = true, args = { repo() }) { a ->
            val folder = a.repo()
            val workspace = Workspaces.of(folder) ?: return@tool fail("Tsukuri did not download ${folder.path}. Use git_pull for a clone made another way.")
            val result = Engine.transport().use { transport -> RepoFetch.update(transport, workspace) { line -> log("info", line) } }
            okText(if (workspace.isGit) result.note else "${result.replaced} updated, ${result.added} added, ${result.kept.size} kept because they were edited")
        },
    )
}
