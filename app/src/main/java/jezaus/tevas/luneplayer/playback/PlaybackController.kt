/*
 * Lune Player — remote music player for Android TV.
 * Queue/autoplay behaviour follows Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import android.content.Context
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import androidx.core.content.ContextCompat
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import jezaus.tevas.luneplayer.innertube.InnerTube
import jezaus.tevas.luneplayer.innertube.SongItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Owns the queue on top of ExoPlayer's playlist and turns remote commands into player calls.
 * Every method must run on the main thread (the player's application looper).
 */
@OptIn(UnstableApi::class)
class PlaybackController(
    context: Context,
    val player: ExoPlayer,
    private val innerTube: InnerTube,
    private val resolver: StreamResolver,
    private val scope: CoroutineScope,
) : Player.Listener {

    val hub = StateHub()

    private val app = context.applicationContext
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())

    /** Keep the queue going with radio when it runs out (Limusic's autoplay). */
    var autoplay = true
        private set

    /** Where more radio comes from: the seed's radio playlist and its paging token. */
    private data class Radio(val videoId: String?, val playlistId: String?, val continuation: String?)

    private var radio: Radio? = null
    private var radioLoading = false

    /** Bumped whenever the queue is replaced, so a late radio fetch for an old queue is dropped. */
    private var generation = 0

    private var lastError: String? = null
    private val retried = HashSet<String>()
    private var lastVolume = -1

    /** Fired on every published change (the TV screen and the notification listen). */
    var onChanged: (() -> Unit)? = null

    /** The sign-in status for the web UI (never tokens). */
    var account: (() -> JSONObject)? = null

    /** The TV's settings (AppSettings), sent along so every page applies a change at once. */
    var settings: (() -> JSONObject)? = null

    /** The sound effects (AudioFx), with what the audio output can take. */
    var audio: (() -> JSONObject)? = null

    /** The app's own updates (Updater): this version, a newer one, download progress. */
    var update: (() -> JSONObject)? = null

    /**
     * While it upmixes, the volume is the app's own, applied after the matrix (AudioFx.upmixVolume):
     * the system's media volume doesn't reach a multichannel output (see [setVolume]).
     */
    var audioFx: AudioFx? = null

    /** Where skip segments come from (null: nothing is skipped). */
    var sponsorBlock: SponsorBlock? = null

    /** The SponsorBlock categories to skip now (AppSettings), read at every check. */
    var skipCategories: () -> Set<String> = { emptySet() }

    // The account's ratings (LIKE / DISLIKE / INDIFFERENT) of songs played or rated here, so the
    // current song's like button shows its real state. Asked once per song while signed in.
    private val ratings = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val ratingAsked = java.util.Collections.newSetFromMap(java.util.concurrent.ConcurrentHashMap<String, Boolean>())

    /** A rating just set (from any device): shown at once, without asking YouTube again. */
    fun rated(videoId: String, rating: String) {
        ratings[videoId] = rating
        ratingAsked += videoId
        main.post { publish() }
    }

    /**
     * The current song's rating: one set here, else YouTube's (asked once), else what the row it
     * was queued from said (playlist and library rows carry their `likeStatus`).
     */
    private fun ratingOf(song: SongItem): String? {
        val videoId = song.videoId
        // Signed out (or another account now): what was known belongs to whoever was signed in.
        if (!innerTube.hasWebSession) {
            ratings.clear(); ratingAsked.clear()
            return null
        }
        ratings[videoId]?.let { return it }
        // The row said: as fresh as the page it came from, and YouTube's answer below isn't always given.
        song.likeStatus?.let { return it }
        if (ratingAsked.add(videoId)) {
            scope.launch(Dispatchers.IO) {
                val r = runCatching { innerTube.likeStatus(videoId) }.getOrNull() ?: return@launch
                ratings[videoId] = r
                withContext(Dispatchers.Main) { if (currentSong()?.videoId == videoId) publish() }
            }
        }
        return null
    }

    /**
     * The upmix changed the number of channels: the audio output is set up again, which happens
     * when the player prepares. Picks up where it was, a short gap. Also after playback stopped on
     * an error (an output that wouldn't open): the new layout gets its try.
     */
    fun reconfigureAudio() {
        if (player.mediaItemCount == 0) return
        if (player.playbackState == Player.STATE_IDLE && player.playerError == null) return
        Log.i(TAG, "audio output set up again for ${audioFx?.upmix?.layout ?: "stereo"}")
        lastError = null
        val index = player.currentMediaItemIndex
        val at = player.currentPosition
        val play = player.playWhenReady
        player.stop()
        player.prepare()
        player.seekTo(index, at)
        player.playWhenReady = play
    }

    private var ticks = 0

    private val tick = object : Runnable {
        override fun run() {
            hub.updateAnchor(position(), player.isPlaying, duration(), player.playbackParameters.speed)
            if (volumePercent() != lastVolume) publish()
            // Where we are in the song, now and then, for resuming after a restart.
            if (player.isPlaying && ++ticks % 10 == 0) savePosition()
            main.postDelayed(this, 1000)
        }
    }

    fun release() {
        main.removeCallbacks(skipper)
        main.removeCallbacks(saveSoon)
        saveNow()
        main.removeCallbacks(tick)
        runCatching { app.unregisterReceiver(volumeReceiver) }
        player.removeListener(this)
    }

    // --- resume where the user left off -----------------------------------------------------------
    // The queue, the song in it, where in that song, shuffle/repeat/autoplay and where the radio
    // carries on, saved as they change. On the next start they come back paused at that spot: the
    // first Play continues the song (nothing is fetched until then).

    private val resume = context.getSharedPreferences("resume", Context.MODE_PRIVATE)
    private val saveSoon = Runnable { saveNow() }

    /**
     * The restored spot (queue index, position) until playback starts: a player that hasn't been
     * prepared reports position 0, which would otherwise be shown, and saved over the real one.
     */
    private var pendingResume: Pair<Int, Long>? = null

    /** Where in the current song we are (the restored spot while it hasn't started yet). */
    private fun position(): Long {
        val p = pendingResume
        if (p != null && player.playbackState == Player.STATE_IDLE && player.currentMediaItemIndex == p.first) return p.second
        return player.currentPosition
    }

    // After every property it uses: Kotlin initializes in the order written.
    init {
        player.addListener(this)
        restore()
        // Sent by the system for every stream's volume change (not a public constant, but long-lived).
        // Posted: the receiver is declared further down, so it doesn't exist yet during init.
        main.post {
            ContextCompat.registerReceiver(app, volumeReceiver, IntentFilter(VOLUME_CHANGED_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED)
        }
        main.post(tick)
        publish()
    }

    private fun saveNow() {
        val n = player.mediaItemCount
        if (n == 0) {
            resume.edit().clear().apply()
            return
        }
        val cur = player.currentMediaItemIndex.coerceIn(0, n - 1)
        // A radio queue can run long: keep a window around the current song.
        val from = (cur - MAX_SAVED_BEHIND).coerceAtLeast(0)
        val to = (cur + MAX_SAVED_AHEAD).coerceAtMost(n)
        val songs = JSONArray((from until to).map { songOf(player.getMediaItemAt(it)).toJson() })
        val r = radio
        resume.edit()
            .putString(KEY_QUEUE, songs.toString())
            .putInt(KEY_INDEX, cur - from)
            .putLong(KEY_POSITION, position().coerceAtLeast(0))
            .putBoolean(KEY_SHUFFLE, player.shuffleModeEnabled)
            .putInt(KEY_REPEAT, player.repeatMode)
            .putBoolean(KEY_AUTOPLAY, autoplay)
            .putString(KEY_RADIO, r?.let {
                JSONObject().put("videoId", it.videoId).put("playlistId", it.playlistId).put("continuation", it.continuation).toString()
            })
            .putInt(KEY_FROM, from)
            .apply()
    }

    private fun savePosition() {
        if (player.mediaItemCount == 0) return
        val from = resume.getInt(KEY_FROM, 0)
        resume.edit()
            .putInt(KEY_INDEX, (player.currentMediaItemIndex - from).coerceAtLeast(0))
            .putLong(KEY_POSITION, position().coerceAtLeast(0))
            .apply()
    }

    private fun restore() {
        val raw = resume.getString(KEY_QUEUE, null) ?: return
        val songs = runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { SongItem.fromJson(arr.getJSONObject(it)) }
        }.getOrElse {
            Log.w(TAG, "couldn't read the saved queue: $it")
            return
        }
        if (songs.isEmpty()) return
        // Read through getAll() as whatever number is stored. On the TVZone box (Android 11) the
        // earlier getLong(...).coerceAtLeast(0) returned 0 although a Long was stored, losing every
        // resume point; the cause wasn't pinned down, and this form reads it correctly there.
        val saved = resume.all
        val index = ((saved[KEY_INDEX] as? Number)?.toInt() ?: 0).coerceIn(0, songs.size - 1)
        val position = ((saved[KEY_POSITION] as? Number)?.toLong() ?: 0L).coerceAtLeast(0L)
        autoplay = resume.getBoolean(KEY_AUTOPLAY, true)
        radio = resume.getString(KEY_RADIO, null)?.let { s ->
            runCatching {
                val o = JSONObject(s)
                Radio(o.optString("videoId").ifEmpty { null }, o.optString("playlistId").ifEmpty { null }, o.optString("continuation").ifEmpty { null })
            }.getOrNull()
        }
        player.shuffleModeEnabled = resume.getBoolean(KEY_SHUFFLE, false)
        player.repeatMode = resume.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF)
        // Paused, and not prepared: no stream is resolved until the first Play.
        player.playWhenReady = false
        player.setMediaItems(songs.map(::toMediaItem), index, position)
        pendingResume = index to position
        hub.updateAnchor(position, false, songs[index].duration?.let(::parseDuration) ?: 0L)
        Log.i(TAG, "resumed: ${songs.size} songs, at \"${songs[index].title}\" ${position / 1000}s")
    }

    // --- MediaItem <-> SongItem ---------------------------------------------------------------

    private fun toMediaItem(song: SongItem): MediaItem {
        val extras = Bundle().apply { putString(EXTRA_SONG, song.toJson().toString()) }
        val meta = MediaMetadata.Builder()
            .setTitle(song.title)
            .setArtist(song.artists)
            .setAlbumTitle(song.album)
            .setArtworkUri(song.thumbnail?.let { thumb(it, 544).toUri() })
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setExtras(extras)
            .build()
        return MediaItem.Builder()
            .setMediaId(song.videoId)
            .setUri("$SCHEME://${song.videoId}")
            .setMediaMetadata(meta)
            .build()
    }

    private fun songOf(item: MediaItem): SongItem {
        item.mediaMetadata.extras?.getString(EXTRA_SONG)?.let {
            return SongItem.fromJson(JSONObject(it))
        }
        return SongItem(item.mediaId, item.mediaMetadata.title?.toString() ?: item.mediaId)
    }

    private fun queueSongs(): List<SongItem> = (0 until player.mediaItemCount).map { songOf(player.getMediaItemAt(it)) }

    // --- commands -----------------------------------------------------------------------------

    /** Replace the queue with [songs] and start at [startIndex]. */
    fun playQueue(songs: List<SongItem>, startIndex: Int, shuffle: Boolean = false, radioPlaylistId: String? = null) =
        playQueue(songs, startIndex, shuffle, radioPlaylistId?.let { Radio(null, it, null) })

    private fun playQueue(songs: List<SongItem>, startIndex: Int, shuffle: Boolean, radioSeed: Radio?) {
        if (songs.isEmpty()) return
        generation++
        pendingResume = null
        lastError = null
        retried.clear()
        radioLoading = false
        radio = radioSeed
        player.shuffleModeEnabled = shuffle
        val start = if (shuffle) songs.indices.random() else startIndex.coerceIn(0, songs.size - 1)
        player.setMediaItems(songs.map(::toMediaItem), start, 0L)
        player.prepare()
        player.play()
        publish()
        maybeExtend()
    }

    /** Play one song and fill the queue with its radio, like playing a song card in Limusic. */
    fun playSongWithRadio(song: SongItem) {
        playQueue(listOf(song.copy(autoplay = false)), 0, false, Radio(song.videoId, "RDAMVM${song.videoId}", null))
        fetchRadio(force = true)
    }

    /** Start a radio from a playlist id (artist radio `RDEM…`, album radio, ...). */
    fun playRadio(playlistId: String, seedVideoId: String? = null) {
        generation++
        val gen = generation
        radio = Radio(seedVideoId, playlistId, null)
        radioLoading = true
        publish()
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { innerTube.next(seedVideoId, playlistId) }
            }
            if (gen != generation) return@launch
            radioLoading = false
            result.onSuccess { next ->
                val seed = Radio(seedVideoId, next.automixPlaylistId ?: playlistId, next.continuation)
                if (next.items.isNotEmpty()) playQueue(next.items, 0, false, seed)
                else {
                    lastError = "Nothing to play in this radio"
                    publish()
                }
            }.onFailure {
                lastError = "Couldn't start radio: ${it.message}"
                publish()
            }
        }
    }

    fun enqueue(songs: List<SongItem>, playNext: Boolean) {
        if (songs.isEmpty()) return
        val items = songs.map { toMediaItem(it.copy(autoplay = false)) }
        if (player.mediaItemCount == 0) {
            playQueue(songs, 0)
            return
        }
        val at = if (playNext) player.currentMediaItemIndex + 1 else firstAutoplayIndexAfterCurrent()
        player.addMediaItems(at.coerceIn(0, player.mediaItemCount), items)
        if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) player.prepare()
        publish()
    }

    /** "Add to queue" goes after what people queued, before the autoplay tail (as in Limusic). */
    private fun firstAutoplayIndexAfterCurrent(): Int {
        val cur = player.currentMediaItemIndex
        for (i in cur + 1 until player.mediaItemCount) {
            if (songOf(player.getMediaItemAt(i)).autoplay) return i
        }
        return player.mediaItemCount
    }

    fun remove(index: Int) {
        if (index !in 0 until player.mediaItemCount) return
        player.removeMediaItem(index)
        publish()
    }

    fun move(from: Int, to: Int) {
        val n = player.mediaItemCount
        if (from !in 0 until n || to !in 0 until n || from == to) return
        player.moveMediaItem(from, to)
        publish()
    }

    fun jump(index: Int) {
        if (index !in 0 until player.mediaItemCount) return
        lastError = null
        player.seekTo(index, 0L)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
        publish()
    }

    fun clear() {
        generation++
        radio = null
        player.stop()
        player.clearMediaItems()
        publish()
    }

    /** Drop everything after the current track (keeps what's playing). */
    fun clearUpcoming() {
        val cur = player.currentMediaItemIndex
        if (cur + 1 < player.mediaItemCount) player.removeMediaItems(cur + 1, player.mediaItemCount)
        publish()
    }

    fun play() {
        if (player.playbackState == Player.STATE_IDLE) {
            // The first Play after a restart continues the song where it was left.
            pendingResume?.let { (index, pos) ->
                if (player.currentMediaItemIndex == index) player.seekTo(index, pos)
            }
            pendingResume = null
            player.prepare()
        }
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(player.currentMediaItemIndex, 0)
        player.play()
    }

    fun pause() = player.pause()

    fun toggle() = if (player.isPlaying || (player.playWhenReady && player.playbackState == Player.STATE_BUFFERING)) pause() else play()

    fun next() {
        if (player.hasNextMediaItem()) {
            lastError = null
            player.seekToNextMediaItem()
            play()
        }
        publish()
    }

    /**
     * Back a track, or (like every player's button) to the start of this one once it has played a
     * few seconds. [track]: always the previous track, as a swipe on the cover means.
     */
    fun previous(track: Boolean = false) {
        lastError = null
        if (track && player.hasPreviousMediaItem()) player.seekToPreviousMediaItem() else player.seekToPrevious()
        play()
        publish()
    }

    fun seekTo(ms: Long) {
        player.seekTo(ms.coerceAtLeast(0))
        publish()
    }

    fun setShuffle(on: Boolean) {
        player.shuffleModeEnabled = on
    }

    fun setRepeat(mode: String) {
        player.repeatMode = when (mode) {
            "all" -> Player.REPEAT_MODE_ALL
            "one" -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun setAutoplay(on: Boolean) {
        autoplay = on
        publish()
        maybeExtend()
    }

    /**
     * 0..100. Drives the TV's music stream volume; falls back to the player's gain when fixed.
     *
     * Upmixed, always the app's own gain after the matrix (AudioFx.upmixVolume), never the system's:
     * a multichannel stream goes to an output whose volume Android often holds at maximum (HDMI-ARC
     * and S/PDIF are "fixed volume" devices on TV boxes), so a change there snaps straight back,
     * and following it reset the upmix volume to 100 % after every change. The device's own volume
     * buttons reach this through the media session (SessionPlayer) and MainActivity instead.
     */
    fun setVolume(percent: Int) {
        val p = percent.coerceIn(0, 100)
        val fx = audioFx
        when {
            fx != null && fx.upmixing -> fx.setUpmixVolume(p)
            // No system volume to follow (the buttons usually go to the TV over HDMI-CEC).
            audioManager.isVolumeFixed -> player.volume = p / 100f
            else -> {
                val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, Math.round(p * max / 100f), 0)
            }
        }
        publish()
    }

    fun volumePercent(): Int {
        audioFx?.takeIf { it.upmixing }?.let { return it.upmixVolume }
        if (audioManager.isVolumeFixed) return Math.round(player.volume * 100)
        val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return Math.round(audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max)
    }

    /** The system's media volume changed: shown at once, not at the next tick. */
    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_MUSIC) != AudioManager.STREAM_MUSIC) return
            if (volumePercent() != lastVolume) publish()
        }
    }

    // --- SponsorBlock -------------------------------------------------------------------------

    private var segments: List<SponsorBlock.Segment> = emptyList()
    private var segmentsFor: String? = null

    /** The last skip, for the web UI's note: what was skipped and when. */
    private var skipped: JSONObject? = null

    /** Looks for segments to skip while they're known for the current song. */
    private val skipper = object : Runnable {
        override fun run() {
            skipIfInSegment()
            if (segments.isNotEmpty()) main.postDelayed(this, SKIP_CHECK_MS)
        }
    }

    /** Settings → Skipping changed: asked again for the current song (or no longer at all). */
    fun skipSettingsChanged() {
        segmentsFor = null
        loadSegments()
    }

    /** The current song's segments, fetched once per song (nothing is asked when skipping is off). */
    private fun loadSegments() {
        val id = player.currentMediaItem?.mediaId
        if (id == segmentsFor) return
        segmentsFor = id
        segments = emptyList()
        main.removeCallbacks(skipper)
        val sb = sponsorBlock ?: return
        if (id == null || skipCategories().isEmpty()) return
        scope.launch {
            val found = runCatching { withContext(Dispatchers.IO) { sb.segments(id) } }
                .onFailure { Log.w(TAG, "no SponsorBlock segments for $id: $it") }
                .getOrDefault(emptyList())
            if (segmentsFor != id || found.isEmpty()) return@launch
            segments = found
            main.removeCallbacks(skipper)
            main.post(skipper)
        }
    }

    /**
     * Playing inside a segment to skip: on to its end (or the next song, when it runs to the end).
     * Segments marked on a video of another length (a different cut of the song) are left alone.
     */
    private fun skipIfInSegment() {
        if (!player.isPlaying || player.currentMediaItem?.mediaId != segmentsFor) return
        val categories = skipCategories()
        val pos = player.currentPosition
        val dur = player.duration
        val seg = segments.firstOrNull { s ->
            s.category in categories && pos >= s.startMs && pos < s.endMs - SKIP_MIN_LEFT_MS &&
                (dur == C.TIME_UNSET || s.videoDurationMs <= 0 || kotlin.math.abs(s.videoDurationMs - dur) <= DURATION_SLACK_MS)
        } ?: return
        Log.i(TAG, "skipping ${seg.category} ${seg.startMs / 1000}–${seg.endMs / 1000} s of $segmentsFor")
        if (dur != C.TIME_UNSET && seg.endMs >= dur - SKIP_MIN_LEFT_MS) {
            if (player.hasNextMediaItem()) player.seekToNextMediaItem() else player.seekTo(dur)
        } else {
            player.seekTo(seg.endMs)
        }
        skipped = JSONObject()
            .put("text", "Skipped ${SponsorBlock.describe(seg.category)} (${(seg.endMs - seg.startMs + 500) / 1000} s)")
            .put("at", System.currentTimeMillis())
        publish()
    }

    // --- autoplay / radio ---------------------------------------------------------------------

    /** Fetch more radio when the queue is about to run out (Limusic's automix continuation). */
    private fun maybeExtend() {
        if (!autoplay || radioLoading || player.mediaItemCount == 0) return
        if (player.repeatMode != Player.REPEAT_MODE_OFF) return
        val remaining = upcomingInPlayOrder().size
        if (remaining <= 1) fetchRadio(force = false)
    }

    private fun fetchRadio(force: Boolean) {
        if (radioLoading) return
        if (!force && !autoplay) return
        val gen = generation
        val queue = queueSongs()
        val seed = radio ?: queue.lastOrNull()?.let { Radio(it.videoId, "RDAMVM${it.videoId}", null) } ?: return
        radioLoading = true
        publish()
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { innerTube.next(seed.videoId, seed.playlistId, seed.continuation) }
            }
            if (gen != generation) return@launch
            radioLoading = false
            result.onSuccess { next ->
                val have = queueSongs().map { it.videoId }.toHashSet()
                val fresh = next.items.filter { have.add(it.videoId) }.map { it.copy(autoplay = true) }
                radio = Radio(seed.videoId, next.automixPlaylistId ?: seed.playlistId, next.continuation)
                if (fresh.isNotEmpty()) {
                    player.addMediaItems(fresh.map(::toMediaItem))
                    if (player.playbackState == Player.STATE_ENDED) {
                        player.seekToNextMediaItem()
                        player.play()
                    }
                } else if (seed.continuation != null) {
                    // A spent continuation: restart from the last track's own radio next time.
                    radio = null
                }
            }.onFailure { Log.w(TAG, "radio fetch failed: $it") }
            publish()
        }
    }

    private fun upcomingInPlayOrder(): List<Int> {
        val tl = player.currentTimeline
        if (tl.isEmpty) return emptyList()
        val out = mutableListOf<Int>()
        var i = player.currentMediaItemIndex
        while (true) {
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET || out.size > tl.windowCount) break
            out.add(i)
        }
        return out
    }

    private fun previousInPlayOrder(): List<Int> {
        val tl = player.currentTimeline
        if (tl.isEmpty) return emptyList()
        val out = mutableListOf<Int>()
        var i = player.currentMediaItemIndex
        while (true) {
            i = tl.getPreviousWindowIndex(i, Player.REPEAT_MODE_OFF, player.shuffleModeEnabled)
            if (i == C.INDEX_UNSET || out.size > tl.windowCount) break
            out.add(0, i)
        }
        return out
    }

    // --- player events ------------------------------------------------------------------------

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAY_WHEN_READY_CHANGED,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_VOLUME_CHANGED,
                Player.EVENT_PLAYBACK_PARAMETERS_CHANGED,
            )
        ) publish()
        if (events.contains(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) Spectrum.speed = player.playbackParameters.speed
        if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_TIMELINE_CHANGED)) {
            maybeExtend()
            loadSegments()
        }
        // A song whose segments are known starts playing again: the checks go on.
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) && player.isPlaying && segments.isNotEmpty()) {
            main.removeCallbacks(skipper)
            main.post(skipper)
        }
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) lastError = null
    }

    override fun onPlayerError(error: PlaybackException) {
        val item = player.currentMediaItem
        val id = item?.mediaId
        val resolveError = generateSequence(error as Throwable?) { it.cause }.filterIsInstance<StreamResolveException>().firstOrNull()
        val http = generateSequence(error as Throwable?) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
        Log.w(TAG, "playback error on $id: ${error.errorCodeName}", error)

        // A URL that went stale (403/410) is re-resolved once, from where it stopped.
        if (id != null && http != null && (http.responseCode == 403 || http.responseCode == 410) && retried.add(id)) {
            resolver.invalidate(id)
            val pos = player.currentPosition
            player.prepare()
            player.seekTo(player.currentMediaItemIndex, pos)
            player.play()
            return
        }

        // The audio output couldn't be opened for the upmix's 5.1 / 7.1 (the device or what it's
        // connected to won't take that many channels): not this track's fault, and every track would
        // fail the same way. Step down a layout and carry on from here.
        if (fallBackFromUpmix(error)) return

        val title = item?.mediaMetadata?.title ?: "this track"
        lastError = resolveError?.message?.let { "$title: $it" } ?: "Couldn't play $title"
        if (resolveError?.affectsEveryTrack == true) {
            // An outage: skipping would walk the whole queue. Stop and let the user retry.
            publish()
            return
        }
        // YouTube refused this one track: skip it, as Limusic does.
        if (player.hasNextMediaItem()) {
            player.seekToNextMediaItem()
            player.prepare()
            player.play()
        }
        publish()
    }

    /**
     * An audio output error while upmixing: 7.1 falls back to 5.1, 5.1 to stereo; the track goes on
     * from where it was, with a note saying what happened. False when it's another kind of error.
     */
    private fun fallBackFromUpmix(error: PlaybackException): Boolean {
        val fx = audioFx ?: return false
        if (!fx.upmixing || error.errorCode !in AUDIO_OUTPUT_ERRORS) return false
        val from = fx.upmix.layout
        val to = if (fx.upmix.channelCount == 8) UpmixConfig.L51 else UpmixConfig.STEREO
        val why = generateSequence(error as Throwable?) { it.cause }.mapNotNull { it.message }.lastOrNull()
        Log.w(TAG, "audio output refused $from (${error.errorCodeName}: $why); falling back to $to", error)
        val index = player.currentMediaItemIndex
        val pos = player.currentPosition
        val play = player.playWhenReady
        // (Saved like a change made in Settings; its re-preparing is skipped, the player being idle.)
        fx.update(JSONObject().put("upmix", JSONObject().put("layout", to).put("preset", "")))
        lastError = "This device's audio output wouldn't play $from" +
            (why?.let { " ($it)" } ?: "") + ", so it's back to ${if (to == UpmixConfig.STEREO) "stereo" else to}."
        player.prepare()
        player.seekTo(index, pos)
        player.playWhenReady = play
        publish()
        return true
    }

    // --- state --------------------------------------------------------------------------------

    private fun duration(): Long = player.duration.takeIf { it != C.TIME_UNSET } ?: currentSong()?.duration?.let(::parseDuration) ?: 0L

    fun currentSong(): SongItem? = player.currentMediaItem?.let(::songOf)

    fun publish() {
        // Remember the queue shortly after any change (several changes in a row save once).
        main.removeCallbacks(saveSoon)
        main.postDelayed(saveSoon, 1500)
        val state = JSONObject()
        val playing = player.isPlaying
        val loading = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        state.put("playing", playing || loading)
        state.put("buffering", player.playbackState == Player.STATE_BUFFERING)
        state.put("ended", player.playbackState == Player.STATE_ENDED)
        state.put("shuffle", player.shuffleModeEnabled)
        state.put("repeat", when (player.repeatMode) {
            Player.REPEAT_MODE_ALL -> "all"
            Player.REPEAT_MODE_ONE -> "one"
            else -> "off"
        })
        state.put("autoplay", autoplay)
        state.put("radioLoading", radioLoading)
        lastVolume = volumePercent()
        state.put("volume", lastVolume)
        state.put("speed", player.playbackParameters.speed.toDouble())
        audio?.invoke()?.let { state.put("audio", it) }
        lastError?.let { state.put("error", it) }
        skipped?.let { state.put("skipped", it) }
        account?.invoke()?.let { state.put("account", it) }
        settings?.invoke()?.let { state.put("settings", it) }
        update?.invoke()?.let { state.put("update", it) }
        val cur = player.currentMediaItemIndex
        state.put("index", if (player.mediaItemCount == 0) -1 else cur)
        currentSong()?.let { song ->
            state.put("current", song.toJson())
            ratingOf(song)?.let { state.put("rating", it) }
        }
        val tl: Timeline = player.currentTimeline
        val order = if (tl.isEmpty) emptyList() else previousInPlayOrder() + listOf(cur) + upcomingInPlayOrder()
        state.put("queue", JSONArray(order.map { i ->
            songOf(player.getMediaItemAt(i)).toJson().put("index", i)
        }))
        hub.publish(state, position(), playing, duration(), player.playbackParameters.speed)
        onChanged?.invoke()
    }

    companion object {
        private const val TAG = "PlaybackController"
        const val SCHEME = "ytm"
        /** The audio output couldn't be set up or written to (AudioTrack / AudioSink). */
        private val AUDIO_OUTPUT_ERRORS = setOf(
            PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
            PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED,
        )
        private const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        private const val EXTRA_SONG = "lune.song"
        private const val SKIP_CHECK_MS = 200L
        /** Not worth a seek: less than this left of a segment (or of the song after it). */
        private const val SKIP_MIN_LEFT_MS = 1000L
        /** How far a segment's video may differ in length from what plays and still apply. */
        private const val DURATION_SLACK_MS = 3000L

        private const val KEY_QUEUE = "queue"
        private const val KEY_INDEX = "index"
        private const val KEY_FROM = "from"
        private const val KEY_POSITION = "position"
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_REPEAT = "repeat"
        private const val KEY_AUTOPLAY = "autoplay"
        private const val KEY_RADIO = "radio"
        private const val MAX_SAVED_BEHIND = 50
        private const val MAX_SAVED_AHEAD = 300

        fun parseDuration(s: String): Long? {
            val parts = s.split(':').map { it.trim().toLongOrNull() ?: return null }
            return parts.fold(0L) { acc, p -> acc * 60 + p } * 1000
        }

        /** Limusic's `thumb()`: ask Google's image server for a [px] square. */
        fun thumb(url: String, px: Int): String {
            val video = Regex("^https://i\\.ytimg\\.com/vi/([\\w-]{11})/").find(url)
            if (video != null && px >= 720) return "https://i.ytimg.com/vi/${video.groupValues[1]}/maxresdefault.jpg"
            val wh = Regex("=w\\d+-h\\d+")
            if (wh.containsMatchIn(url)) return url.replace(wh, "=w$px-h$px")
            val s = Regex("=s\\d+")
            if (s.containsMatchIn(url)) return url.replace(s, "=s$px")
            return url
        }
    }
}
