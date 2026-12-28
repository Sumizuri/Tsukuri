package com.notakari.tsukuri.core.auto

import com.notakari.tsukuri.core.Engine
import com.notakari.tsukuri.core.blocks.BlockRunner
import com.notakari.tsukuri.core.blocks.BlockSource

// Starts a walk with the settings of the app: the network, the browser and the pages kept between runs.
object Auto {
    suspend fun walk(address: String, runner: BlockRunner = BlockRunner(null, null), say: (WalkNote) -> Unit = {}): SiteReport = with(runner) { web, judge -> SiteWalk(web, runner, judge, say).run(address) }

    suspend fun judge(source: BlockSource, word: String, runner: BlockRunner = BlockRunner(null, null)): Judge.Verdict = with(runner) { _, judge -> judge.judge(source, word) }

    suspend fun repair(source: BlockSource, known: Remembered?, runner: BlockRunner = BlockRunner(null, null), say: (WalkNote) -> Unit = {}): RepairReport = with(runner) { web, judge ->
        // While the site is read again only what is being looked at is told, since the repair tells how it ended.
        val quiet = { note: WalkNote -> if (note.state == WalkNote.State.Looking) say(note) }
        Repair(web, judge, { address -> SiteWalk(web, runner, judge, quiet).run(address) }, say).run(source, known)
    }

    // Lends out a loader and a judge that share the pages already loaded, and closes the network after.
    suspend fun <T> with(runner: BlockRunner, work: suspend (SiteWeb, Judge) -> T): T {
        val transport = Engine.transport()
        try {
            val options = Engine.options(transport)
            val web = SiteWeb(transport, options.rules, options.browser, seen = { page -> if (page.asked.isNotEmpty() && !page.posted) runner.seed(page.asked, page.status, page.text, page.browser) })
            return work(web, Judge(runner, transport, options.rules.userAgent))
        } finally {
            transport.close()
        }
    }
}
