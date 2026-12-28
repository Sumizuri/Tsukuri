package com.notakari.tsukuri.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notakari.hashiri.files.*
import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.ExtensionList
import com.notakari.tsukuri.core.Installs
import com.notakari.tsukuri.core.ListedExtension
import com.notakari.tsukuri.core.PrefsStore
import com.notakari.tsukuri.core.Standing
import com.notakari.tsukuri.core.Trash
import com.notakari.tsukuri.system.Background
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// An extension list from the web, what is picked in it and what is being downloaded. It lives as long as the window, so other screens can be open meanwhile.
class ExtensionShop(private val app: AppState) {
    class Run(val total: Int, val done: Int = 0, val failed: Int = 0)

    var shown by mutableStateOf(false)
    var url by mutableStateOf(PrefsStore.now.extensionList)
    var list by mutableStateOf<ExtensionList?>(null)
        private set
    var reading by mutableStateOf(false)
        private set
    var said by mutableStateOf<String?>(null)
        private set
    var problem by mutableStateOf<String?>(null)
        private set
    var run by mutableStateOf<Run?>(null)
        private set

    var find by mutableStateOf("")
    var language by mutableStateOf<String?>(null)
    var standing by mutableStateOf<Standing?>(null)
    var adult by mutableStateOf(true)
    var picked by mutableStateOf(emptySet<String>())

    // Why some could not be downloaded, by package.
    var broken by mutableStateOf(emptyMap<String, String>())
        private set

    // Goes up when files came or went.
    var turn by mutableIntStateOf(0)
        private set
    private var own by mutableStateOf(emptyMap<String, Installs.Own>())
    private var job: Job? = null

    private val matching by derivedStateOf { list?.matching(find, language, adult).orEmpty() }
    val counts: Map<Standing, Int> by derivedStateOf { matching.groupingBy(::standingOf).eachCount() }
    val items: List<ListedExtension> by derivedStateOf { matching.filter { standing == null || standingOf(it) == standing } }

    // What the buttons act on: what is picked, or else everything that is shown.
    val toGet: List<ListedExtension> by derivedStateOf { chosen().filter { standingOf(it) != Standing.Here } }
    val toRemove: List<ListedExtension> by derivedStateOf { if (picked.isEmpty()) emptyList() else chosen().filter { it.packageName in own } }

    val busy: Boolean get() = reading || run != null

    fun standingOf(item: ListedExtension): Standing = Installs.standing(item, own[item.packageName])

    fun versionOf(item: ListedExtension): String? = own[item.packageName]?.version

    private fun chosen() = if (picked.isEmpty()) items else list?.items.orEmpty().filter { it.packageName in picked }

    fun pick(item: ListedExtension) {
        picked = if (item.packageName in picked) picked - item.packageName else picked + item.packageName
    }

    fun read(address: String = url) {
        shown = true
        url = address.trim()
        if (busy) return
        reading = true
        clear()
        app.scope.launch {
            runCatching { withContext(Background) { Engine.transport().use { ExtensionList.read(it, url) }.let { it to Installs.own(it.items) } } }
                .onSuccess { (found, here) ->
                    list = found
                    own = here
                    picked = emptySet()
                    broken = emptyMap()
                    language = language?.takeIf { l -> found.languages.any { it.first == l } }
                    standing = null
                    PrefsStore.update { it.copy(extensionList = url) }
                }
                .onFailure { problem = it.message ?: "That did not work" }
            reading = false
        }
    }

    // Files can be moved or taken away outside of this list.
    suspend fun look() {
        val items = list?.items ?: return
        if (run == null) own = withContext(Background) { Installs.own(items) }
    }

    fun open(item: ListedExtension) {
        own[item.packageName]?.let { app.open(it.file, listKey = list?.signer) }
    }

    // Downloads all of these and stays where it is. Nothing is opened, so nothing of them runs.
    fun get(items: List<ListedExtension>) {
        val from = list ?: return
        if (busy || items.isEmpty()) return
        clear()
        broken = broken - items.map { it.packageName }.toSet()
        run = Run(items.size)
        val before = own
        job = app.scope.launch {
            var trouble: Throwable? = null
            try {
                withContext(Background) {
                    Engine.transport().use { net -> Installs.getAll(net, items, from.signer, before) { item, result -> app.scope.launch { arrived(item, result) }.join() } }
                }
            } catch (stopped: CancellationException) {
                throw stopped
            } catch (error: Throwable) {
                trouble = error
            } finally {
                val end = run
                run = null
                turn++
                if (end != null) said = told(end)
                problem = trouble?.let { it.message ?: "That did not work" }
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    private fun arrived(item: ListedExtension, result: Result<File>) {
        val now = run ?: return
        result.onSuccess { file ->
            val old = own[item.packageName]?.file
            own = own + (item.packageName to Installs.Own(file, item.version))
            picked = picked - item.packageName
            run = Run(now.total, now.done + 1, now.failed)
            if (old != null && old != file && app.opened.value?.path?.absoluteFile == old.absoluteFile) app.open(file, app.screen)
        }.onFailure {
            broken = broken + (item.packageName to (it.message ?: "Could not be downloaded"))
            run = Run(now.total, now.done, now.failed + 1)
        }
    }

    private fun told(end: Run): String {
        val left = end.total - end.done - end.failed
        return listOfNotNull(
            if (end.done == 1) "1 is installed" else "${if (end.done == 0) "None" else end.done} are installed",
            "${end.failed} failed".takeIf { end.failed > 0 },
            "$left not asked for".takeIf { left > 0 },
        ).joinToString(", ") + when (end.done) {
            0 -> ""
            1 -> ". It is under Your files."
            else -> ". They are under Your files."
        }
    }

    fun remove(items: List<ListedExtension>) {
        if (busy) return
        clear()
        val open = app.opened.value?.path?.absoluteFile
        val files = items.mapNotNull { own[it.packageName]?.file }
        val gone = files.filter { it.absoluteFile != open }
        app.scope.launch {
            val stuck = withContext(Background) { if (Trash.available()) gone.filterNot { runCatching { Trash.move(it) }.getOrDefault(false) } else gone }
            val paths = (gone - stuck.toSet()).map { it.absolutePath }.toSet()
            PrefsStore.update { p -> p.copy(recent = p.recent.filter { it !in paths }) }
            own = own.filterValues { it.file.absolutePath !in paths }
            picked = emptySet()
            turn++
            said = "${paths.size} moved to the ${Trash.name}" + if (gone.size < files.size) ". ${open?.name} is open, so it stayed" else ""
            if (stuck.isNotEmpty()) problem = "${stuck.size} could not be moved to the ${Trash.name}"
        }
    }

    private fun clear() {
        said = null
        problem = null
    }
}
