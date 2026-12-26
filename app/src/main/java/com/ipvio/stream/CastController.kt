package com.ipvio.stream

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaQueueData
import com.google.android.gms.cast.MediaQueueItem
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import org.json.JSONObject

/**
 * Google Cast on phone and tablet. All calls on the main thread. Without Google Play services [available] stays false
 * and the app plays as before.
 */
object CastController {
    /** A following title of the queue; [key] is its address in the player. */
    class Next(val key: String, val url: String, val title: String, val season: Int, val num: Int)

    /** The receiver message is limited in size, so the queue is too. */
    const val MAX_NEXT = 29
    private const val KEY = "key"

    var available by mutableStateOf(false)
        private set
    var connected by mutableStateOf(false)
        private set
    var deviceName by mutableStateOf("")
        private set
    var playing by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** Counts titles that played to the end on the Chromecast. */
    var finished by mutableIntStateOf(0)
        private set
    /** Key (the player's address) of what is on the Chromecast; changes when the queue moves on. */
    var loadedKey by mutableStateOf<String?>(null)
        private set

    private var cast: CastContext? = null
    private var app: Context? = null
    private var resume: Pair<String, Long>? = null
    private var finishHandled = false
    private var loading = false
    private val durations = HashMap<String, Long>()

    private val client: RemoteMediaClient?
        get() = cast?.sessionManager?.currentCastSession?.remoteMediaClient

    /** Brings the phone up to date with what the TV played, also after the app was closed. */
    private fun sync() {
        val ctx = app ?: return
        val session = cast?.sessionManager?.currentCastSession ?: return
        val c = session.remoteMediaClient ?: return
        if (loading) return
        val st = c.mediaStatus ?: return
        val finished = st.playerState == MediaStatus.PLAYER_STATE_IDLE && st.idleReason == MediaStatus.IDLE_REASON_FINISHED && st.loadingItemId == 0
        val key = c.mediaInfo?.customData?.optString(KEY)?.takeIf { it.isNotEmpty() }
        runCatching {
            CastSync.update(ctx, session.sessionId ?: return, key, finished, c.approximateStreamPosition, c.streamDuration.coerceAtLeast(0L), durations)
        }
    }

