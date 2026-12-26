package com.ipvio.stream

/**
 * Cast: which address and content type are sent to the Chromecast (pure logic, JVM tests in `CastUrlLogicTest`).
 *
 * The Chromecast default receiver fetches the stream itself and does not play raw MPEG-TS. Xtream servers offer the same
 * live channel as HLS, so ".ts" becomes ".m3u8" for Xtream addresses.
 */
object CastUrlLogic {
    const val HLS = "application/x-mpegURL"
    const val DASH = "application/dash+xml"

    class Target(val url: String, val contentType: String)

    /** `/live/user/pass/123.ts` or `/user/pass/123.ts` (Xtream Codes). */
    private val xtreamLive = Regex("^https?://[^/]+/(live/[^/]+/[^/]+/[^/]+|[^/]+/[^/]+/\\d+)\\.ts$", RegexOption.IGNORE_CASE)

    /** null = this address cannot be played by a Chromecast. */
    fun target(url: String, live: Boolean): Target? {
        if (!url.startsWith("http://", true) && !url.startsWith("https://", true)) return null
        val query = url.indexOf('?').let { if (it < 0) "" else url.substring(it) }
        val path = url.removeSuffix(query)
        return when (path.substringAfterLast('/').substringAfterLast('.', "").lowercase()) {
            "m3u8" -> Target(url, HLS)
            "mpd" -> Target(url, DASH)
            "mp4", "m4v", "mov" -> Target(url, "video/mp4")
            "webm" -> Target(url, "video/webm")
            "mkv" -> Target(url, "video/x-matroska")   // only some Chromecast models; a failure is shown
            "mp3" -> Target(url, "audio/mpeg")
            "ts" -> if (xtreamLive.matches(path)) Target(path.dropLast(3) + ".m3u8" + query, HLS) else null
            "avi", "wmv", "flv" -> null
            else -> Target(url, if (live) HLS else "video/mp4")
        }
    }
}
