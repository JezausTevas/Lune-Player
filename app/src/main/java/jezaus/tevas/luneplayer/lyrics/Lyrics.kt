/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * src-tauri/src/lyrics.rs (provider chain, Boidu / Unison / LyricsPlus / LRCLIB, TTML and KPOE
 * parsing) and crates/innertube lyrics parsing.
 */
package jezaus.tevas.luneplayer.lyrics

import android.util.Log
import jezaus.tevas.luneplayer.innertube.InnerTube
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** One sung word (or syllable). [bg]: a background vocal. */
data class LyricWord(val text: String, val startMs: Long, val endMs: Long, val bg: Boolean = false)

/** One line; [timeMs] null for plain (unsynced) lyrics; [words] when the provider times words. */
data class LyricLine(val timeMs: Long?, val text: String, val endMs: Long? = null, val words: List<LyricWord>? = null)

data class Lyrics(val source: String, val synced: Boolean, val lines: List<LyricLine>, val instrumental: Boolean = false) {
    val wordTimed: Boolean get() = lines.any { !it.words.isNullOrEmpty() }

    fun toJson(): JSONObject = JSONObject().apply {
        put("source", source)
        put("synced", synced)
        put("words", wordTimed)
        put("instrumental", instrumental)
        put("lines", JSONArray(lines.map { l ->
            JSONObject().put("text", l.text).apply {
                l.timeMs?.let { put("t", it) }
                l.endMs?.let { put("e", it) }
                // Compact: [start, end, text, bg?] per word.
                l.words?.let { ws ->
                    put("w", JSONArray(ws.map { w ->
                        JSONArray().put(w.startMs).put(w.endMs).put(w.text).apply { if (w.bg) put(1) }
                    }))
                }
            }
        }))
    }
}

/** What to look lyrics up for. [durationS]: the track's length, which keeps matches on the right song. */
data class LyricsRequest(val videoId: String, val title: String, val artists: String, val album: String?, val durationS: Int?)

/**
 * Lyrics for the playing track, Limusic's providers in Limusic's order: the word-timed ones
 * (Boidu, Unison, LyricsPlus), then YouTube Music's line-synced lyrics, then LRCLIB. All are asked
 * at once; the first word-timed answer down the list wins, else the first synced one, else the
 * first plain one. Found lyrics are cached for the session.
 */
class LyricsService(private val innerTube: InnerTube, http: OkHttpClient) {

