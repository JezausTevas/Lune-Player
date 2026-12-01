/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 *
 * The LAN web server: serves the remote-control UI from assets/web and a JSON API that stands in
 * for Limusic's Tauri `invoke` commands and events.
 */
package jezaus.tevas.luneplayer.server

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import fi.iki.elonen.NanoHTTPD
import jezaus.tevas.luneplayer.AppSettings
import jezaus.tevas.luneplayer.auth.WebLogin
import jezaus.tevas.luneplayer.auth.YouTubeAuth
import jezaus.tevas.luneplayer.cec.HdmiCec
import jezaus.tevas.luneplayer.update.Updater
import jezaus.tevas.luneplayer.innertube.InnerTube
import jezaus.tevas.luneplayer.innertube.SongItem
import jezaus.tevas.luneplayer.innertube.objects
import jezaus.tevas.luneplayer.lyrics.LyricsRequest
import jezaus.tevas.luneplayer.lyrics.LyricsService
import jezaus.tevas.luneplayer.playback.PlaybackController
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import jezaus.tevas.luneplayer.playback.AudioFx
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileNotFoundException
import java.io.IOException
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class WebServer(
    private val context: Context,
    /** null: every interface (0.0.0.0); "127.0.0.1": this device only. */
    private val host: String?,
    port: Int,
    private val controller: PlaybackController,
    private val innerTube: InnerTube,
    private val http: OkHttpClient,
    private val auth: YouTubeAuth,
    private val settings: AppSettings,
    private val discovery: Discovery,
    private val audioFx: AudioFx,
    private val cec: HdmiCec,
    private val updater: Updater,
) : NanoHTTPD(host, port) {

    private val main = Handler(Looper.getMainLooper())
    private val lyrics = LyricsService(innerTube, http)

    init {
        // Small streamed writes (the visualiser feed) must leave at once, not wait on Nagle's
        // algorithm for the previous packet's ACK.
        setServerSocketFactory {
            object : ServerSocket() {
                override fun accept(): Socket {
                    val s = Socket()
                    implAccept(s)
                    s.tcpNoDelay = true
                    return s
                }
            }
        }
    }

    /** Gzip buffers its output, which would hold a stream's events back. */
    override fun useGzipWhenAccepted(r: Response): Boolean =
        r.mimeType != SpectrumStream.MIME && super.useGzipWhenAccepted(r)

    override fun serve(session: IHTTPSession): Response {
        val uri = session.uri ?: "/"
        return try {
            when {
                uri.startsWith("/api/") -> api(session, uri.removePrefix("/api/"))
                uri == "/img" -> image(session)
                uri == "/app-icon.png" -> appIcon(session)
                else -> static(uri)
            }
        } catch (e: BadRequest) {
            jsonError(Response.Status.BAD_REQUEST, e.message ?: "bad request")
        } catch (e: IOException) {
            Log.w(TAG, "upstream error for $uri", e)
            jsonError(Response.Status.lookup(502) ?: Response.Status.INTERNAL_ERROR, e.message ?: "YouTube request failed")
        } catch (e: Exception) {
            Log.e(TAG, "error for $uri", e)
            jsonError(Response.Status.INTERNAL_ERROR, e.message ?: e.javaClass.simpleName)
        }
    }

    // --- artwork proxy ------------------------------------------------------------------------

    /**
     * Artwork fetched by the TV on the browser's behalf, so the web UI shows covers even when the
     * controlling device can't reach Google's image hosts itself (ad-block DNS, tracking
     * protection, a LAN without internet). Only YouTube/Google image hosts: not an open proxy.
     */
    private fun image(session: IHTTPSession): Response {
        val url = session.require("u").toHttpUrlOrNull() ?: throw BadRequest("bad url")
        if (url.scheme != "https" || IMAGE_HOSTS.none { url.host == it || url.host.endsWith(".$it") }) {
            return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "host not allowed")
        }
        val resp = http.newCall(Request.Builder().url(url).build()).execute()
        if (!resp.isSuccessful) {
            resp.close()
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "upstream ${resp.code}")
        }
        val body = resp.body
        val type = resp.header("Content-Type") ?: "image/jpeg"
        val length = body.contentLength()
        val r = if (length >= 0) newFixedLengthResponse(Response.Status.OK, type, body.byteStream(), length)
        else newChunkedResponse(Response.Status.OK, type, body.byteStream())
        r.addHeader("Cache-Control", "public, max-age=604800, immutable")
        return r
    }

    // --- app icon -----------------------------------------------------------------------------

    private val appIcons = java.util.concurrent.ConcurrentHashMap<Int, ByteArray>()

    /**
     * The app's own round launcher icon as a PNG ([size] px, 16–512), for the page's favicon and
     * home-screen icon: drawn from the mipmaps, so a new icon in the app is the web's icon too.
     */
    private fun appIcon(session: IHTTPSession): Response {
        val size = (session.parameters["size"]?.firstOrNull()?.toIntOrNull() ?: 192).coerceIn(16, 512)
        val png = appIcons.getOrPut(size) {
            val res = context.resources
            val drawable = androidx.core.content.res.ResourcesCompat.getDrawableForDensity(
                res, jezaus.tevas.luneplayer.R.mipmap.ic_launcher_round, android.util.DisplayMetrics.DENSITY_XXXHIGH, null,
            ) ?: throw FileNotFoundException("no launcher icon")
            val bitmap = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O &&
                drawable is android.graphics.drawable.AdaptiveIconDrawable
            ) {
                // The adaptive layers, cut to a circle like the round launcher icon.
                val path = android.graphics.Path().apply { addCircle(size / 2f, size / 2f, size / 2f, android.graphics.Path.Direction.CW) }
                canvas.clipPath(path)
                // Each layer is 108 dp with the visible 72 dp in the middle: draw it 1.5× larger.
                val pad = size / 4
                for (layer in listOfNotNull(drawable.background, drawable.foreground)) {
                    layer.setBounds(-pad, -pad, size + pad, size + pad)
                    layer.draw(canvas)
                }
            } else {
                drawable.setBounds(0, 0, size, size)
                drawable.draw(canvas)
            }
            java.io.ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
                .also { bitmap.recycle() }
        }
        return newFixedLengthResponse(Response.Status.OK, "image/png", png.inputStream(), png.size.toLong()).apply {
            addHeader("Cache-Control", "no-cache")
        }
    }

    // --- static files -------------------------------------------------------------------------

    private fun static(uri: String): Response {
        var path = uri.trimStart('/').ifEmpty { "index.html" }
        if (path.contains("..")) return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "forbidden")
        if (!path.contains('.')) path = "index.html"
        return try {
            val bytes = context.assets.open("web/$path").use { it.readBytes() }
            newFixedLengthResponse(Response.Status.OK, mimeFor(path), bytes.inputStream(), bytes.size.toLong()).apply {
                addHeader("Cache-Control", "no-cache")
            }
        } catch (e: FileNotFoundException) {
            newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "not found")
        }
    }

    private fun mimeFor(path: String) = when (path.substringAfterLast('.').lowercase()) {
        "html" -> "text/html; charset=utf-8"
        "js" -> "text/javascript; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "ico" -> "image/x-icon"
        "json", "webmanifest" -> "application/json"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        else -> "application/octet-stream"
    }

    // --- API ----------------------------------------------------------------------------------

    private class BadRequest(message: String) : Exception(message)

    private fun IHTTPSession.param(name: String): String? = parameters[name]?.firstOrNull()?.ifEmpty { null }
    private fun IHTTPSession.require(name: String): String = param(name) ?: throw BadRequest("missing '$name'")

    /**
     * The request's JSON body, decoded as UTF-8. Not `parseBody`: without a charset in the
     * Content-Type, NanoHTTPD decodes the body as US-ASCII, which turns every non-ASCII title
     * ("Atvažiuoja meška") into replacement characters. JSON is UTF-8 by definition (RFC 8259).
     */
    private fun body(session: IHTTPSession): JSONObject {
        val length = session.headers["content-length"]?.toIntOrNull() ?: 0
        if (length <= 0) return JSONObject()
        if (length > MAX_BODY_BYTES) throw BadRequest("request body too large")
        val bytes = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = session.inputStream.read(bytes, read, length - read)
            if (n < 0) break
            read += n
        }
        val raw = String(bytes, 0, read, Charsets.UTF_8)
        return if (raw.isBlank()) JSONObject() else JSONObject(raw)
    }

    private fun songs(arr: JSONArray?): List<SongItem> = arr.objects().map(SongItem::fromJson)

    private fun JSONObject.requireStr(name: String): String = optString(name).ifEmpty { throw BadRequest("missing '$name'") }

    private fun api(session: IHTTPSession, route: String): Response {
        if (session.method == Method.GET) {
            return when (route) {
                "state" -> {
                    val v = session.param("v")?.toLongOrNull()
                    json(controller.hub.await(v, if (v == null) 0 else LONG_POLL_MS))
                }
                "home" -> json(innerTube.home(session.param("params")).toJson())
                "home/more" -> json(innerTube.homeContinuation(session.require("token")).toJson())
                "moods" -> json(JSONObject().put("sections", JSONArray(innerTube.moods().map { it.toJson() })))
                "grid" -> json(JSONObject().put("items", JSONArray(
                    innerTube.browseGrid(session.require("id"), session.param("params")).map { it.toJson() }
                )))
                "search" -> json(innerTube.search(session.require("q")).toJson())
                "search/more" -> json(JSONObject().put("items", JSONArray(
                    innerTube.searchFiltered(session.require("q"), session.require("cat")).map { it.toJson() }
                )))
                "suggest" -> json(innerTube.searchSuggestions(session.require("q")).toJson())
                "album" -> json(innerTube.album(session.require("id")).toJson())
                "artist" -> json(innerTube.artist(session.require("id")).toJson())
                "playlist" -> json(innerTube.playlist(session.require("id")).toJson())
                "playlist/more" -> json(innerTube.playlistContinuation(session.require("token")).toJson())
                // The account's playlists a song can be saved to, each marked if it holds the song.
                "playlist/options" -> json(JSONObject().put("playlists", innerTube.addToPlaylistOptions(session.require("id"))))
                // A song's rating as YouTube states it (null when it doesn't say).
                "song/rating" -> json(JSONObject().put("rating", innerTube.likeStatus(session.require("id")) ?: JSONObject.NULL))
                // The address phones should open (the TV's own page is loaded via 127.0.0.1).
                // Other Lune players found on the LAN ("Other players").
                "servers" -> json(JSONObject().put("servers", discovery.toJson()).put("announced", host == null))
                "info" -> json(JSONObject().put("url", if (host == null) publicUrl() else null).put("localOnly", host != null))
                // The track's lyrics (YouTube Music's, else LRCLIB's): `{lyrics: null}` when none exist.
                "lyrics" -> {
                    val req = LyricsRequest(
                        videoId = session.require("id"),
                        title = session.require("title"),
                        artists = session.param("artists").orEmpty(),
                        album = session.param("album")?.ifBlank { null },
                        durationS = session.param("duration")?.toIntOrNull()?.takeIf { it > 0 },
                    )
                    json(JSONObject().put("lyrics", lyrics.lyrics(req)?.toJson() ?: JSONObject.NULL))
                }
                // The visualiser's frequency bands for what is being heard, streamed (see SpectrumStream).
                "spectrum" -> newChunkedResponse(Response.Status.OK, SpectrumStream.MIME, SpectrumStream()).apply {
                    addHeader("Cache-Control", "no-store")
                }
                // A picture of the TV's sign-in page, for the phone to show and tap on.
                "weblogin/frame.jpg" -> {
                    val jpeg = WebLogin.frame() ?: return newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "")
                    newFixedLengthResponse(Response.Status.OK, "image/jpeg", jpeg.inputStream(), jpeg.size.toLong()).apply {
                        addHeader("Cache-Control", "no-store")
                    }
                }
                "qr.svg" -> qrSvg(session.param("text") ?: publicUrl() ?: throw BadRequest("nothing to encode"))
                // The TV and sound system over HDMI-CEC (see HdmiCec): set up or not, what's connected.
                "cec" -> json(cec.status())
                "library" -> {
                    if (!auth.isSignedIn) throw BadRequest("Sign in to see your library")
                    json(innerTube.library(session.require("kind")))
                }
                else -> jsonError(Response.Status.NOT_FOUND, "no such endpoint: $route")
            }
        }
        if (session.method != Method.POST) return jsonError(Response.Status.METHOD_NOT_ALLOWED, "use GET or POST")
        val b = body(session)
        // The account's own edits: ratings and playlists. They answer with what changed.
        when (route) {
            "song/rate" -> {
                val id = b.optString("videoId").ifEmpty { throw BadRequest("missing 'videoId'") }
                val rating = b.optString("rating").takeIf { it in setOf("LIKE", "DISLIKE", "INDIFFERENT") }
                    ?: throw BadRequest("rating must be LIKE, DISLIKE or INDIFFERENT")
                innerTube.rate(id, rating)
                controller.rated(id, rating)
                return json(JSONObject().put("videoId", id).put("rating", rating))
            }
            "playlist/add" -> {
                val added = innerTube.playlistAdd(b.requireStr("playlistId"), b.requireStr("videoId"))
                return json(JSONObject().put("added", added))
            }
            "playlist/remove" -> {
                innerTube.playlistRemove(b.requireStr("playlistId"), b.requireStr("videoId"), b.optString("setVideoId").ifEmpty { null })
                return json(JSONObject().put("removed", true))
            }
            "playlist/create" -> {
                val title = b.optString("title").trim().take(150).ifEmpty { throw BadRequest("missing 'title'") }
                val ids = b.optJSONArray("videoIds")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
                return json(JSONObject().put("playlistId", innerTube.createPlaylist(title, ids)))
            }
            "playlist/delete" -> {
                innerTube.deletePlaylist(b.requireStr("playlistId"))
                return json(JSONObject().put("deleted", true))
            }

            // HDMI-CEC. Setting up waits for "Allow USB debugging?" (or, `method: "root"`, the root
            // manager's prompt) to be answered on the screen.
            "cec/setup" -> {
                val how = b.optString("method", HdmiCec.METHOD_ADB)
                if (how != HdmiCec.METHOD_ADB && how != HdmiCec.METHOD_ROOT) throw BadRequest("method must be adb or root")
                return json(cec.setUp(how))
            }
            "cec/forget" -> return json(cec.forget())
            "cec/power" -> {
                // "tv", "audio", "all", or a logical address.
                val address = when (val t = b.opt("target")) {
                    "tv" -> 0
                    "audio" -> 5
                    "all" -> 15
                    is Number -> t.toInt().takeIf { it in 0..15 }
                    else -> null
                } ?: throw BadRequest("target must be tv, audio, all or 0–15")
                if (!b.has("on")) throw BadRequest("missing 'on'")
                cec.power(address, b.optBoolean("on"))
                return json(JSONObject().put("ok", true))
            }
            // The app's updates (Updater); their progress goes out with the state as `update`.
            "update/check" -> return json(updater.checkNow())
            "update/install" -> {
                updater.installLater()
                return json(updater.toJson())
            }
            "cec/volume" -> {
                val key = b.optString("key").takeIf { it in setOf("up", "down", "mute") }
                    ?: throw BadRequest("key must be up, down or mute")
                cec.volume(key)
                return json(JSONObject().put("ok", true))
            }
        }
        when (route) {
            // transport
            "player/toggle" -> onMain { controller.toggle() }
            "player/play" -> onMain { controller.play() }
            "player/pause" -> onMain { controller.pause() }
            "player/next" -> onMain { controller.next() }
            "player/prev" -> onMain { controller.previous(track = b.optBoolean("track")) }
            "player/seek" -> onMain { controller.seekTo(b.optLong("ms")) }
            "player/volume" -> onMain { controller.setVolume(b.optInt("value")) }
            "player/shuffle" -> onMain { controller.setShuffle(b.optBoolean("on")) }
            "player/repeat" -> onMain { controller.setRepeat(b.optString("mode", "off")) }
            "player/autoplay" -> onMain { controller.setAutoplay(b.optBoolean("on", true)) }

            // queue
            "queue/play" -> {
                val list = songs(b.optJSONArray("songs"))
                if (list.isEmpty()) throw BadRequest("no songs")
                onMain {
                    controller.playQueue(list, b.optInt("index"), b.optBoolean("shuffle"), b.optString("radio").ifEmpty { null })
                }
            }
            "queue/song" -> {
                val song = SongItem.fromJson(b.optJSONObject("song") ?: throw BadRequest("missing song"))
                onMain { controller.playSongWithRadio(song) }
            }
            "queue/radio" -> {
                val pid = b.optString("playlistId").ifEmpty { throw BadRequest("missing playlistId") }
                onMain { controller.playRadio(pid, b.optString("videoId").ifEmpty { null }) }
            }
            "queue/collection" -> {
                // Play an album or playlist straight from its card, without opening it in the UI.
                val id = b.optString("id").ifEmpty { throw BadRequest("missing id") }
                val shuffle = b.optBoolean("shuffle")
                val (items, radio) = if (id.startsWith("MPRE")) {
                    val album = innerTube.album(id)
                    album.items to album.playlistId?.let { "RDAMPL$it" }
                } else {
                    innerTube.playlistAll(id).items to null
                }
                if (items.isEmpty()) throw BadRequest("nothing playable here")
                val add = b.optString("add")
                onMain {
                    when (add) {
                        "next" -> controller.enqueue(items, playNext = true)
                        "end" -> controller.enqueue(items, playNext = false)
                        else -> controller.playQueue(items, 0, shuffle, radio)
                    }
                }
            }
            "queue/add" -> {
                val list = songs(b.optJSONArray("songs"))
                onMain { controller.enqueue(list, b.optBoolean("next")) }
            }
            "queue/remove" -> onMain { controller.remove(b.optInt("index", -1)) }
            "queue/move" -> onMain { controller.move(b.optInt("from", -1), b.optInt("to", -1)) }
            "queue/jump" -> onMain { controller.jump(b.optInt("index", -1)) }
            "queue/clear" -> onMain { controller.clear() }
            "queue/clear-upcoming" -> onMain { controller.clearUpcoming() }

            // the state feed carries sign-in progress as `account`
            "auth/signout" -> auth.signOut()

            // the TV's settings (AppSettings); the state feed carries them as `settings`
            "settings" -> settings.update(b)

            // tempo, pitch, reverb, upmix and saved presets (AudioFx); the state feed carries them as `audio`
            // (on the player's thread, which AudioFx's callbacks need, so the answer shows the change)
            "audio" -> onMain { audioFx.update(b) }

            // Browser sign-in: the TV opens Google's page; the phone sees it and drives it.
            // `local`: asked on the device itself, which may then offer its own Google accounts.
            "weblogin/start" -> WebLogin.start(local = b.optBoolean("local"))
            "weblogin/cancel" -> WebLogin.cancel()
            "weblogin/tap" -> WebLogin.tap(b.optDouble("x").toFloat(), b.optDouble("y").toFloat())
            "weblogin/text" -> WebLogin.typeText(b.optString("text"))
            "weblogin/key" -> WebLogin.key(b.optString("key"))
            "weblogin/scroll" -> WebLogin.scroll(b.optInt("dy"))
            else -> return jsonError(Response.Status.NOT_FOUND, "no such endpoint: $route")
        }
        return json(controller.hub.snapshot())
    }


    private fun publicUrl(): String? = Network.lanAddress()?.let { "http://$it:$listeningPort" }

    /** A QR code as SVG, so the web UI can show "scan to connect" on the TV. */
    private fun qrSvg(text: String): Response {
        if (text.length > 512) throw BadRequest("text too long")
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.MARGIN to 1))
        val path = StringBuilder()
        for (y in 0 until m.height) for (x in 0 until m.width) if (m[x, y]) path.append("M${x},${y}h1v1h-1z")
        val svg = "<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 ${m.width} ${m.height}\" shape-rendering=\"crispEdges\">" +
            "<rect width=\"100%\" height=\"100%\" fill=\"#fff\"/><path fill=\"#000\" d=\"$path\"/></svg>"
        return newFixedLengthResponse(Response.Status.OK, "image/svg+xml", svg)
    }

    /** Run [block] on the player's thread and wait for it (ExoPlayer is single-threaded). */
    private fun onMain(block: () -> Unit) {
        val latch = CountDownLatch(1)
        val error = AtomicReference<Throwable?>()
        main.post {
            try {
                block()
            } catch (t: Throwable) {
                error.set(t)
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(10, TimeUnit.SECONDS)) throw IOException("player did not respond")
        error.get()?.let { throw it }
    }

    private fun json(o: JSONObject): Response =
        newFixedLengthResponse(Response.Status.OK, JSON_UTF8, o.toString()).apply {
            addHeader("Cache-Control", "no-store")
        }

    private fun jsonError(status: Response.IStatus, message: String): Response =
        newFixedLengthResponse(status, JSON_UTF8, JSONObject().put("error", message).toString())

    companion object {
        private const val TAG = "WebServer"
        private const val LONG_POLL_MS = 25_000L
        /** A whole liked-songs list as a queue is well under this. */
        private const val MAX_BODY_BYTES = 4 * 1024 * 1024
        private const val JSON_UTF8 = "application/json; charset=utf-8"
        private val IMAGE_HOSTS = listOf("googleusercontent.com", "ytimg.com", "ggpht.com")
        const val DEFAULT_PORT = 8080
    }
}
