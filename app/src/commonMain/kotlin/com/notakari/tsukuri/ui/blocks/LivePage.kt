package com.notakari.tsukuri.ui.blocks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notakari.tsukuri.core.Browser
import com.notakari.tsukuri.core.BrowserSystem
import com.notakari.tsukuri.core.Hands
import com.notakari.tsukuri.core.blocks.BlockCode
import com.notakari.tsukuri.core.blocks.BrowserPick
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.IntoBlock
import com.notakari.tsukuri.core.blocks.MakeList
import com.notakari.tsukuri.core.blocks.MakeObject
import com.notakari.tsukuri.core.blocks.MakeValues
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.PickEvent
import com.notakari.tsukuri.core.blocks.PickUpdate
import com.notakari.tsukuri.core.blocks.PickWindow
import com.notakari.tsukuri.core.blocks.Prose
import com.notakari.tsukuri.core.blocks.SearchFinder
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Files
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject

// Where parts are picked: the page inside Tsukuri, the person's own browser, or a window of the real site.
enum class PickMode { Inside, Browser, Site }

// The open page that parts are clicked on, and what a click on it does.
class LivePage(private val state: BlocksState, private val app: AppState) {
    var open by mutableStateOf(false)
        private set
    var mode by mutableStateOf<PickMode?>(null)
        private set
    var address by mutableStateOf<String?>(null)
        private set
    private var window: PickWindow? = null

    // Opens the focused page: in a window of the site when the helper is there, or in the person's own browser.
    fun start(want: PickMode) {
        val view = state.page()?.second ?: return say("Run a fetch block first, so there is a page to open")
        val running = window
        if (want == PickMode.Browser && running is BrowserPick && running.open) return browse(running.address)
        if (want == PickMode.Inside && running != null && running.open) return
        val site = if (want == PickMode.Site) BrowserSystem.window() ?: return say(Browser.missing ?: "No browser") else null
        running?.let { old -> app.scope.launch { old.close() } }
        val pick: PickWindow = site ?: BrowserPick(bar = want != PickMode.Inside)
        window = pick
        app.scope.launch {
            try {
                if (pick is BrowserPick) pick.update(view.url, view.html, reveals())
                pick.update(PickUpdate.ask(state.ask()?.prompt))
                pick.open(view.url, view.html)
                pick.update(PickUpdate.ask(state.ask()?.prompt))
                open = true
                mode = want
                if (pick is BrowserPick) {
                    address = pick.address
                    if (want == PickMode.Browser) browse(pick.address)
                }
                launch { pick.closed() }
                while (isActive && pick.open && window === pick) {
                    pick.poll().forEach { event -> handle(pick, event) }
                    delay(200)
                }
            } catch (error: Exception) {
                say("Picking failed: ${error.message}")
            } finally {
                if (window === pick) clear()
            }
        }
    }

    private fun say(text: String) {
        state.message = text
    }

    private fun clear() {
        open = false
        address = null
        mode = null
    }

    private fun browse(address: String) {
        say(if (Files.browse(address)) "Opened the page in your browser" else "Open $address in your browser")
    }

    fun pushAsk() {
        val pick = window ?: return
        val prompt = state.ask()?.prompt
        app.scope.launch { pick.update(PickUpdate.ask(prompt)) }
    }

    // Keeps an open browser tab on the page the right side shows.
    fun sync() {
        pushAsk()
        val pick = window as? BrowserPick ?: return
        val view = state.page()?.second ?: return
        pick.update(view.url, view.html, reveals())
    }

    // The selectors the blocks read, so the browser page shows those parts even when the site hides them until its scripts run.
    private fun reveals(): List<String> = BlockCode.deep(state.chain()).flatMap { block ->
        when (block) {
            is MakeList -> if (block.css.isBlank()) emptyList() else listOf(block.css) + block.fields.filter { it.css.isNotBlank() }.map { "${block.css} ${it.css}" }
            is MakeObject -> block.fields.map { it.css }.filterNot { bareTag.matches(it.trim()) }
            is MakeValues -> listOf(block.read.css)
            is Prose -> listOf(block.css)
            is Fetch -> listOf(block.next)
            else -> emptyList()
        }
    }.filter { it.isNotBlank() }.distinct()

    private val bareTag = Regex("(?i)[a-z][a-z0-9]*")

    // Shows every part the site keeps hidden until its scripts run.
    fun reveal() {
        val pick = window ?: return
        app.scope.launch { pick.update(buildJsonObject { put("revealAll", JsonPrimitive(true)) }) }
    }

    private suspend fun handle(pick: PickWindow, event: PickEvent) {
        val told: suspend () -> Unit = { state.said?.let { (text, ok) -> pick.update(PickUpdate.say(Hands.say(text), ok)) } }
        when (event) {
            is PickEvent.Clicked -> {
                val doc = state.document() ?: return
                val element = PagePick.match(doc, event.print)
                if (element == null) {
                    state.unpick()
                    pick.update(PickUpdate.say("That part is not in the page the source gets. The site's scripts make it, so turn on Use the browser in the fetch block.", false))
                } else if (!event.menu && state.method == Method.Search && SearchFinder.isSearchBox(element)) {
                    state.searchBox()
                    told()
                } else if (!event.menu && state.answer(element)) {
                    told()
                } else {
                    state.pick(element, showList = mode != PickMode.Inside)
                    pick.update(PickUpdate.menu(state.suggestions, Hands.say(IntoBlock.about(state.chain(), state.target()))))
                }
            }
            is PickEvent.Chose -> state.suggestions.getOrNull(event.index)?.let(state::apply)
            PickEvent.Skip -> state.skipAsk()
        }
    }

    fun close() {
        val pick = window ?: return
        window = null
        clear()
        app.scope.launch { pick.close() }
    }
}
