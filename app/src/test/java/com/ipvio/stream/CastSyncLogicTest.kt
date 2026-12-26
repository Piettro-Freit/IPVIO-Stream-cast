package com.ipvio.stream

import org.junit.Assert.assertEquals
import org.junit.Test

class CastSyncLogicTest {
    private val q = listOf("e1", "e2", "e3")

    @Test fun episodesBeforeTheCurrentOneAreSeen() {
        assertEquals(0, CastSyncLogic.seenCount(q, "e1", false))
        assertEquals(2, CastSyncLogic.seenCount(q, "e3", false))
    }

    @Test fun finishedQueueIsAllSeen() = assertEquals(3, CastSyncLogic.seenCount(q, null, true))

    @Test fun unknownTitleMarksNothing() {
        assertEquals(0, CastSyncLogic.seenCount(q, "other", false))
        assertEquals(0, CastSyncLogic.seenCount(q, null, false))
    }
}