    private val mediaCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val c = client ?: return
            playing = c.isPlaying
            sync()
            // Status of the previous title can still arrive while a new one is loading
            if (!loading) c.mediaStatus?.let { st ->
                val key = st.getQueueItemById(st.currentItemId)?.media?.customData?.optString(KEY)
                if (!key.isNullOrEmpty()) {
                    if (key != loadedKey) { loadedKey = key; finishHandled = false }
                    if (c.streamDuration > 0) durations[key] = c.streamDuration
                }
            }
            if (c.playerState == MediaStatus.PLAYER_STATE_IDLE) {
                if (c.idleReason == MediaStatus.IDLE_REASON_ERROR) error = "O Chromecast não conseguiu reproduzir este stream."
                if (c.idleReason == MediaStatus.IDLE_REASON_FINISHED && (c.mediaStatus?.loadingItemId ?: 0) == 0 && !finishHandled && loadedKey != null) { finishHandled = true; finished++ }
            }
        }
    }

    private val sessions = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {}
        override fun onSessionStarted(session: CastSession, sessionId: String) = attach(session)
        override fun onSessionStartFailed(session: CastSession, code: Int) = detach()
        override fun onSessionResuming(session: CastSession, sessionId: String) {}
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = attach(session)
        override fun onSessionResumeFailed(session: CastSession, code: Int) = detach()
        override fun onSessionSuspended(session: CastSession, reason: Int) {}
        override fun onSessionEnding(session: CastSession) {
            val key = loadedKey
            val at = session.remoteMediaClient?.approximateStreamPosition ?: 0L
            if (key != null && at > 0) resume = key to at
        }
        override fun onSessionEnded(session: CastSession, code: Int) = detach()
    }

    @Suppress("DEPRECATION")
    fun init(ctx: Context) {
        if (cast != null || !MobilePrefs.isMobile(ctx)) return
        app = ctx.applicationContext
        runCatching {
            val c = CastContext.getSharedInstance(ctx.applicationContext)
            c.sessionManager.addSessionManagerListener(sessions, CastSession::class.java)
            cast = c
            available = true
            c.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let { attach(it) }
        }
    }

    private fun attach(s: CastSession) {
        s.remoteMediaClient?.let { it.unregisterCallback(mediaCallback); it.registerCallback(mediaCallback) }
        deviceName = s.castDevice?.friendlyName ?: "Chromecast"
        error = null
        connected = true
        sync()
    }

    private fun detach() {
        connected = false
        playing = false
        loadedKey = null
        loading = false
        durations.clear()
        error = null
    }

    private fun info(key: String, title: String, target: CastUrlLogic.Target, live: Boolean): MediaInfo {
        val meta = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply { putString(MediaMetadata.KEY_TITLE, title) }
        return MediaInfo.Builder(target.url)
            .setStreamType(if (live) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(target.contentType)
            .setMetadata(meta)
            .setCustomData(JSONObject().put(KEY, key))
            .build()
    }

    /** [next] plays on the Chromecast by itself, also when the phone is off. */
    fun load(key: String, url: String, title: String, live: Boolean, startMs: Long, next: List<Next> = emptyList(), series: Pair<String, CastSync.Ep>? = null) {
        val c = client ?: return
        // The same title is already running (player screen opened again, or the queue moved on): leave it alone
        if (key == loadedKey && c.hasMediaSession() &&
            (c.playerState != MediaStatus.PLAYER_STATE_IDLE || (c.mediaStatus?.loadingItemId ?: 0) != 0)) return
        loadedKey = key
        finishHandled = false
        error = null
        val target = CastUrlLogic.target(url, live)
        if (target == null) {
            loading = false
            error = "Este formato não funciona no Chromecast. Assista no celular."
            c.stop()
            return
        }
        val items = ArrayList<MediaQueueItem>()
        items.add(MediaQueueItem.Builder(info(key, title, target, live)).setAutoplay(true).build())
        for (n in next.take(MAX_NEXT)) {
            // Stop at the first one the Chromecast cannot play, so no episode is skipped silently
            val t = CastUrlLogic.target(n.url, false) ?: break
            items.add(MediaQueueItem.Builder(info(n.key, n.title, t, false)).setAutoplay(true).setPreloadTime(20.0).build())
        }
        app?.let { ctx ->
            val session = cast?.sessionManager?.currentCastSession?.sessionId
            if (series == null || session == null) CastSync.clear(ctx)
            else CastSync.remember(ctx, session, series.first,
                listOf(series.second) + next.take(items.size - 1).map { CastSync.Ep(it.key, it.season, it.num, it.title) })
        }
        val start = if (live) 0L else startMs.coerceAtLeast(0L)
        val queue = MediaQueueData.Builder().setItems(items).setStartIndex(0)
        if (!live) queue.setStartTime(start)
        val request = MediaLoadRequestData.Builder().setQueueData(queue.build()).setAutoplay(true)
        if (!live) request.setCurrentTime(start)
        loading = true
        c.load(request.build()).setResultCallback { r ->
            if (loadedKey != key) return@setResultCallback
            loading = false
            if (!r.status.isSuccess) error = "Falha ao enviar para o Chromecast (código " + r.status.statusCode + ")."
        }
    }

    fun durationOf(key: String): Long = durations[key] ?: 0L

    /** Position to continue at on the phone after casting [key] ended; used once. */
    fun takeResume(key: String): Long? {
        val r = resume ?: return null
        resume = null
        return if (r.first == key) r.second else null
    }

    fun position(): Long = client?.approximateStreamPosition ?: 0L
    fun duration(): Long = client?.streamDuration?.coerceAtLeast(0L) ?: 0L
    fun toggle() { client?.togglePlayback() }

    fun seekBy(ms: Long) {
        val c = client ?: return
        val d = duration()
        var t = (c.approximateStreamPosition + ms).coerceAtLeast(0L)
        if (d > 0) t = t.coerceAtMost(d)
        c.seek(MediaSeekOptions.Builder().setPosition(t).build())
    }

    fun disconnect() { cast?.sessionManager?.endCurrentSession(true) }
}
