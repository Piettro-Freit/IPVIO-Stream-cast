package com.ipvio.stream

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient

/**
 * Google Cast on phone and tablet. All calls on the main thread. Without Google Play services [available] stays false
 * and the app plays as before.
 */
object CastController {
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
    /** Key (the player's address) of what is on the Chromecast. */
    var loadedKey: String? = null
        private set

    private var cast: CastContext? = null
    private var resume: Pair<String, Long>? = null
    private var finishHandled = false

    private val client: RemoteMediaClient?
        get() = cast?.sessionManager?.currentCastSession?.remoteMediaClient

    private val mediaCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val c = client ?: return
            playing = c.isPlaying
            if (c.playerState == MediaStatus.PLAYER_STATE_IDLE) {
                if (c.idleReason == MediaStatus.IDLE_REASON_ERROR) error = "O Chromecast não conseguiu reproduzir este stream."
                if (c.idleReason == MediaStatus.IDLE_REASON_FINISHED && !finishHandled && loadedKey != null) { finishHandled = true; finished++ }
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
    }

    private fun detach() {
        connected = false
        playing = false
        loadedKey = null
        error = null
    }

    fun load(key: String, url: String, title: String, live: Boolean, startMs: Long) {
        val c = client ?: return
        // The same title is already running (player screen opened again): leave it alone
        if (key == loadedKey && c.hasMediaSession() && c.playerState != MediaStatus.PLAYER_STATE_IDLE) return
        loadedKey = key
        finishHandled = false
        error = null
        val target = CastUrlLogic.target(url, live)
        if (target == null) {
            error = "Este formato não funciona no Chromecast. Assista no celular."
            c.stop()
            return
        }
        val meta = MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE).apply { putString(MediaMetadata.KEY_TITLE, title) }
        val info = MediaInfo.Builder(target.url)
            .setStreamType(if (live) MediaInfo.STREAM_TYPE_LIVE else MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(target.contentType)
            .setMetadata(meta)
            .build()
        val request = MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true)
        if (!live) request.setCurrentTime(startMs.coerceAtLeast(0L))
        c.load(request.build()).setResultCallback { r ->
            if (!r.status.isSuccess && loadedKey == key) error = "Falha ao enviar para o Chromecast (código " + r.status.statusCode + ")."
        }
    }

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
