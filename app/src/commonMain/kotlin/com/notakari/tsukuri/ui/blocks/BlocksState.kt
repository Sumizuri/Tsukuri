package com.notakari.tsukuri.ui.blocks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.fleeksoft.ksoup.nodes.Document
import com.fleeksoft.ksoup.nodes.Element
import com.notakari.hashiri.files.*
import com.notakari.hashiri.repo.LocalSource
import com.notakari.tsukuri.core.RepoTools
import com.notakari.tsukuri.core.auto.Listing
import com.notakari.tsukuri.core.auto.Memory
import com.notakari.tsukuri.core.auto.Option
import com.notakari.tsukuri.core.auto.Seen
import com.notakari.tsukuri.core.blocks.Ask
import com.notakari.tsukuri.core.blocks.Asks
import com.notakari.tsukuri.core.blocks.Block
import com.notakari.tsukuri.core.blocks.BlockFiles
import com.notakari.tsukuri.core.blocks.BlockRunner
import com.notakari.tsukuri.core.blocks.BlockSource
import com.notakari.tsukuri.core.blocks.Fetch
import com.notakari.tsukuri.core.blocks.Got
import com.notakari.tsukuri.core.blocks.IntoBlock
import com.notakari.tsukuri.core.blocks.Method
import com.notakari.tsukuri.core.blocks.NewFromSite
import com.notakari.tsukuri.core.blocks.PagePick
import com.notakari.tsukuri.core.blocks.PageView
import com.notakari.tsukuri.core.blocks.RunOutcome
import com.notakari.tsukuri.core.blocks.Sample
import com.notakari.tsukuri.core.blocks.SearchFinder
import com.notakari.tsukuri.core.blocks.Suggest
import com.notakari.tsukuri.core.blocks.Suggestion
import com.notakari.tsukuri.system.*
import com.notakari.tsukuri.ui.AppState
import com.notakari.tsukuri.ui.Files
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

// The Blocks screen for one source: the blocks being changed, the runs of each method, and what was picked on the page.
class BlocksState(val source: LocalSource, private val app: AppState) {
    val index: File = source.file ?: File(source.folder ?: File("."), "index.js")
    var doc by mutableStateOf(BlockFiles.read(index))
    var saved by mutableStateOf(doc)
    var handEdited by mutableStateOf(doc?.let { BlockFiles.handEdited(index, it) } ?: false)
    var method by mutableStateOf(Method.Search)
    val samples = mutableStateMapOf<Method, Sample>()
    val outcomes = mutableStateMapOf<Method, RunOutcome>()
    var running by mutableStateOf<Method?>(null)
    var focus by mutableStateOf<Int?>(null)
    var picked by mutableStateOf<Element?>(null)
    var suggestions by mutableStateOf<List<Suggestion>>(emptyList())
    val active = mutableStateMapOf<Method, Int>()
    private val skipped = mutableStateMapOf<String, Boolean>()
    private val answered = mutableStateMapOf<String, Boolean>()
    var said by mutableStateOf<Pair<String, Boolean>?>(null)
    var message by mutableStateOf<String?>(null)
    // The side a narrow window shows: the blocks, or the page and its parts.
    var side by mutableStateOf(0)

    var tab by mutableStateOf(PanelTab.Page)
    val auto = AutoState(app.scope)
    val live = LivePage(this, app)
    val past = BlockHistory()
    private val runner = BlockRunner(app.console, app.network)
    private var job: Job? = null
    private var parsed: Pair<String, Document>? = null

    val dirty: Boolean get() = doc != saved

    init {
        if (doc != null) schedule(150)
    }

    fun chain(): List<Block> = doc?.chain(method).orEmpty()

    private fun remember() = past.keep(doc)

    fun undo() = back(past.undo(doc))

    fun redo() = back(past.redo(doc))

    private fun back(to: BlockSource?) {
        doc = to ?: return
        schedule(0)
    }

    // Reads the whole site by itself. The blocks change only when the person takes the result.
    fun figureOut(address: String) = auto.read(address, BlockRunner(null, null))

    // Opens a tab of the page side, wherever the person is.
    fun show(to: PanelTab) {
        tab = to
        side = 1
    }

    fun mend() = doc?.let { auto.mend(it, Memory.read(index), BlockRunner(null, null)) }

    fun take(made: BlockSource) {
        remember()
        doc = made
        auto.clear()
        outcomes.clear()
        samples.clear()
        runner.forget()
        schedule(0)
    }

    fun take(method: Method, option: Option) {
        auto.report = auto.report?.with(method, option)
    }

