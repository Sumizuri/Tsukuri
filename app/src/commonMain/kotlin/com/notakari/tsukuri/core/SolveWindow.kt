package com.notakari.tsukuri.core

import com.notakari.hashiri.browser.ChallengeSolver
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow

// A site a person has to pass a bot check on. The app shows it over every screen until the person says it is done.
object SolveWindow : ChallengeSolver {
    class Asked(val url: String) {
        internal val done = CompletableDeferred<Unit>()

        fun close() {
            done.complete(Unit)
        }
    }

    val asked = MutableStateFlow<Asked?>(null)

    override suspend fun solve(url: String) {
        val mine = Asked(url)
        asked.value?.close()
        asked.value = mine
        try {
            mine.done.await()
        } finally {
            asked.compareAndSet(mine, null)
        }
    }
}
