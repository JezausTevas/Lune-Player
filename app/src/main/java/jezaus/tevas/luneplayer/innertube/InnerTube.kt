/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * crates/innertube/clients.json, clients.rs, transport.rs, endpoints.rs, models/context.rs.
 */
package jezaus.tevas.luneplayer.innertube

import android.util.Log
import jezaus.tevas.luneplayer.auth.WebSession
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale

/** A YouTube client identity (Limusic `clients.json`). */
data class YouTubeClient(
    val clientName: String,
    val clientVersion: String,
    val clientId: String,
    val userAgent: String,
    val osName: String? = null,
    val osVersion: String? = null,
    val deviceMake: String? = null,
    val deviceModel: String? = null,
    val androidSdkVersion: String? = null,
    /** Stream URLs come back as `signatureCipher` + an `n` challenge (web/TV clients). */
    val ciphered: Boolean = false,
) {
    companion object {
        /** Metadata client: search/browse/next only come back in the music renderer shape as WEB_REMIX. */
        val WEB_REMIX = YouTubeClient(
            clientName = "WEB_REMIX",
            clientVersion = "1.20260213.01.00",
            clientId = "67",
            userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0",
            ciphered = true,
        )

        /** Second web identity (numeric id 75): ciphered URLs, needs the signature timestamp. */
        val TVHTML5_SIMPLY = YouTubeClient(
            clientName = "TVHTML5_SIMPLY",
            clientVersion = "1.0",
            clientId = "75",
            userAgent = "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/25.lts.30.1034943-gold (unlike Gecko), Unknown_TV_Unknown_0/Unknown (Unknown, Unknown)",
            ciphered = true,
        )

        /**
         * YouTube Studio's iOS app (numeric id 92), from yt-dlp's client table: direct URLs, no
         * cipher and no PoToken, H.264/AAC only. Serves whole streams for the music-only releases
         * VISIONOS calls "not available" (verified 2026-11-30, e.g. z7VB7ddVHXQ).
         */
        val IOS_PRODUCER = YouTubeClient(
            clientName = "IOS_PRODUCER",
            clientVersion = "0.147.945",
            clientId = "92",
            userAgent = "com.google.ios.youtubeproducer/0.147.945 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
            osName = "iPhone",
            osVersion = "18.3.2.22D82",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
        )

        /**
         * YouTube Music's iOS app (numeric id 26): the identity line-synced lyrics come back for
         * (Limusic's LYRICS_TIMED_CLIENT); web clients only ever get the plain text.
         */
        val IOS_MUSIC = YouTubeClient(
            clientName = "IOS_MUSIC",
            clientVersion = "7.01.05",
            clientId = "26",
            userAgent = "com.google.ios.youtubemusic/7.01.05 (iPhone16,2; U; CPU iOS 18_2 like Mac OS X;)",
            osName = "iOS",
            osVersion = "18.2.22C152",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
        )

        /** Direct-URL stream client: no cipher, no PoToken (Limusic's STREAM_FALLBACK_ORDER head). */
        val VISIONOS = YouTubeClient(
            clientName = "VISIONOS",
            clientVersion = "0.1",
            clientId = "101",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
            osName = "visionOS",
            osVersion = "1.3.21O771",
            deviceMake = "Apple",
            deviceModel = "RealityDevice14,1",
        )
    }
}

class InnerTubeException(message: String, val status: Int = 0) : IOException(message)

/**
 * InnerTube transport + endpoint facade. Signed in, YouTube Music requests carry the browser
 * session as in Limusic: its cookies plus a SAPISIDHASH authorization.
 * All calls are blocking: call them off the main thread.
 */
class InnerTube(private val http: OkHttpClient) {

    private val json = "application/json".toMediaType()

    /**
     * The browser sign-in's cookies. With a session, WEB_REMIX requests are made as the account
     * (personalised home with Speed dial, library, private playlists).
     */
    @Volatile var webSession: WebSession? = null

    /** Receives the session whenever Google rotates its cookies, to persist it. */
    @Volatile var onWebSessionUpdated: ((WebSession) -> Unit)? = null

    /** YouTube answered a signed-in request as signed out: the session is no longer valid. */
    @Volatile var onWebSessionRejected: (() -> Unit)? = null