    fun edit(blocks: List<Block>) {
        if (blocks == chain()) return
        remember()
        doc = doc?.withChain(method, blocks)
        schedule()
    }

    // Every fetch block of every method loads its page inside the browser, for sites with a bot check.
    fun useBrowserEverywhere() {
        remember()
        var current = doc ?: return
        Method.entries.forEach { m -> current = current.withChain(m, current.chain(m).map { b -> if (b is Fetch) b.copy(browser = true) else b }) }
        doc = current
        message = "The browser is on for every fetch block"
        refetch()
    }

    fun editSource(change: (BlockSource) -> BlockSource) {
        if (doc?.let(change) == doc) return
        remember()
        doc = doc?.let(change)
        schedule()
    }

    fun start(made: BlockSource) {
        doc = made
        outcomes.clear()
        schedule(0)
    }

    // Clears every block so a new site can start from the start panel. A saved blocks.json goes to the backups.
    fun startOver() {
        job?.cancel()
        live.close()
        try {
            BlockFiles.remove(index)
        } catch (error: Exception) {
            message = "Could not remove blocks.json: ${error.message}"
            return
        }
        doc = null
        saved = null
        handEdited = false
        outcomes.clear()
        samples.clear()
        unpick()
        focus = null
        method = Method.Search
        tab = PanelTab.Page
        runner.forget()
        message = "Blocks cleared. index.js is unchanged until you save new blocks"
    }

    fun schedule(wait: Long = 450) {
        job?.cancel()
        job = app.scope.launch {
            delay(wait)
            run(method)
        }
    }

    fun refetch() {
        runner.forget()
        schedule(0)
    }

    fun sample(m: Method): Sample = samples[m] ?: auto(m)

    private fun auto(m: Method): Sample = when (m) {
        Method.Search -> Sample()
        Method.Details, Method.Chapters -> Sample(id = firstId())
        Method.Pages, Method.Videos -> Sample(id = firstId(), chapter = firstChapter())
        Method.Genres, Method.Sorts -> Sample()
    }

    private fun firstId(): String =
        (((outcomes[Method.Search]?.result as? JsonObject)?.get("results") as? JsonArray)?.firstOrNull() as? JsonObject)?.get("mangaId")?.let { (it as? JsonPrimitive)?.content }.orEmpty()

    private fun firstChapter(): String =
        ((outcomes[Method.Chapters]?.result as? JsonArray)?.firstOrNull() as? JsonObject)?.get("id")?.let { (it as? JsonPrimitive)?.content }.orEmpty()

    // Runs a method, first running the ones it takes its sample from when they have not run yet.
    suspend fun run(m: Method) {
        val current = doc ?: return
        if (m in listOf(Method.Details, Method.Chapters, Method.Pages, Method.Videos) && samples[m]?.id.isNullOrBlank() && outcomes[Method.Search] == null) run(Method.Search)
        if ((m == Method.Pages || m == Method.Videos) && samples[m]?.chapter.isNullOrBlank() && outcomes[Method.Chapters] == null) run(Method.Chapters)
        running = m
        try {
            val out = withContext(Background) { runner.run(current, source.entry.hosts, m, sample(m)) }
            outcomes[m] = out
            if (m == method) {
                val keep = focus?.takeIf { out.steps[it]?.page != null }
                focus = keep ?: out.steps.entries.filter { it.value.page != null }.maxByOrNull { it.key }?.key
                refreshPicked()
                live.sync()
            }
        } finally {
            running = null
        }
    }

    // The page the right side shows: the one the focused block fetched.
    fun page(): Pair<Int, PageView>? {
        val steps = outcomes[method]?.steps ?: return null
        val at = focus?.takeIf { steps[it]?.page != null } ?: steps.entries.filter { it.value.page != null }.maxByOrNull { it.key }?.key ?: return null
        return at to steps.getValue(at).page!!
    }

    fun document(): Document? {
        val view = page()?.second ?: return null
        parsed?.takeIf { it.first === view.html || it.first == view.html }?.let { return it.second }
        return PagePick.parse(view.html, view.url).also { parsed = view.html to it }
    }

    // The question Tsukuri asks about the page now, or null when this method has what it needs.
    fun ask(): Ask? {
        val keys = { map: Map<String, Boolean> -> map.keys.filter { it.startsWith("${method.name}:") }.map { it.substringAfter(':') }.toSet() }
        return Asks.current(method, outcomes[method], chain(), document(), keys(skipped), keys(answered))
    }

    fun skipAsk() {
        ask()?.let { skipped["${method.name}:${it.id}"] = true }
        said = null
        live.pushAsk()
    }

