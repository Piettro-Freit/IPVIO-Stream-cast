package com.ipvio.stream

import org.junit.Assert.assertEquals
import org.junit.Test

class SequelLogicTest {
    private fun p(id: Int, date: String) = SequelLogic.Part(id, date, "t$id", null)

    @Test fun laterReleasedPartsInOrder() {
        val parts = listOf(p(3, "2003-11-05"), p(1, "1999-03-30"), p(9, ""), p(2, "2003-05-15"))
        assertEquals(listOf(2, 3), SequelLogic.after(parts, 1).map { it.tmdbId })
        assertEquals(emptyList<Int>(), SequelLogic.after(parts, 3).map { it.tmdbId })
        assertEquals(emptyList<Int>(), SequelLogic.after(parts, 77).map { it.tmdbId })
    }

    @Test fun numberedTitles() {
        assertEquals(listOf("Shrek 2", "Shrek ii"), SequelLogic.numberedNext("Shrek").first())
        assertEquals(listOf("Shrek 3", "Shrek iii"), SequelLogic.numberedNext("Shrek 2").first())
        assertEquals(listOf("Rocky 4", "Rocky iv"), SequelLogic.numberedNext("Rocky III").first())
        assertEquals(listOf("Dune 3", "Dune iii"), SequelLogic.numberedNext("Dune 2: Part Two").first())
    }
}