    val hasWebSession: Boolean get() = webSession?.isValid == true

    @Volatile private var visitorData: String? = null
    private val gl: String
    private val hl: String

    init {
        val loc = Locale.getDefault()
        hl = loc.language.ifEmpty { "en" }
        gl = loc.country.takeIf { it.length == 2 } ?: "US"
    }

    // --- transport ----------------------------------------------------------------------------

    private fun context(client: YouTubeClient, session: WebSession?): JSONObject {
        val c = JSONObject()
            .put("clientName", client.clientName)
            .put("clientVersion", client.clientVersion)
            .put("gl", gl)
            .put("hl", hl)
        client.osName?.let { c.put("osName", it) }
        client.osVersion?.let { c.put("osVersion", it) }
        client.deviceMake?.let { c.put("deviceMake", it) }
        client.deviceModel?.let { c.put("deviceModel", it) }
        client.androidSdkVersion?.let { c.put("androidSdkVersion", it) }
        (session?.visitorData ?: visitorData())?.let { c.put("visitorData", it) }
        val user = JSONObject().put("lockedSafetyMode", false)
        session?.dataSyncId?.let { user.put("onBehalfOfUser", it) }
        return JSONObject()
            .put("client", c)
            .put("request", JSONObject().put("internalExperimentFlags", JSONArray()).put("useSsl", true))
            .put("user", user)
    }

    private fun acceptLanguage() = if (hl == "en") "en-US,en;q=0.9" else "$hl,en;q=0.5"

    /**
     * POST to `/youtubei/v1/<path>` with retries on transient network errors (3 attempts).
     * [signedIn]: send the account's session (only music.youtube.com's own client, WEB_REMIX).
     */
    fun post(path: String, client: YouTubeClient, body: JSONObject, signedIn: Boolean = true): JSONObject {
        val session = webSession?.takeIf { signedIn && client == YouTubeClient.WEB_REMIX && it.isValid }
            ?: return postOnce(path, client, body, null)
        val r = try {
            postOnce(path, client, body, session)
        } catch (e: InnerTubeException) {
            if (e.status != 401) throw e
            sessionRejected(path, "HTTP 401")
            return postOnce(path, client, body, null)
        }
        // An expired session isn't an error to YouTube: it just answers as to a visitor.
        val loggedIn = loggedIn(r)
        if (!sessionChecked) {
            sessionChecked = true
            Log.i(TAG, "session check on $path: logged_in=${loggedIn ?: "not reported"}")
        }
        if (loggedIn == false) sessionRejected(path, "answered as signed out")
        return r
    }

    @Volatile private var sessionChecked = false

    private fun sessionRejected(path: String, why: String) {
        if (webSession == null) return
        Log.w(TAG, "YouTube Music refused the session on $path ($why)")
        webSession = null
        onWebSessionRejected?.invoke()
    }

    /** `responseContext.serviceTrackingParams[].params[logged_in]`, when YouTube says. */
    private fun loggedIn(r: JSONObject): Boolean? {
        val services = r.optJSONObject("responseContext")?.optJSONArray("serviceTrackingParams") ?: return null
        for (i in 0 until services.length()) {
            val params = services.optJSONObject(i)?.optJSONArray("params") ?: continue
            for (j in 0 until params.length()) {
                val p = params.optJSONObject(j) ?: continue
                if (p.optString("key") == "logged_in") return p.optString("value") == "1"
            }
        }
        return null
    }

