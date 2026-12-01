/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * src-tauri/src/orchestrator.rs and crates/innertube/src/models/player.rs (find_format).
 */
package jezaus.tevas.luneplayer.playback

import android.os.SystemClock
import android.util.Log
import jezaus.tevas.luneplayer.innertube.InnerTube
import jezaus.tevas.luneplayer.innertube.YouTubeClient
import jezaus.tevas.luneplayer.innertube.objects
import jezaus.tevas.luneplayer.playback.cipher.CipherRuntime
import jezaus.tevas.luneplayer.playback.potoken.PoTokenProvider
import java.net.URLEncoder
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** A playable stream for one videoId. */
data class ResolvedStream(
    val videoId: String,
    val url: String,
    val headers: Map<String, String>,
    val mimeType: String?,
    val contentLength: Long?,
    val expiresAtElapsed: Long,
    val client: String,
    val loudnessDb: Double?,
    val title: String?,
    val author: String?,
    val lengthSeconds: Long?,
)

class StreamResolveException(message: String, val affectsEveryTrack: Boolean = false) : IOException(message)

/**
 * videoId → playable googlevideo URL. Limusic's chain is WEB_REMIX (cipher + PoToken) → VISIONOS →
 * TVHTML5_SIMPLY (PoToken) → rustypipe. Here: the direct-URL VISIONOS client first (fast, no cipher),
 * then the web clients WEB_REMIX and TVHTML5_SIMPLY with the signature timestamp, deciphered by
 * [CipherRuntime] (YouTube's player.js in a WebView), then NewPipeExtractor as the last-ditch net.
 * Every candidate is tail-probed, as in Limusic.
 */
