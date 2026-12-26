package com.ipvio.stream

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Cast: the queue sent to the TV is remembered on the phone. When the app is open again, it is compared with what the TV
 * plays now: the episodes in between are marked as seen and "Continue watching" moves to the current one.
 */
object CastSync {
    class Ep(val key: String, val season: Int, val num: Int, val title: String)

    /** Used as length of an episode the TV played while the app was closed (its real length is unknown). */
    private const val UNKNOWN_LENGTH_MS = 3_600_000L

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences("ipvio_castq", Context.MODE_PRIVATE)

    fun clear(c: Context) { prefs(c).edit().clear().apply() }

    fun remember(c: Context, session: String, seriesId: String, eps: List<Ep>) {
        if (PrivateCats.isPrivateId(seriesId)) { clear(c); return }
        val a = JSONArray()
        eps.forEach { a.put(JSONObject().put("k", it.key).put("s", it.season).put("e", it.num).put("t", it.title)) }
        prefs(c).edit().clear().putString("session", session).putInt("profile", Profiles.active)
            .putString("series", seriesId).putString("eps", a.toString()).apply()
    }

    fun update(c: Context, session: String, current: String?, finished: Boolean, posMs: Long, durMs: Long, durations: Map<String, Long>) {
        val p = prefs(c)
        // Only the queue of this very cast session, and only in the profile that started it
        if (p.getString("session", null) != session || p.getInt("profile", -1) != Profiles.active) return
        val series = p.getString("series", null) ?: return
        val a = runCatching { JSONArray(p.getString("eps", "[]")) }.getOrNull() ?: return
        val eps = (0 until a.length()).map { a.getJSONObject(it) }.map { Ep(it.getString("k"), it.getInt("s"), it.getInt("e"), it.getString("t")) }
        val seen = CastSyncLogic.seenCount(eps.map { it.key }, current, finished)
        val marked = p.getInt("marked", 0)
        for (i in marked until seen) {
            val d = durations[eps[i].key] ?: UNKNOWN_LENGTH_MS
            EpProgress.put(c, series, eps[i].season, eps[i].num, d, d)
        }
        if (seen > marked) p.edit().putInt("marked", seen).apply()
        WatchStore.init(c)
        History.init(c)
        val now = eps.firstOrNull { it.key == current }
        if (now != null && !finished && posMs > 0) {
            if (durMs > 0) EpProgress.put(c, series, now.season, now.num, posMs, durMs)
            WatchStore.save(c, Entry(series, now.title, now.key, posMs, durMs, System.currentTimeMillis(), now.season, now.num))
        }
        if (finished) {
            eps.lastOrNull()?.let { l ->
                val d = durations[l.key] ?: UNKNOWN_LENGTH_MS
                WatchStore.save(c, Entry(series, l.title, l.key, d, d, System.currentTimeMillis(), l.season, l.num))
            }
            clear(c)
        }
    }
}
