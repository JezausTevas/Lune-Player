/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.DeviceInfo
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * While the app shows another Lune player's page ("Other players"), a media session that stands for
 * that player, as Google Cast does for a cast device: it declares *remote* playback with its own
 * volume, so Android sends the volume buttons to it even with the app minimized or the screen
 * locked (and shows its volume slider for it). Volume and play/pause go to the other player's
 * web API; its state comes back through the same long poll the web UI uses.
 */
@OptIn(UnstableApi::class)
class RemoteControl(private val context: Context, http: OkHttpClient, private val scope: CoroutineScope) {

    // Long polls are held up to 25 s by the other player.
    private val http = http.newBuilder().readTimeout(40, TimeUnit.SECONDS).build()
    private val main = Handler(Looper.getMainLooper())

    private var baseUrl: String? = null
    private var player: Proxy? = null
    private var poll: Job? = null

    /** The stand-in session, for the notification's media style (Android 13+ draws controls from it). */
    var session: MediaSession? = null
        private set

    /** What the other player is doing, for the notification. Null when not controlling one. */
    data class Now(
        val deviceName: String,
        val title: String?,
        val artist: String?,
        val thumbnail: String?,
        val playing: Boolean,
    )

    @Volatile var now: Now? = null
        private set

    /** Fired (main thread) when [now] changes, and when controlling starts or stops. */
    var onChanged: (() -> Unit)? = null

    /** What the player at the address is called until its own state says (Other players' name). */
    private var fallbackName = ""

    /** Controlling the player at [url] (`http://host:port/`), known as [name]. Main thread. */
    fun start(url: String, name: String?) {
        if (url == baseUrl) return
        stop()
        baseUrl = url
        fallbackName = name ?: url.removePrefix("http://").removeSuffix("/")
        val p = Proxy(url)
        player = p
        session = MediaSession.Builder(context, p).setId("remote:$url").build()
        now = Now(fallbackName, null, null, null, false)
        poll = scope.launch(Dispatchers.IO) { follow(url, p) }
        Log.i(TAG, "volume buttons now control $url")
        onChanged?.invoke()
    }

    /** Back to this device. Main thread. */
    fun stop() {
        if (baseUrl == null) return
        Log.i(TAG, "volume buttons back to this device")
        poll?.cancel()
        poll = null
        session?.release()
        session = null
        player?.release()
        player = null
        baseUrl = null
        now = null
        onChanged?.invoke()
    }

    // The notification's buttons.
    fun toggle() { player?.toggle() }
    fun next() { baseUrl?.let { post(it, "player/next") } }
    fun previous() { baseUrl?.let { post(it, "player/prev") } }