class StreamResolver(
    private val innerTube: InnerTube,
    private val http: OkHttpClient,
    private val cipher: CipherRuntime,
    /** BotGuard PoTokens: without them googlevideo serves web clients only a stream's opening. */
    private val poTokens: PoTokenProvider? = null,
) {

    private val cache = ConcurrentHashMap<String, ResolvedStream>()

    /** videoId → (when, why) for tracks YouTube refused, so retries and re-queues fail fast. */
    private val refused = ConcurrentHashMap<String, Pair<Long, StreamResolveException>>()
    private val probeClient = http.newBuilder()
        .callTimeout(10, TimeUnit.SECONDS)
        .build()

    fun invalidate(videoId: String) {
        cache.remove(videoId)
        refused.remove(videoId)
    }

    /** Blocking. Safe to call from ExoPlayer's loading threads. */
    fun resolve(videoId: String): ResolvedStream {
        cache[videoId]?.let { if (it.expiresAtElapsed - SystemClock.elapsedRealtime() > 60_000) return it }
        refused[videoId]?.let { (at, e) ->
            if (SystemClock.elapsedRealtime() - at < REFUSAL_TTL_MS) throw e
            refused.remove(videoId)
        }
        val resolved = try {
            resolveUncached(videoId)
        } catch (e: StreamResolveException) {
            // An outage says nothing about this track; only remember YouTube's refusals.
            if (!e.affectsEveryTrack) {
                if (refused.size > 256) refused.clear()
                refused[videoId] = SystemClock.elapsedRealtime() to e
            }
            throw e
        }
        if (cache.size > 64) cache.clear()
        cache[videoId] = resolved
        return resolved
    }

    private fun resolveUncached(videoId: String): ResolvedStream {
        var reached = false
        var reason: String? = null

        // 1. VISIONOS: direct URLs, no cipher, no PoToken.
        try {
            val resp = innerTube.player(YouTubeClient.VISIONOS, videoId)
            reached = true
            val status = resp.optJSONObject("playabilityStatus")
            if (status?.optString("status") == "OK") {
                fromPlayerResponse(videoId, resp, YouTubeClient.VISIONOS)?.let { return it }
            } else {
                reason = status?.optString("reason")?.ifEmpty { null } ?: status?.optString("status")
                Log.d(TAG, "$videoId VISIONOS not OK: $reason")
            }
        } catch (e: IOException) {
            Log.w(TAG, "$videoId VISIONOS /player failed: $e")
        }

        // 1b. IOS_PRODUCER (yt-dlp's client table): also direct and token-free, and it serves the
        // music-only releases VISIONOS refuses. AAC rather than Opus, hence second.
        try {
            val resp = innerTube.player(YouTubeClient.IOS_PRODUCER, videoId)
            reached = true
            val status = resp.optJSONObject("playabilityStatus")
            if (status?.optString("status") == "OK") {
                fromPlayerResponse(videoId, resp, YouTubeClient.IOS_PRODUCER)?.let { return it }
            } else {
                Log.d(TAG, "$videoId IOS_PRODUCER not OK: ${status?.optString("reason")}")
                reason = reason ?: status?.optString("reason")?.ifEmpty { null }
            }
        } catch (e: IOException) {
            Log.w(TAG, "$videoId IOS_PRODUCER /player failed: $e")
        }

        // 2. Web clients: some music-only releases are served only here. Ciphered, so they need
        // the signature timestamp in the request and player.js to unscramble the answer.
        val sts = cipher.signatureTimestamp()
        if (sts != null) {
            val webClients = listOf(YouTubeClient.WEB_REMIX, YouTubeClient.TVHTML5_SIMPLY)
            val pot = poTokens?.forVideo(videoId)
            if (poTokens != null) Log.d(TAG, "$videoId PoToken ${if (pot != null) "minted" else "unavailable"}")
            // NewPipe/yt-dlp: the videoId-bound token in the body, the session-bound one on the URL.
            // (Swapping them, as Limusic's naming suggests, made no difference in testing.)
            for (client in webClients) {
                try {
                    val resp = innerTube.player(client, videoId, sts, poToken = pot?.player)
                    reached = true
                    val status = resp.optJSONObject("playabilityStatus")
                    if (status?.optString("status") != "OK") {
                        Log.d(TAG, "$videoId ${client.clientName} not OK: ${status?.optString("reason")}")
                        continue
                    }
                    fromPlayerResponse(videoId, resp, client, pot?.streaming)?.let { return it }
                } catch (e: IOException) {
                    Log.w(TAG, "$videoId ${client.clientName} /player failed: $e")
                }
            }
        } else {
            Log.d(TAG, "$videoId no signature timestamp; skipping web clients")
        }

        // 3. NewPipeExtractor, the rustypipe of this port.
        try {
            val np = NewPipeFallback.resolve(videoId, http)
            reached = true
            if (validate(np.url, emptyMap(), np.contentLength)) {
                Log.i(TAG, "$videoId resolved via NewPipe")
                return np
            }
            Log.w(TAG, "$videoId NewPipe URL failed validation")
        } catch (e: Throwable) {
            // Throwable, not Exception: a library built for newer Java can fail with a LinkageError
            // (NoSuchMethodError) on older Android, and on a loader thread that kills the app.
            Log.w(TAG, "$videoId NewPipe fallback failed", e)
            if (e is VirtualMachineError) throw e
            if (e !is IOException) reached = true
        }

        if (!reached) {
            throw StreamResolveException("Could not reach YouTube. Check the player device's internet connection.", true)
        }
        throw StreamResolveException("This track can't be played${reason?.let { ": $it" } ?: ""}")
    }

    private fun fromPlayerResponse(
        videoId: String,
        resp: JSONObject,
        client: YouTubeClient,
        streamingPot: String? = null,
    ): ResolvedStream? {
        val sd = resp.optJSONObject("streamingData") ?: return null
        val details = resp.optJSONObject("videoDetails")
        if (details?.optBoolean("isLive") == true) {
            Log.d(TAG, "$videoId is a live broadcast; not supported")
            return null
        }
        val format = findFormat(sd) ?: return null
        val direct = format.optString("url").ifEmpty { null }
        val url = if (direct != null && client.ciphered.not()) direct else {
            val signed = direct
                ?: (format.optString("signatureCipher").ifEmpty { null } ?: format.optString("cipher").ifEmpty { null })
                    ?.let(cipher::decipher)
            if (signed == null) {
                Log.w(TAG, "$videoId ${client.clientName}: could not decipher itag ${format.optInt("itag")}")
                return null
            }
            val solved = cipher.transformN(signed)
            // The session-bound PoToken rides on the stream URL itself.
            if (streamingPot != null) "$solved&pot=${URLEncoder.encode(streamingPot, "UTF-8")}" else solved
        }
        val expires = sd.optString("expiresInSeconds").toLongOrNull() ?: 21_540L
        val length = format.optString("contentLength").toLongOrNull()?.takeIf { it > 0 }
        val headers = mapOf("User-Agent" to client.userAgent)
        if (!validate(url, headers, length)) {
            Log.w(TAG, "$videoId ${client.clientName} URL failed validation${if (streamingPot != null) " (with PoToken)" else ""}")
            if (client.ciphered) cipher.onStreamRejected()
            return null
        }
        val loudness = if (format.has("loudnessDb")) format.optDouble("loudnessDb") else
            resp.optJSONObject("playerConfig")?.optJSONObject("audioConfig")?.let {
                if (it.has("loudnessDb")) it.optDouble("loudnessDb") else null
            }
        Log.i(TAG, "$videoId resolved via ${client.clientName}, itag ${format.optInt("itag")}")
        return ResolvedStream(
            videoId = videoId,
            url = url,
            headers = headers,
            mimeType = format.optString("mimeType").substringBefore(';').ifEmpty { null },
            contentLength = length,
            expiresAtElapsed = SystemClock.elapsedRealtime() + expires * 1000,
            client = client.clientName,
            loudnessDb = loudness,
            title = details?.optString("title")?.ifEmpty { null },
            author = details?.optString("author")?.ifEmpty { null },
            lengthSeconds = details?.optString("lengthSeconds")?.toLongOrNull(),
        )
    }

    /**
     * Will googlevideo serve this URL all the way to the end? A bounded range over the last 256
     * bytes, because some URLs are capped at their first mebibyte and pass any opening probe.
     */
    private fun validate(url: String, headers: Map<String, String>, contentLength: Long?): Boolean {
        val b = Request.Builder().url(url)
        headers.forEach { (k, v) -> b.header(k, v) }
        if (contentLength != null && contentLength > 0) {
            b.header("Range", "bytes=${maxOf(0, contentLength - 256)}-${contentLength - 1}")
            b.header("Accept-Encoding", "identity")
        } else {
            b.head()
        }
        return try {
            probeClient.newCall(b.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    // Refused outright, or capped after its opening (served only up to ~1 MiB)?
                    val head = runCatching {
                        val h = Request.Builder().url(url).header("Range", "bytes=0-1023")
                        headers.forEach { (k, v) -> h.header(k, v) }
                        probeClient.newCall(h.build()).execute().use { it.code }
                    }.getOrDefault(-1)
                    Log.w(TAG, "probe HTTP ${resp.code} (${b.build().header("Range")}), head HTTP $head, host=${resp.request.url.host}")
                }
                resp.isSuccessful
            }
        } catch (e: IOException) {
            Log.w(TAG, "probe failed: $e")
            false
        }
    }

    companion object {
        private const val TAG = "StreamResolver"
        private const val REFUSAL_TTL_MS = 30 * 60 * 1000L

        private fun JSONObject.isAudio() = !has("width")

        private fun JSONObject.isOriginal(): Boolean {
            val t = optJSONObject("audioTrack") ?: return true
            return t.opt("isAutoDubbed") != true && t.opt("audioIsDefault") == true
        }

        private fun JSONObject.qualityRank() = when (optString("audioQuality")) {
            "AUDIO_QUALITY_HIGH" -> 3
            "AUDIO_QUALITY_MEDIUM" -> 2
            "AUDIO_QUALITY_LOW" -> 1
            else -> 0
        }

        private fun JSONObject.codecScore(): Int {
            val m = optString("mimeType")
            return when {
                m.contains("opus") -> 2
                m.contains("mp4a") -> 1
                else -> 0
            }
        }

        private fun JSONObject.bitrate(): Long = optString("bitrate").toLongOrNull() ?: optLong("bitrate")

        /** Best audio format (Limusic `find_format`, HIGH/AUTO quality). */
        fun findFormat(sd: JSONObject): JSONObject? {
            var audio = sd.optJSONArray("adaptiveFormats").objects().filter { it.isAudio() }
            if (audio.isEmpty()) audio = sd.optJSONArray("formats").objects().filter { it.isAudio() }
            if (audio.isEmpty()) return null
            val original = audio.filter { it.isOriginal() }
            if (original.isNotEmpty()) audio = original
            return audio.maxWithOrNull(
                compareBy<JSONObject> { it.qualityRank() }
                    .thenBy { it.optInt("audioChannels", 2) }
                    .thenBy { it.codecScore() }
                    .thenBy { it.bitrate() }
            )
        }
    }
}