    private fun postOnce(
        path: String,
        client: YouTubeClient,
        body: JSONObject,
        session: WebSession?,
    ): JSONObject {
        body.put("context", context(client, session))
        val sep = if (path.contains('?')) '&' else '?'
        val url = "$BASE_URL$path${sep}prettyPrint=false"
        var delay = 500L
        var attempt = 0
        while (true) {
            attempt++
            val req = Request.Builder()
                .url(url)
                .post(body.toString().toRequestBody(json))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .header("X-Goog-Api-Format-Version", "1")
                .header("X-YouTube-Client-Name", client.clientId)
                .header("X-YouTube-Client-Version", client.clientVersion)
                .header("X-Origin", ORIGIN)
                .header("Referer", REFERER)
                .header("User-Agent", client.userAgent)
                .header("Accept-Language", acceptLanguage())
                .apply { (session?.visitorData ?: visitorData)?.let { header("X-Goog-Visitor-Id", it) } }
                .apply {
                    if (session != null) {
                        header("Cookie", session.cookie)
                        session.authorization(ORIGIN)?.let { header("Authorization", it) }
                        header("X-Goog-AuthUser", "0")
                        header("Origin", ORIGIN)
                    }
                }
                .build()
            try {
                http.newCall(req).execute().use { resp ->
                    if (session != null) absorbCookies(resp.headers("Set-Cookie"))
                    val text = resp.body.string()
                    if (!resp.isSuccessful) {
                        val reason = runCatching { JSONObject(text).optJSONObject("error")?.optString("message") }.getOrNull()
                        Log.w(TAG, "InnerTube $path as ${client.clientName}${if (session != null) " (signed in)" else ""}: HTTP ${resp.code} ${reason ?: text.take(200)}")
                        throw InnerTubeException("InnerTube $path: HTTP ${resp.code}${reason?.let { ": $it" } ?: ""}", resp.code)
                    }
                    return JSONObject(text)
                }
            } catch (e: InnerTubeException) {
                throw e
            } catch (e: IOException) {
                if (attempt >= 3) throw e
                Log.w(TAG, "retrying InnerTube POST $path: $e")
                Thread.sleep(delay)
                delay *= 2
            }
        }
    }

    /** Keeps the session's cookie jar current with Google's rotations, and has it persisted. */
    private fun absorbCookies(setCookies: List<String>) {
        synchronized(this) {
            val current = webSession ?: return
            val updated = current.withSetCookies(setCookies) ?: return
            webSession = updated
            onWebSessionUpdated?.invoke(updated)
        }
    }

    /** Anonymous `visitorData`, scraped from `sw.js_data` once and reused (Limusic context/04 §A). */
    fun visitorData(): String? {
        visitorData?.let { return it }
        synchronized(this) {
            visitorData?.let { return it }
            visitorData = try {
                val req = Request.Builder().url(SW_JS_DATA_URL)
                    .header("User-Agent", YouTubeClient.WEB_REMIX.userAgent).build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body.string()
                    val start = body.indexOf('[')
                    if (start < 0) null
                    else {
                        val arr = JSONArray(body.substring(start)).optJSONArray(0)?.optJSONArray(2)
                        (0 until (arr?.length() ?: 0)).mapNotNull { arr!!.opt(it) as? String }
                            .firstOrNull { it.startsWith("Cgt") || it.startsWith("Cgs") }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "visitorData bootstrap failed: $e")
                null
            }
            return visitorData
        }
    }

    private fun browse(browseId: String?, params: String? = null): JSONObject {
        val body = JSONObject()
        browseId?.let { body.put("browseId", it) }
        params?.let { body.put("params", it) }
        return post("browse", YouTubeClient.WEB_REMIX, body)
    }

    private fun browseContinuation(token: String): JSONObject {
        val enc = URLEncoder.encode(token, "UTF-8")
        return post("browse?ctoken=$enc&continuation=$enc&type=next", YouTubeClient.WEB_REMIX, JSONObject())
    }

    // --- endpoints ----------------------------------------------------------------------------

    fun home(params: String? = null): HomePage = Parsers.parseHome(browse("FEmusic_home", params))

    fun homeContinuation(token: String): HomePage = Parsers.parseHome(browseContinuation(token))

    fun moods(): List<MoodSection> = Parsers.parseMoods(browse("FEmusic_moods_and_genres"))

    fun browseGrid(browseId: String, params: String?): List<BrowseItem> = Parsers.parseGrid(browse(browseId, params))

    fun album(browseId: String): AlbumPage = Parsers.parseAlbum(browse(browseId), browseId)

    fun artist(browseId: String): ArtistPage = Parsers.parseArtist(browse(browseId))

    fun playlist(browseId: String): PlaylistPage {
        val id = if (browseId.startsWith("VL") || browseId.startsWith("MPSP")) browseId else "VL$browseId"
        return Parsers.parsePlaylist(browse(id))
    }

    fun playlistContinuation(token: String): PlaylistContinuation =
        Parsers.parsePlaylistContinuation(browseContinuation(token))

