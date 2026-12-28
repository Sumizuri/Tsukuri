package com.notakari.tsukuri.ui.blocks

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.notakari.hashiri.nowMillis
import com.notakari.tsukuri.core.blocks.BlockSource

// The blocks as they were before each change, for undo and redo.
class BlockHistory {
    private val past = ArrayDeque<BlockSource>()
    private val ahead = ArrayDeque<BlockSource>()
    private var changedAt = 0L
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    // Typing makes many small changes, which count as one step.
    fun keep(now: BlockSource?) {
        val time = nowMillis()
        val typing = time - changedAt < 700
        changedAt = time
        if (typing && past.isNotEmpty()) return
        past.addLast(now ?: return)
        if (past.size > 100) past.removeFirst()
        ahead.clear()
        show()
    }

    fun undo(now: BlockSource?): BlockSource? = move(now, past, ahead)

    fun redo(now: BlockSource?): BlockSource? = move(now, ahead, past)

    private fun move(now: BlockSource?, from: ArrayDeque<BlockSource>, to: ArrayDeque<BlockSource>): BlockSource? {
        val next = from.removeLastOrNull() ?: return null
        now?.let(to::addLast)
        changedAt = 0
        show()
        return next
    }

    private fun show() {
        canUndo = past.isNotEmpty()
        canRedo = ahead.isNotEmpty()
    }
}
