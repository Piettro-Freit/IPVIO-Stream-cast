package com.ipvio.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CastUrlLogicTest {
    private fun url(u: String, live: Boolean = true) = CastUrlLogic.target(u, live)?.url

    @Test fun xtreamLiveTsBecomesHls() {
        assertEquals("http://h:8080/live/u/p/12.m3u8", url("http://h:8080/live/u/p/12.ts"))
        assertEquals("http://h/u/p/12.m3u8?a=1", url("http://h/u/p/12.ts?a=1"))
        assertEquals(CastUrlLogic.HLS, CastUrlLogic.target("http://h/live/u/p/12.ts", true)!!.contentType)
    }

    @Test fun otherTsAndLocalAddressesAreRefused() {
        assertNull(url("http://h/stream.ts"))
        assertNull(url("tap://live"))
        assertNull(url("content://media/1"))
        assertNull(url("http://h/movie/u/p/1.avi", false))
    }

    @Test fun contentTypes() {
        assertEquals("video/mp4", CastUrlLogic.target("https://h/movie/u/p/1.mp4", false)!!.contentType)
        assertEquals(CastUrlLogic.DASH, CastUrlLogic.target("https://h/a.mpd?t=x.ts", false)!!.contentType)
        assertEquals(CastUrlLogic.HLS, CastUrlLogic.target("http://h/play/abc", true)!!.contentType)
        assertEquals("video/mp4", CastUrlLogic.target("http://h.tv/play/abc", false)!!.contentType)
    }
}