    /** Every track of a playlist, paging up to [maxPages] continuations. */
    fun playlistAll(browseId: String, maxPages: Int = 10): PlaylistPage {
        val first = playlist(browseId)
        val items = first.items.toMutableList()
        var token = first.continuation
        var pages = 0
        while (token != null && pages++ < maxPages) {
            val next = try { playlistContinuation(token) } catch (e: IOException) { break }
            if (next.items.isEmpty()) break
            items += next.items
            token = next.continuation?.takeIf { it != token }
        }
        return first.copy(items = items, continuation = token)
    }

    fun search(query: String): SearchResults =
        Parsers.parseSearchAll(post("search", YouTubeClient.WEB_REMIX, JSONObject().put("query", query)))

    /** Filtered "show more" search: songs / videos / albums / artists / playlists. */
    fun searchFiltered(query: String, category: String): List<BrowseItem> {
        val params = when (category) {
            "songs" -> FILTER_SONG
            "videos" -> FILTER_VIDEO
            "albums" -> FILTER_ALBUM
            "artists" -> FILTER_ARTIST
            "playlists" -> FILTER_COMMUNITY_PLAYLIST
            else -> throw IllegalArgumentException("unknown search category: $category")
        }
        val body = JSONObject().put("query", query).put("params", params)
        return Parsers.parseSearchCards(post("search", YouTubeClient.WEB_REMIX, body))
    }

    fun searchSuggestions(input: String): SearchSuggestions =
        Parsers.parseSearchSuggestions(
            post("music/get_search_suggestions", YouTubeClient.WEB_REMIX, JSONObject().put("input", input))
        )

    /** Up-next / radio. Either a seed track, a playlist (artist radio `RD…`), or a continuation. */
    fun next(videoId: String?, playlistId: String?, continuation: String? = null): NextResult {
        val body = JSONObject().put("isAudioOnly", true)
        videoId?.let { body.put("videoId", it) }
        playlistId?.let { body.put("playlistId", it) }
        continuation?.let { body.put("continuation", it) }
        return Parsers.parseNext(post("next", YouTubeClient.WEB_REMIX, body))
    }

    /**
     * Raw `/player` response for one client. [sts] is the signature timestamp of the player.js that
     * will decipher the answer; without it the web clients answer UNPLAYABLE.
     */
    fun player(
        client: YouTubeClient,
        videoId: String,
        sts: Int? = null,
        signedIn: Boolean = true,
        poToken: String? = null,
    ): JSONObject {
        val body = JSONObject()
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
        // As yt-dlp sends it: html5Preference always, the signature timestamp for ciphered clients.
        val playback = JSONObject().put("html5Preference", "HTML5_PREF_WANTS")
        if (sts != null) playback.put("signatureTimestamp", sts)
        body.put("playbackContext", JSONObject().put("contentPlaybackContext", playback))
        // The videoId-bound PoToken web clients need to be served the whole stream.
        if (poToken != null) body.put("serviceIntegrityDimensions", JSONObject().put("poToken", poToken))
        return post("player", client, body, signedIn)
    }

    // --- lyrics (Limusic crates/innertube/src/models/lyrics.rs) -----------------------------

    /** The track's lyrics-tab browseId (`MPLY…`) from `next`; null when YouTube has no lyrics. */
    fun lyricsBrowseId(videoId: String): String? {
        val r = post("next", YouTubeClient.WEB_REMIX, JSONObject().put("videoId", videoId).put("isAudioOnly", true))
        return findAll(r, "browseId").filterIsInstance<String>().firstOrNull { it.startsWith("MPLY") }
    }

    /** Line-synced lyrics as (start ms, line); empty when the track has none. */
    fun lyricsTimed(browseId: String): List<Pair<Long, String>> {
        val r = post("browse", YouTubeClient.IOS_MUSIC, JSONObject().put("browseId", browseId), signedIn = false)
        for (data in findAll(r, "timedLyricsData")) {
            val entries = data as? JSONArray ?: continue
            val out = (0 until entries.length()).mapNotNull { i ->
                val e = entries.optJSONObject(i) ?: return@mapNotNull null
                // Credit lines ("Source: Musixmatch") carry no cue.
                val text = e.str("lyricLine") ?: return@mapNotNull null
                val ms = e.obj("cueRange").str("startTimeMilliseconds")?.toLongOrNull() ?: return@mapNotNull null
                ms to text
            }
            if (out.isNotEmpty()) return out
        }
        return emptyList()
    }

