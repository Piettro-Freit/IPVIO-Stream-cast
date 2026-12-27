package com.ipvio.stream

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cast: the queue sent to the TV is remembered on the phone. When the app is open again, it is compared with what the TV
 * plays now: the episodes in between are marked as seen and "Continue watching" moves to the current one.
 */
object CastSync {
    /** [itemId] = the series for an episode, the movie itself for a movie (season and [num] are 0 then). */
    class Ep(val key: String, val itemId: String, val season: Int, val num: Int, val title: String)

    /** Used as length of an episode the TV played while the app was closed (its real length is unknown). */
    private const val UNKNOWN_LENGTH_MS = 3_600_000L

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("ipvio_castq", Context.MODE_PRIVATE)

    fun clear(c: Context) { prefs(c).edit().clear().apply() }

    fun remember(c: Context, session: String, eps: List<Ep>) {
        if (eps.any { PrivateCats.isPrivateId(it.itemId) }) { clear(c); return }
        val a = JSONArray()
        eps.forEach { a.put(JSONObject().put("k", it.key).put("i", it.itemId).put("s", it.season).put("e", it.num).put("t", it.title)) }
        prefs(c).edit().clear().putString("session", session).putInt("profile", Profiles.active).putString("eps", a.toString()).apply()
    }

    /** The queue as sent to the TV, the started title first. */
    fun queue(c: Context): List<Ep> {
        val a = runCatching { JSONArray(prefs(c).getString("eps", "[]")) }.getOrNull() ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { Ep(it.getString("k"), it.getString("i"), it.getInt("s"), it.getInt("e"), it.getString("t")) }
    }

    fun update(c: Context, session: String, current: String?, finished: Boolean, posMs: Long, durMs: Long, durations: Map<String, Long>) {
        val p = prefs(c)
        // Only the queue of this very cast session, and only in the profile that started it
        if (p.getString("session", null) != session || p.getInt("profile", -1) != Profiles.active) return
        val eps = queue(c)
        val seen = CastSyncLogic.seenCount(eps.map { it.key }, current, finished)
        val marked = p.getInt("marked", 0)
        WatchStore.init(c)
        History.init(c)
        for (i in marked until seen) {
            val e = eps[i]
            val d = durations[e.key] ?: UNKNOWN_LENGTH_MS
            EpProgress.put(c, e.itemId, e.season, e.num, d, d)
            // A finished movie leaves "Continue watching"
            if (e.season == 0 && e.num == 0) WatchStore.save(c, Entry(e.itemId, e.title, e.key, d, d, System.currentTimeMillis()))
        }
        if (seen > marked) p.edit().putInt("marked", seen).apply()
        val now = eps.firstOrNull { it.key == current }
        if (now != null && !finished && posMs > 0) {
            if (durMs > 0) EpProgress.put(c, now.itemId, now.season, now.num, posMs, durMs)
            WatchStore.save(c, Entry(now.itemId, now.title, now.key, posMs, durMs, System.currentTimeMillis(), now.season, now.num))
        }
        if (finished) {
            eps.lastOrNull()?.takeIf { it.season > 0 || it.num > 0 }?.let { l ->
                val d = durations[l.key] ?: UNKNOWN_LENGTH_MS
                WatchStore.save(c, Entry(l.itemId, l.title, l.key, d, d, System.currentTimeMillis(), l.season, l.num))
            }
            clear(c)
        }
    }
}
