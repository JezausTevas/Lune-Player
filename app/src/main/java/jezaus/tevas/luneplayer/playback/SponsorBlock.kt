/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 * Skip segments from SponsorBlock (https://sponsor.ajay.app/), CC BY-NC-SA 4.0 data by its users.
 */
package jezaus.tevas.luneplayer.playback

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Collections

/**
 * The parts of a video its viewers marked on SponsorBlock: sponsor reads, self-promotion, "like and
 * subscribe" reminders, and the non-music parts of music videos (talking, skits before the song).
 *
 * Asked by the first 4 hex digits of the video ID's SHA-256 (SponsorBlock's private lookup): the
 * server answers for every video sharing them, so it never learns which one is playing.
 */
class SponsorBlock(private val http: OkHttpClient) {

    data class Segment(val startMs: Long, val endMs: Long, val category: String, val videoDurationMs: Long)

    // The last videos' answers (also "none"), so going back and forth asks once.
    private val cache = Collections.synchronizedMap(object : LinkedHashMap<String, List<Segment>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Segment>>) = size > MAX_CACHED
    })

    /** [videoId]'s skippable segments in every [CATEGORIES], in order. Blocking (network). */
    @Throws(IOException::class)
    fun segments(videoId: String): List<Segment> {
        cache[videoId]?.let { return it }
        val prefix = MessageDigest.getInstance("SHA-256").digest(videoId.toByteArray())
            .joinToString("") { "%02x".format(it) }.take(4)
        val categories = URLEncoder.encode(JSONArray(CATEGORIES).toString(), "UTF-8")
        val actions = URLEncoder.encode(JSONArray(listOf("skip")).toString(), "UTF-8")
        val req = Request.Builder()
            .url("$API/api/skipSegments/$prefix?categories=$categories&actionTypes=$actions")
            .header("User-Agent", "LunePlayer")
            .build()
        val found = http.newCall(req).execute().use { r ->
            when {
                r.code == 404 -> emptyList() // no video with that prefix has any
                !r.isSuccessful -> throw IOException("SponsorBlock: HTTP ${r.code}")
                else -> parse(videoId, JSONArray(r.body.string()))
            }
        }
        if (found.isNotEmpty()) Log.i(TAG, "$videoId: ${found.size} segment(s) ${found.map { it.category }}")
        cache[videoId] = found
        return found
    }

    private fun parse(videoId: String, videos: JSONArray): List<Segment> {
        for (i in 0 until videos.length()) {
            val v = videos.optJSONObject(i) ?: continue
            if (v.optString("videoID") != videoId) continue
            val segs = v.optJSONArray("segments") ?: return emptyList()
            return (0 until segs.length()).mapNotNull { j ->
                val s = segs.optJSONObject(j) ?: return@mapNotNull null
                if (s.optString("actionType", "skip") != "skip") return@mapNotNull null
                val range = s.optJSONArray("segment") ?: return@mapNotNull null
                val start = (range.optDouble(0) * 1000).toLong()
                val end = (range.optDouble(1) * 1000).toLong()
                if (end <= start) return@mapNotNull null
                Segment(start, end, s.optString("category"), (s.optDouble("videoDuration", 0.0) * 1000).toLong())
            }.sortedBy { it.startMs }
        }
        return emptyList()
    }

    companion object {
        private const val TAG = "SponsorBlock"
        private const val API = "https://sponsor.ajay.app"
        private const val MAX_CACHED = 200

        const val NON_MUSIC = "music_offtopic"
        val SPONSORED = listOf("sponsor", "selfpromo", "interaction")
        val CATEGORIES = listOf(NON_MUSIC) + SPONSORED

        /** What a skipped segment is called in the web UI's note. */
        fun describe(category: String): String = when (category) {
            NON_MUSIC -> "non-music part"
            "sponsor" -> "sponsor"
            "selfpromo" -> "self-promotion"
            "interaction" -> "subscribe reminder"
            else -> "segment"
        }
    }
}