    /** Plain lyrics and their attribution ("Source: Musixmatch"); null when there are none. */
    fun lyricsPlain(browseId: String): Pair<String, String?>? {
        val shelf = findAllObjects(browse(browseId), "musicDescriptionShelfRenderer").firstOrNull() ?: return null
        val text = runsText(shelf.obj("description"))?.takeIf { it.isNotBlank() } ?: return null
        return text to runsText(shelf.obj("footer"))
    }

    /** The signed-in account's name/email/photo, from the account menu. Null when unavailable. */
    fun accountMenu(): Triple<String?, String?, String?>? {
        val r = post("account/account_menu", YouTubeClient.WEB_REMIX, JSONObject())
        val h = findAllObjects(r, "activeAccountHeaderRenderer").firstOrNull() ?: return null
        return Triple(textOrRuns(h.obj("accountName")), textOrRuns(h.obj("email")), lastThumbnail(h.obj("accountPhoto")))
    }

    /**
     * The signed-in account's library: `playlists`, `albums`, `artists` (cards) or `songs` (liked
     * songs, as queue rows).
     */
    fun library(kind: String): JSONObject {
        val browseId = when (kind) {
            "songs" -> "VLLM"
            "playlists" -> "FEmusic_liked_playlists"
            "albums" -> "FEmusic_liked_albums"
            "artists" -> "FEmusic_library_corpus_artists"
            else -> throw IllegalArgumentException("unknown library section: $kind")
        }
        if (!hasWebSession) throw InnerTubeException("Sign in to see your library", 401)
        if (kind == "songs") {
            return JSONObject().put("items", JSONArray(playlistAll("LM", maxPages = 20).items.map { it.toJson() }))
        }
        val first = browse(browseId)
        val items = Parsers.parseGrid(first).toMutableList()
        val seen = items.map { it.id }.toHashSet()
        var token = Parsers.continuationToken(first)
        var pages = 0
        while (token != null && pages++ < 15) {
            val page = try { browseContinuation(token) } catch (e: IOException) { break }
            val fresh = Parsers.parseGrid(page).filter { seen.add(it.id) }
            if (fresh.isEmpty()) break
            items += fresh
            token = Parsers.continuationToken(page)?.takeIf { it != token }
        }
        // The playlists grid opens with a "New playlist" button card.
        return JSONObject().put("items", JSONArray(items.filter { it.kind != "song" }.map { it.toJson() }))
    }

    // --- the account's own edits (Limusic crates/innertube/src/endpoints.rs) ------------------

    private fun requireSession() {
        if (!hasWebSession) throw InnerTubeException("Sign in first", 401)
    }

    /** Like, dislike or clear ([rating]: LIKE, DISLIKE, INDIFFERENT) a song. */
    fun rate(videoId: String, rating: String) {
        requireSession()
        val path = when (rating) {
            "LIKE" -> "like/like"
            "DISLIKE" -> "like/dislike"
            "INDIFFERENT" -> "like/removelike"
            else -> throw IllegalArgumentException("unknown rating: $rating")
        }
        post(path, YouTubeClient.WEB_REMIX, JSONObject().put("target", JSONObject().put("videoId", videoId)))
    }

    /**
     * The account's rating of [videoId]: the player overlay's like button in `next` (Limusic
     * issue #93: the only place a `next` states it, and not always). Null when signed out or not
     * said. (Not "Liked Music" in the Save-to list: YouTube never ticks that one, liked or not.)
     */
    fun likeStatus(videoId: String): String? {
        if (!hasWebSession) return null
        // Not `isAudioOnly`: asked that way, YouTube leaves the rating out (checked 2026-11-30).
        val r = post("next", YouTubeClient.WEB_REMIX, JSONObject().put("videoId", videoId))
        return r.obj("playerOverlays")?.let { findFirstStr(it, "likeStatus") }
    }

