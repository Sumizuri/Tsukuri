package com.notakari.tsukuri.system

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import platform.Foundation.NSCondition
import platform.Foundation.NSThread

// One thread with much more room than the usual ones, which only have half a megabyte on iPhone.
internal object DeepThread : CoroutineDispatcher() {
    private const val Room = 32uL * 1024uL * 1024uL
    private val waiting = ArrayDeque<Runnable>()
    private val door = NSCondition()
    private var running = false

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        door.lock()
        waiting.addLast(block)
        if (!running) {
            running = true
            NSThread { work() }.apply { stackSize = Room }.start()
        }
        door.signal()
        door.unlock()
    }

    private fun work() {
        while (true) {
            door.lock()
            while (waiting.isEmpty()) door.wait()
            val next = waiting.removeFirst()
            door.unlock()
            next.run()
        }
    }
}
