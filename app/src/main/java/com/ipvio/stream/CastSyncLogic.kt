package com.ipvio.stream

/** Cast: which episodes of the queue sent to the TV were watched (pure logic, JVM tests in `CastSyncLogicTest`). */
object CastSyncLogic {
    /**
     * [keys] = the queue as sent, the started episode first. [current] = the one the TV plays now (null = none),
     * [finished] = the TV played the queue to the end. Returns how many episodes from the start count as seen.
     */
    fun seenCount(keys: List<String>, current: String?, finished: Boolean): Int = when {
        finished -> keys.size
        current == null -> 0
        else -> keys.indexOf(current).coerceAtLeast(0)
    }
}
