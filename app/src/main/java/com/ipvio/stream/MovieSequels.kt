package com.ipvio.stream

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cast queue for movies: the sequels of [itemId] that are in the playlist, in release order, in the same language.
 * With a TMDB key the TMDB collection decides; without one (or without a collection) numbered titles ("Name 2").
 */
object MovieSequels {
    class Sequel(val itemId: String, val url: String, val title: String)

    suspend fun after(ctx: Context, itemId: String, tmdbId: Int): List<Sequel> = withContext(Dispatchers.Default) {
        val all = PlaylistStore.channels
        val item = DbMatch.byId(itemId) ?: all.firstOrNull { it.id == itemId } ?: return@withContext emptyList()
        if (item.kind != Kind.MOVIE || PrivateCats.isPrivate(item)) return@withContext emptyList()
        val find: (Ref) -> Item? = DbMatch.finder() ?: LibMatch.indexFor(all).let { idx -> { r: Ref -> idx.find(r) } }
        val out = ArrayList<Sequel>()
        val seen = hashSetOf(item.id)
        /** false = no version in the same language: the queue ends here instead of changing the language. */
        fun add(hit: Item): Boolean {
            if (PrivateCats.isPrivate(hit)) return false
            val versions = Sources.asVariants(Sources.withLanguages(hit, all)).filter { it.lang == item.lang }
            val v = if (versions.isEmpty()) {
                if (hit.lang != item.lang) return false
                Variant(hit.url, "", hit.quality, hit.lang)
            } else versions[QualityLogic.order(versions.map { it.quality }, PlaybackPrefs.cap(ctx)).first()]
            if (seen.add(hit.id)) out.add(Sequel(hit.id, v.url, hit.title))
            return true
        }
        val id = tmdbId.takeIf { it > 0 } ?: item.tmdb.takeIf { it > 0 } ?: MetaRepo.basic(ctx, item)?.tmdbId?.takeIf { it > 0 } ?: 0
        val parts = if (id > 0 && Config.TMDB_KEY.isNotEmpty()) SequelLogic.after(MetaRepo.collectionOf(id), id) else emptyList()
        if (parts.isNotEmpty()) {
            for (p in parts) {
                // A part that is missing in the playlist ends the queue: nothing is skipped silently
                val hit = find(Ref(p.tmdbId, false, p.title, p.original, p.date.take(4), null)) ?: break
                if (!add(hit)) break
            }
        } else {
            for (names in SequelLogic.numberedNext(item.title)) {
                val hit = names.firstNotNullOfOrNull { find(Ref(0, false, it, null, null, null)) } ?: break
                if (!add(hit)) break
            }
        }
        out
    }
}