    // Answers the question with the clicked part.
    fun answer(element: Element): Boolean {
        val a = ask() ?: return false
        val doc = document() ?: return false
        val result = a.take(doc, element, chain())
        said = result.said to (result.chain != null)
        result.chain?.let {
            answered["${method.name}:${a.id}"] = true
            edit(it)
        }
        return true
    }

    // Sets the search address and tries one search, so the results show in the page.
    fun useSearch(url: String) {
        val current = doc ?: return
        doc = NewFromSite.withSearch(current, url)
        if (sample(Method.Search).query.isBlank()) samples[Method.Search] = sample(Method.Search).copy(query = "the")
        said = "Search address set to $url. Trying a search for \"${sample(Method.Search).query}\"." to true
        schedule(0)
    }

    // A click on the site's search box: take the search address from the page when it has one.
    fun searchBox() {
        val page = document() ?: return
        val found = SearchFinder.find(page, doc?.base.orEmpty())
        if (found != null) {
            useSearch(found)
        } else {
            said = "This search box works with the site's scripts. Search on the site in your web browser, copy the address of the results, and paste it below." to false
        }
    }

    fun pasteResults(address: String) {
        val found = SearchFinder.fromResults(address, doc?.base.orEmpty())
        if (found == null) said = "Could not find the search words in that address. It should look like site.com/search?q=words." to false else useSearch(found)
    }

    // The block that clicks go into: the one picked, or else the first list, object or values block.
    fun target(): Int? = active[method]?.takeIf { IntoBlock.canTake(chain().getOrNull(it)) } ?: IntoBlock.default(chain())

    fun activate(i: Int) {
        active[method] = i
        val steps = outcomes[method]?.steps.orEmpty()
        steps.entries.filter { it.key <= i && it.value.page != null }.maxByOrNull { it.key }?.key?.let { focus = it }
        refreshPicked()
        live.sync()
    }

    // The target block's suggestions first, then the general ones that do not say the same thing.
    private fun suggestFor(doc: Document, element: Element): List<Suggestion> {
        val into = IntoBlock.suggest(doc, element, method, chain(), target())
        val general = Suggest.forElement(doc, element, method, chain()).filterNot { s ->
            into.isNotEmpty() && (s.title.startsWith("Add ") || s.title.startsWith("Use these") && into.any { it.title.contains("the values of block") })
        }
        return into + general
    }

    fun pick(element: Element, showList: Boolean = true) {
        picked = element
        suggestions = document()?.let { suggestFor(it, element) }.orEmpty()
        if (showList) tab = PanelTab.Suggest
    }

    fun unpick() {
        picked = null
        suggestions = emptyList()
    }

    private fun refreshPicked() {
        val doc = document() ?: return
        val old = picked ?: return
        if (old.ownerDocument() != doc) {
            unpick()
        } else {
            suggestions = suggestFor(doc, old)
        }
    }

    fun apply(s: Suggestion) {
        s.change?.let { edit(it(chain())) }
        s.copy?.let {
            Files.copy(it)
            message = "Copied $it"
        }
    }

    fun save() {
        val current = doc ?: return
        try {
            val written = BlockFiles.save(index, current)
            doc = written
            saved = written
            handEdited = false
            keepKnown(written)
            app.opened.value?.repo?.takeIf { RepoTools.entry(it, source.entry.id) != null }?.let { repo -> RepoTools.addAbilities(repo, source.entry.id, Listing.abilities(written)) }
            app.opened.value?.repo?.let { repo -> RepoTools.fixHashes(repo, repo.sources.filter { it.entry.id == source.entry.id }) }
            message = "Saved index.js and blocks.json"
        } catch (error: Exception) {
            message = "Could not save: ${error.message}"
        }
    }

    // Notes what a working source gives, so a later repair can tell what went missing.
    private fun keepKnown(source: BlockSource) {
        val all = outcomes.toMap()
        if (source.needed().any { stepWorks(all[it], it) != true } || Method.Videos in source.needed()) return
        val read = all.getValue(Method.Pages).result as? JsonObject
        val words = Memory.words(read ?: return)
        val seen = Seen(Got.results(all[Method.Search]), sample(Method.Details).id, Got.info(all[Method.Details]), Got.results(all[Method.Chapters]), sample(Method.Pages).chapter, List(Got.pages(all.getValue(Method.Pages))) { "" }, words["text"].orEmpty())
        Memory.of(source.base, seen, samples[Method.Search]?.query.orEmpty())?.let { Memory.keep(index, it) }
    }
}