    private val http = http.newBuilder().callTimeout(PROVIDER_TIMEOUT_S, TimeUnit.SECONDS).build()
    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "lyrics").apply { isDaemon = true } }

    // Found lyrics only: "none" may have been a network hiccup, and the web UI remembers it per
    // track anyway.
    private val cache = object : LinkedHashMap<String, Lyrics>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Lyrics>) = size > 64
    }

    /** Blocking. Null when no provider has lyrics for the track. */
    fun lyrics(req: LyricsRequest): Lyrics? {
        synchronized(cache) { cache[req.videoId]?.let { return it } }
        val found = find(req)
        if (found != null) synchronized(cache) { cache[req.videoId] = found }
        Log.i(TAG, "${req.videoId}: ${found?.let { "${it.source}, ${kind(it)}, ${it.lines.size} lines" } ?: "none"}")
        return found
    }

    private fun kind(l: Lyrics) = when {
        l.instrumental -> "instrumental"
        l.wordTimed -> "word-timed"
        l.synced -> "synced"
        else -> "plain"
    }

    private fun find(req: LyricsRequest): Lyrics? {
        val providers: List<Pair<String, () -> Lyrics?>> = listOf(
            "Boidu" to { boidu(req) },
            "Unison" to { unison(req) },
            "LyricsPlus" to { lyricsPlus(req) },
            "YouTube Music" to { youtube(req) },
            "LRCLIB" to { lrclib(req) },
        )
        val futures: List<Pair<String, Future<Lyrics?>>> = providers.map { (name, fn) ->
            name to pool.submit(Callable {
                try {
                    fn()
                } catch (e: IOException) {
                    Log.d(TAG, "$name: $e")
                    null
                } catch (e: RuntimeException) {
                    Log.w(TAG, "$name: unreadable answer: $e")
                    null
                }
            })
        }
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(PROVIDER_TIMEOUT_S + 2)
        val answers = futures.map { (_, f) ->
            try {
                f.get((deadline - System.nanoTime()).coerceAtLeast(0), TimeUnit.NANOSECONDS)
            } catch (_: Exception) {
                f.cancel(true)
                null
            }
        }
        return answers.firstOrNull { it != null && it.wordTimed }
            ?: answers.firstOrNull { it != null && (it.synced || it.instrumental) }
            ?: answers.firstOrNull { it != null && it.lines.isNotEmpty() }
    }

    private fun getJson(url: HttpUrl, accept404: Boolean = true): JSONObject? {
        http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
            if (accept404 && r.code == 404) return null
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            return JSONObject(r.body.string())
        }
    }

    // --- YouTube Music ------------------------------------------------------------------------

    private fun youtube(req: LyricsRequest): Lyrics? {
        val browseId = innerTube.lyricsBrowseId(req.videoId) ?: return null
        val timed = try { innerTube.lyricsTimed(browseId) } catch (_: IOException) { emptyList() }
        if (timed.isNotEmpty()) return Lyrics("YouTube Music", true, timed.map { (t, s) -> LyricLine(t, s) })
        val (text, footer) = innerTube.lyricsPlain(browseId) ?: return null
        return Lyrics(footer ?: "YouTube Music", false, text.lines().map { LyricLine(null, it) })
    }

    // --- Boidu (the Better Lyrics API): Apple's TTML with word timings, from its cache ---------

    /**
     * Without an API key Boidu answers only from its cache, keyed by title, artist, album and
     * length, and 401s a miss. A track may be cached with its album or without, so both forms.
     */
    private fun boidu(req: LyricsRequest): Lyrics? {
        val d = req.durationS ?: return null
        val albums = if (req.album != null) listOf(req.album, null) else listOf(null)
        for (album in albums) {
            val url = "https://lyrics-api.boidu.dev/getLyrics".toHttpUrl().newBuilder()
                .addQueryParameter("s", req.title)
                .addQueryParameter("a", req.artists)
                .addQueryParameter("d", d.toString())
                .apply { album?.let { addQueryParameter("al", it) } }
                .build()
            val body = http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
                if (r.code == 401 || r.code == 404) null
                else if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                else JSONObject(r.body.string())
            } ?: continue
            val ttml = listOf("ttml", "syncedLyrics", "lyrics", "lrc").firstNotNullOfOrNull { k ->
                body.optString(k).takeIf { it.isNotBlank() && it != "null" }
            } ?: return null
            return fromLines("Boidu", parseAny(ttml))
        }
        return null
    }

    // --- Unison: Better Lyrics' crowdsourced syncs, filed by video id (ODbL) -------------------

    private fun unison(req: LyricsRequest): Lyrics? {
        val url = "https://unison.betterlyrics.org/lyrics".toHttpUrl().newBuilder().addQueryParameter("v", req.videoId).build()
        val data = getJson(url)?.optJSONObject("data") ?: return null
        val text = data.optString("lyrics").takeIf { it.isNotBlank() } ?: return null
        // ODbL asks for attribution: say where it came from.
        val source = "Unison (Better Lyrics, ODbL)"
        return if (data.optString("format") == "plain") Lyrics(source, false, text.lines().map { LyricLine(null, it) })
        else fromLines(source, parseAny(text))
    }

    // --- LyricsPlus (YouLyPlus' backend): Apple Music lyrics as KPOE JSON ------------------------

    private fun lyricsPlus(req: LyricsRequest): Lyrics? {
        val title = searchTitle(req.title).ifEmpty { req.title }
        val url = "https://lyricsplus.binimum.org/v2/lyrics/get".toHttpUrl().newBuilder()
            .addQueryParameter("title", title)
            .addQueryParameter("artist", req.artists)
            .apply { req.album?.let { addQueryParameter("album", it) } }
            .apply { req.durationS?.let { addQueryParameter("duration", it.toString()) } }
            .build()
        val k = getJson(url) ?: return null
        // Its search strays to other songs: the length has to agree.
        val theirs = k.optJSONObject("metadata")?.optString("totalDuration")?.let(::parseTime)
        if (req.durationS != null && theirs != null && abs(req.durationS - theirs / 1000.0) > MATCH_TOLERANCE_S) return null
        val wordTimed = k.optString("type") == "Word"
        val arr = k.optJSONArray("lyrics") ?: return null
        val lines = (0 until arr.length()).mapNotNull { i ->
            val l = arr.optJSONObject(i) ?: return@mapNotNull null
            val t = l.optDouble("time", Double.NaN).takeIf { !it.isNaN() }?.toLong() ?: return@mapNotNull null
            val dur = l.optDouble("duration", 0.0).toLong()
            val syl = l.optJSONArray("syllabus")
            val words = if (wordTimed && syl != null && syl.length() > 0) {
                (0 until syl.length()).mapNotNull { j ->
                    val w = syl.optJSONObject(j) ?: return@mapNotNull null
                    val ws = w.optDouble("time").toLong()
                    LyricWord(w.optString("text"), ws, ws + w.optDouble("duration").toLong(), w.optBoolean("isBackground"))
                }
            } else null
            LyricLine(t, l.optString("text").trim(), t + dur, words)
        }
        return fromLines("LyricsPlus", lines)
    }

    // --- LRCLIB (https://lrclib.net/docs) -----------------------------------------------------

    /** The exact match, then the fuzzy search for synced lyrics, then whichever plain text either found. */
    private fun lrclib(req: LyricsRequest): Lyrics? {
        val exact = runCatching { lrclibGet(req) }.getOrNull()?.let(::lrclibLyrics)
        if (exact != null && (exact.synced || exact.instrumental)) return exact
        val searched = lrclibSearch(req)?.let(::lrclibLyrics)
        if (searched != null && searched.synced) return searched
        return exact ?: searched
    }

    private fun lrclibGet(req: LyricsRequest): JSONObject? = getJson(
        "$LRCLIB/get".toHttpUrl().newBuilder()
            .addQueryParameter("track_name", req.title)
            .addQueryParameter("artist_name", req.artists)
            .apply { req.album?.let { addQueryParameter("album_name", it) } }
            .apply { req.durationS?.let { addQueryParameter("duration", it.toString()) } }
            .build()
    )

    /** The fields first, then free text with YouTube's decorations off the title (needs a known length). */
    private fun lrclibSearch(req: LyricsRequest): JSONObject? {
        var hit = searchBy(req, listOf("track_name" to req.title, "artist_name" to req.artists))
        if (hit.hasSynced() || req.durationS == null) return hit
        val title = searchTitle(req.title)
        if (title.isEmpty()) return hit
        for (q in listOf("$title ${req.artists}", title)) {
            val free = searchBy(req, listOf("q" to q))
            if (free.hasSynced()) return free
            hit = hit ?: free
        }
        return hit
    }

    private fun searchBy(req: LyricsRequest, params: List<Pair<String, String>>): JSONObject? {
        val url = "$LRCLIB/search".toHttpUrl().newBuilder().apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val results = try {
            http.newCall(Request.Builder().url(url).header("User-Agent", UA).build()).execute().use { r ->
                if (!r.isSuccessful) return null
                JSONArray(r.body.string())
            }
        } catch (e: IOException) {
            return null
        }
        val all = (0 until results.length()).mapNotNull(results::optJSONObject)
        // Remixes and live takes sit next to the original: the length tells them apart.
        val near = req.durationS?.let { d -> all.filter { abs(it.optDouble("duration", -100.0) - d) <= MATCH_TOLERANCE_S } } ?: all
        return near.firstOrNull { it.hasSynced() } ?: near.firstOrNull()
    }

    private fun JSONObject?.hasSynced() = this?.optString("syncedLyrics").orEmpty().let { it.isNotBlank() && it != "null" }

    private fun lrclibLyrics(t: JSONObject): Lyrics? {
        if (t.optBoolean("instrumental")) return Lyrics("LRCLIB", false, emptyList(), instrumental = true)
        val synced = t.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" }?.let(::parseLrc)
        if (!synced.isNullOrEmpty()) return Lyrics("LRCLIB", true, synced)
        val plain = t.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" } ?: return null
        return Lyrics("LRCLIB", false, plain.lines().map { LyricLine(null, it) })
    }

    companion object {
        private const val TAG = "Lyrics"
        private const val LRCLIB = "https://lrclib.net/api"
        private const val PROVIDER_TIMEOUT_S = 6L
        private const val MATCH_TOLERANCE_S = 5.0
        /** The lyrics services ask integrations to say who they are. */
        private const val UA = "Lune Player (Android TV music player, based on Limusic: https://github.com/SimoHypers/limusic)"

        private fun fromLines(source: String, lines: List<LyricLine>): Lyrics? {
            val kept = lines.filter { it.text.isNotBlank() || it.timeMs != null }
            if (kept.isEmpty()) return null
            return Lyrics(source, kept.any { it.timeMs != null }, kept)
        }

        /** TTML (Boidu, Unison), else LRC / enhanced LRC. */
        fun parseAny(text: String): List<LyricLine> {
            val t = text.trim()
            if (t.startsWith("<") || t.contains("<tt") || t.contains("<p ")) parseTtml(t).takeIf { it.isNotEmpty() }?.let { return it }
            return parseLrc(t)
        }

        // --- LRC and enhanced LRC (`<mm:ss.xx>` before each word) -----------------------------

        private val LRC_TIME = Regex("""\[(\d+):(\d+(?:\.\d+)?)]""")
        private val ELRC_WORD = Regex("""<(\d+):(\d+(?:\.\d+)?)>""")

        private fun stamp(min: String, sec: String) = min.toLong() * 60_000 + (sec.toDouble() * 1000).toLong()

        fun parseLrc(lrc: String): List<LyricLine> {
            val out = mutableListOf<LyricLine>()
            for (raw in lrc.lines()) {
                val stamps = LRC_TIME.findAll(raw).toList()
                if (stamps.isEmpty()) continue
                val body = raw.substring(stamps.last().range.last + 1)
                val words = enhancedWords(body)
                val text = ELRC_WORD.replace(body, "").trim()
                for (m in stamps) out += LyricLine(stamp(m.groupValues[1], m.groupValues[2]), text, words = words)
            }
            return out.sortedBy { it.timeMs }
        }

        /** `<00:12.30>Hold <00:12.80>the <00:13.10>line<00:13.90>` → words; null without word stamps. */
        private fun enhancedWords(body: String): List<LyricWord>? {
            val marks = ELRC_WORD.findAll(body).toList()
            if (marks.size < 2) return null
            val words = mutableListOf<LyricWord>()
            for (i in marks.indices) {
                val start = stamp(marks[i].groupValues[1], marks[i].groupValues[2])
                val textEnd = if (i + 1 < marks.size) marks[i + 1].range.first else body.length
                val text = body.substring(marks[i].range.last + 1, textEnd)
                if (text.isBlank()) continue
                val end = if (i + 1 < marks.size) stamp(marks[i + 1].groupValues[1], marks[i + 1].groupValues[2]) else start + 500
                words += LyricWord(text, start, end)
            }
            return words.takeIf { it.isNotEmpty() }
        }

        // --- TTML (Apple's dialect, as Boidu and Unison serve it) -----------------------------

        private val P_TAG = Regex("""<p\b([^>]*)>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
        private val TOKEN = Regex("""<span\b([^>]*)>|</span>|<[^>]+>|[^<]+""")

        /**
         * Each `<p begin end>` a line; each timed `<span begin end>` in it a word. Text between spans
         * (the spaces) joins the word before it. Apple wraps background vocals in a
         * `<span ttm:role="x-bg">` around timed spans of their own.
         */
        fun parseTtml(xml: String): List<LyricLine> {
            val lines = mutableListOf<LyricLine>()
            for (p in P_TAG.findAll(xml)) {
                val attrs = p.groupValues[1]
                val begin = attr(attrs, "begin")?.let(::parseTime)
                val end = attr(attrs, "end")?.let(::parseTime)
                val words = mutableListOf<LyricWord>()
                val text = StringBuilder()
                // Per open span: whether it is (inside) a background vocal.
                val stack = ArrayDeque<Boolean>()
                var pending: Triple<Long, Long, Boolean>? = null
                var pendingText = StringBuilder()
                fun flush() {
                    val pd = pending ?: return
                    if (pendingText.isNotBlank()) words += LyricWord(pendingText.toString(), pd.first, pd.second, pd.third)
                    pending = null
                    pendingText = StringBuilder()
                }
                for (tok in TOKEN.findAll(p.groupValues[2])) {
                    val s = tok.value
                    when {
                        s.startsWith("<span") -> {
                            val a = tok.groupValues[1]
                            val bg = (stack.lastOrNull() ?: false) || attr(a, "ttm:role") == "x-bg" || attr(a, "role") == "x-bg"
                            val wb = attr(a, "begin")?.let(::parseTime)
                            val we = attr(a, "end")?.let(::parseTime)
                            if (wb != null && we != null) {
                                flush()
                                pending = Triple(wb, we, bg)
                            }
                            stack.addLast(bg)
                        }
                        s == "</span>" -> stack.removeLastOrNull()
                        s.startsWith("<") -> {}
                        else -> {
                            val decoded = decode(s)
                            text.append(decoded)
                            if (pending != null) pendingText.append(decoded)
                            else words.lastOrNull()?.let { last -> words[words.size - 1] = last.copy(text = last.text + decoded) }
                        }
                    }
                }
                flush()
                val lineText = text.toString().replace(Regex("\\s+"), " ").trim()
                if (lineText.isEmpty() && begin == null) continue
                lines += LyricLine(begin ?: words.firstOrNull()?.startMs, lineText, end, words.takeIf { it.isNotEmpty() })
            }
            return lines.sortedBy { it.timeMs ?: 0 }
        }

        private fun attr(attrs: String, name: String): String? =
            Regex("""(?:^|\s)${Regex.escape(name)}\s*=\s*["']([^"']*)["']""").find(attrs)?.groupValues?.get(1)

        private fun decode(s: String) = s
            .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
            .replace(Regex("&#x([0-9a-fA-F]+);")) { it.groupValues[1].toInt(16).toChar().toString() }
            .replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&")

        /** TTML clock values: `12.3s`, `450ms`, `1:02.5`, `0:01:02.500`, plain seconds. */
        fun parseTime(raw: String): Long? {
            val s = raw.trim()
            if (s.endsWith("ms")) return s.dropLast(2).toDoubleOrNull()?.toLong()
            if (s.endsWith("s")) return s.dropLast(1).toDoubleOrNull()?.let { (it * 1000).toLong() }
            val parts = s.split(':')
            return when (parts.size) {
                3 -> {
                    val h = parts[0].toLongOrNull() ?: return null
                    val m = parts[1].toLongOrNull() ?: return null
                    val sec = parts[2].toDoubleOrNull() ?: return null
                    (h * 3600 + m * 60) * 1000 + (sec * 1000).toLong()
                }
                2 -> {
                    val m = parts[0].toLongOrNull() ?: return null
                    val sec = parts[1].toDoubleOrNull() ?: return null
                    m * 60_000 + (sec * 1000).toLong()
                }
                else -> s.toDoubleOrNull()?.let { (it * 1000).toLong() }
            }
        }

        /** A YouTube title without the parts no lyrics catalogue files songs under. */
        fun searchTitle(title: String): String {
            val head = title.substringBefore('|')
            val sb = StringBuilder()
            var depth = 0
            for (c in head) {
                when (c) {
                    '(', '[', '【', '（' -> depth++
                    ')', ']', '】', '）' -> depth = (depth - 1).coerceAtLeast(0)
                    else -> if (depth == 0) sb.append(c)
                }
            }
            return sb.toString().replace(Regex("\\s+"), " ").trim()
        }
    }
}