    /**
     * The account's playlists a song can be added to (YouTube's own "Save to playlist" list), each
     * with whether it already holds the song.
     */
    fun addToPlaylistOptions(videoId: String): JSONArray {
        requireSession()
        val r = post("playlist/get_add_to_playlist", YouTubeClient.WEB_REMIX,
            JSONObject().put("videoIds", JSONArray().put(videoId)).put("excludeWatchLater", true))
        val out = JSONArray()
        for (o in findAllObjects(r, "playlistAddToOptionRenderer")) {
            val id = o.str("playlistId") ?: continue
            out.put(JSONObject()
                .put("id", id)
                .put("title", textOrRuns(o.obj("title")) ?: id)
                .put("contains", o.optString("containsSelectedVideos") == "ALL"))
        }
        return out
    }

    /** Adds [videoId] to a playlist; false when it was already there (YouTube refuses duplicates). */
    fun playlistAdd(playlistId: String, videoId: String): Boolean = try {
        editPlaylist(playlistId, JSONObject().put("action", "ACTION_ADD_VIDEO").put("addedVideoId", videoId))
        true
    } catch (e: AlreadyInPlaylist) {
        false
    }

    /**
     * Removes a song from a playlist: the row [setVideoId] when known (a playlist page), else every
     * copy of [videoId] (the "Save to playlist" list, which only knows songs).
     */
    fun playlistRemove(playlistId: String, videoId: String, setVideoId: String?) {
        val action = if (setVideoId != null) {
            JSONObject().put("action", "ACTION_REMOVE_VIDEO").put("setVideoId", setVideoId).put("removedVideoId", videoId)
        } else {
            JSONObject().put("action", "ACTION_REMOVE_VIDEO_BY_VIDEO_ID").put("removedVideoId", videoId)
        }
        editPlaylist(playlistId, action)
    }

    /** A new private playlist (with [videoIds] in it); its id. */
    fun createPlaylist(title: String, videoIds: List<String> = emptyList()): String {
        requireSession()
        val body = JSONObject().put("title", title).put("privacyStatus", "PRIVATE")
        if (videoIds.isNotEmpty()) body.put("videoIds", JSONArray(videoIds))
        val r = post("playlist/create", YouTubeClient.WEB_REMIX, body)
        return findFirstStr(r, "playlistId") ?: throw InnerTubeException("YouTube didn't create the playlist", 500)
    }

    fun deletePlaylist(playlistId: String) {
        requireSession()
        post("playlist/delete", YouTubeClient.WEB_REMIX, JSONObject().put("playlistId", playlistId.removePrefix("VL")))
    }

    private class AlreadyInPlaylist : RuntimeException()

    /**
     * `browse/edit_playlist`. It answers 200 even when it applies nothing: the refusal is
     * `status: STATUS_FAILED` in the body (a duplicate add offers a `dedupeOption`).
     */
    private fun editPlaylist(playlistId: String, action: JSONObject) {
        requireSession()
        val body = JSONObject().put("playlistId", playlistId.removePrefix("VL")).put("actions", JSONArray().put(action))
        val r = post("browse/edit_playlist", YouTubeClient.WEB_REMIX, body)
        if (r.optString("status") == "STATUS_FAILED") {
            if (findFirstStr(r, "dedupeOption") != null) throw AlreadyInPlaylist()
            throw InnerTubeException("YouTube refused the playlist change", 400)
        }
    }

    companion object {
        private const val TAG = "InnerTube"
        const val BASE_URL = "https://music.youtube.com/youtubei/v1/"
        const val ORIGIN = "https://music.youtube.com"
        const val REFERER = "https://music.youtube.com/"
        const val SW_JS_DATA_URL = "https://music.youtube.com/sw.js_data"

        const val FILTER_SONG = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"
        const val FILTER_VIDEO = "EgWKAQIQAWoKEAkQChAFEAMQBA%3D%3D"
        const val FILTER_ALBUM = "EgWKAQIYAWoKEAkQChAFEAMQBA%3D%3D"
        const val FILTER_ARTIST = "EgWKAQIgAWoKEAkQChAFEAMQBA%3D%3D"
        const val FILTER_COMMUNITY_PLAYLIST = "EgeKAQQoAEABagoQAxAEEAoQCRAF"

        const val MOODS_CATEGORY_ID = "FEmusic_moods_and_genres_category"
    }
}