    /** The other player's state, as it changes. */
    private suspend fun follow(url: String, p: Proxy) {
        var version: Long? = null
        while (scope.isActive && baseUrl == url) {
            try {
                val req = Request.Builder().url(url + "api/state" + (version?.let { "?v=$it" } ?: "")).build()
                val s = http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                    JSONObject(r.body.string())
                }
                version = s.optLong("version")
                val c = s.optJSONObject("current")
                val settings = s.optJSONObject("settings")
                // Its own name as it announces it (renamed in its Settings), else as found.
                val name = settings?.optString("deviceName")?.ifBlank { null }
                    ?: settings?.optString("deviceNameDefault")?.ifBlank { null }
                    ?: fallbackName
                val title = c?.optString("title")?.ifEmpty { null }
                val artist = c?.optString("artists")?.ifEmpty { null }
                val thumbnail = c?.optString("thumbnail")?.ifEmpty { null }
                val playing = s.optBoolean("playing")
                main.post {
                    if (baseUrl != url) return@post
                    p.update(volume = s.optInt("volume", p.volumePercent), playing = playing, title = title, artist = artist, thumbnail = thumbnail)
                    val n = Now(name, title, artist, thumbnail, playing)
                    if (n != now) { now = n; onChanged?.invoke() }
                }
            } catch (_: IOException) {
                version = null
                delay(3000) // the other player restarting or out of reach: try again shortly
            }
        }
    }

    private fun post(url: String, path: String, body: JSONObject = JSONObject()) {
        scope.launch(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder().url(url + "api/" + path)
                    .post(body.toString().toRequestBody("application/json".toMediaType())).build()
                http.newCall(req).execute().close()
            }.onFailure { Log.w(TAG, "$path on $url failed: $it") }
        }
    }

    /** The other player, as far as Android's media system is concerned. */
    private inner class Proxy(private val url: String) : SimpleBasePlayer(Looper.getMainLooper()) {
        var volumePercent = 50
            private set
        private var playing = false
        private var title: String? = null
        private var artist: String? = null
        private var thumbnail: String? = null

        fun update(volume: Int, playing: Boolean, title: String?, artist: String?, thumbnail: String?) {
            volumePercent = volume.coerceIn(0, 100)
            this.playing = playing
            this.title = title
            this.artist = artist
            this.thumbnail = thumbnail
            invalidateState()
        }

        fun toggle() {
            post(url, if (playing) "player/pause" else "player/play")
            playing = !playing
            invalidateState()
        }

        override fun getState(): State {
            val meta = MediaMetadata.Builder().setTitle(title ?: "Lune").setArtist(artist)
            thumbnail?.let { meta.setArtworkUri(PlaybackController.thumb(it, 544).toUri()) }
            val item = MediaItemData.Builder("remote").setMediaMetadata(meta.build()).build()
            return State.Builder()
                .setAvailableCommands(
                    Player.Commands.Builder().addAll(
                        COMMAND_PLAY_PAUSE,
                        COMMAND_GET_CURRENT_MEDIA_ITEM,
                        COMMAND_GET_METADATA,
                        COMMAND_GET_DEVICE_VOLUME,
                        COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                        COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
                        COMMAND_SEEK_TO_NEXT,
                        COMMAND_SEEK_TO_PREVIOUS,
                    ).build()
                )
                // The track between two stand-ins: with a previous and a next item, Android's
                // skip buttons call the player (handleSeek) instead of doing nothing.
                .setPlaylist(listOf(MediaItemData.Builder("prev").build(), item, MediaItemData.Builder("next").build()))
                .setCurrentMediaItemIndex(1)
                .setPlaybackState(Player.STATE_READY)
                // The other player's real play state: the notification and Android's media controls
                // show it. (Android sends the volume buttons only to a session that plays, so while
                // the other player is paused they're this device's again.)
                .setPlayWhenReady(playing, Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE)
                // Remote playback, with its own volume in 5 % steps: one press of a button, one step.
                .setDeviceInfo(DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).setMaxVolume(STEPS).build())
                .setDeviceVolume((volumePercent + STEP_PERCENT / 2) / STEP_PERCENT)
                .build()
        }

        private fun setPercent(percent: Int): ListenableFuture<*> {
            volumePercent = percent.coerceIn(0, 100)
            post(url, "player/volume", JSONObject().put("value", volumePercent))
            return Futures.immediateVoidFuture()
        }

        override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int) = setPercent(deviceVolume * STEP_PERCENT)
        override fun handleIncreaseDeviceVolume(flags: Int) = setPercent(volumePercent + STEP_PERCENT)
        override fun handleDecreaseDeviceVolume(flags: Int) = setPercent(volumePercent - STEP_PERCENT)

        override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
            post(url, if (playWhenReady) "player/play" else "player/pause")
            playing = playWhenReady
            return Futures.immediateVoidFuture()
        }

        override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int): ListenableFuture<*> {
            when (seekCommand) {
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> post(url, "player/next")
                COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> post(url, "player/prev")
            }
            return Futures.immediateVoidFuture()
        }
    }

    companion object {
        private const val TAG = "RemoteControl"
        private const val STEP_PERCENT = 5
        private const val STEPS = 100 / STEP_PERCENT
    }
}
