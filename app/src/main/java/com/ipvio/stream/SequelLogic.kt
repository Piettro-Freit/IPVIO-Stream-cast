package com.ipvio.stream

/** Cast queue for movies: which titles follow a movie (pure logic, JVM tests in `SequelLogicTest`). */
object SequelLogic {
    /** A movie of a TMDB collection; [date] = release date "yyyy-mm-dd", empty = not released yet. */
    data class Part(val tmdbId: Int, val date: String, val title: String, val original: String?)

    /** The released parts after [currentId] in release order; empty when [currentId] is not in the collection. */
    fun after(parts: List<Part>, currentId: Int): List<Part> {
        val sorted = parts.filter { it.date.isNotBlank() }.sortedBy { it.date }
        val i = sorted.indexOfFirst { it.tmdbId == currentId }
        return if (i < 0) emptyList() else sorted.drop(i + 1)
    }

    private val roman = listOf("ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")
    private val numbered = Regex("^(.+?)\\s+(\\d{1,2}|ii|iii|iv|v|vi|vii|viii|ix|x)(?:\\s*[:\\-–].*)?$", RegexOption.IGNORE_CASE)

    /** Without TMDB: the titles "Name 3", "Name III" … that follow [title]; a title without a number is part 1. */
    fun numberedNext(title: String, max: Int = 8): List<List<String>> {
        val t = title.trim()
        val m = numbered.find(t)
        val base = (m?.groupValues?.get(1) ?: t).trim()
        val raw = m?.groupValues?.get(2)?.lowercase()
        val n = if (raw == null) 1 else raw.toIntOrNull() ?: (roman.indexOf(raw) + 2)
        return (n + 1..n + max).map { k ->
            listOfNotNull("$base $k", roman.getOrNull(k - 2)?.let { "$base $it" })
        }
    }
}
