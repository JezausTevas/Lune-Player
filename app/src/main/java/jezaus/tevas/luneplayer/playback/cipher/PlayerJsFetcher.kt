/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * src-tauri/src/cipher/fetcher.rs.
 */
package jezaus.tevas.luneplayer.playback.cipher

import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException

/** YouTube's `player.js` plus the hash that pins it. */
class PlayerJs(val hash: String, val js: String)

/** `iframe_api` → player hash → `base.js`, disk-cached for six hours. */
class PlayerJsFetcher(private val http: OkHttpClient, cacheRoot: File) {

    private val cacheDir = File(cacheRoot, "cipher_cache").apply { mkdirs() }

    fun fetch(): PlayerJs {
        val hash = currentHash()
        val cached = File(cacheDir, "player_$hash.js")
        if (cached.isFile && System.currentTimeMillis() - cached.lastModified() < CACHE_TTL_MS) {
            return PlayerJs(hash, cached.readText())
        }
        val js = get("https://www.youtube.com/s/player/$hash/player_ias.vflset/en_GB/base.js")
        cacheDir.listFiles { f -> f.name.startsWith("player_") && f.name.endsWith(".js") }?.forEach { it.delete() }
        cached.writeText(js)
        Log.i(TAG, "fetched player.js $hash (${js.length} chars)")
        return PlayerJs(hash, js)
    }

    /** Drop the cached player so the next [fetch] downloads it again (self-heal after a 403). */
    fun invalidate() {
        cacheDir.listFiles { f -> f.name.startsWith("player_") }?.forEach { it.delete() }
    }

    private fun currentHash(): String {
        val body = get(IFRAME_API)
        return HASH_RE.find(body)?.groupValues?.get(1) ?: throw IOException("no player hash in iframe_api")
    }

    /** Both requests decide what YouTube serves by User-Agent, so they go out as the desktop web player. */
    private fun get(url: String): String {
        val req = Request.Builder().url(url).header("User-Agent", WEB_UA).build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("GET $url: HTTP ${resp.code}")
            return resp.body.string()
        }
    }

    companion object {
        private const val TAG = "PlayerJsFetcher"
        private const val IFRAME_API = "https://www.youtube.com/iframe_api"
        private const val CACHE_TTL_MS = 6 * 60 * 60 * 1000L
        const val WEB_UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

        /** The URL in iframe_api has escaped slashes: `...\/s\/player\/<hash>\/www-widgetapi...`. */
        private val HASH_RE = Regex("""player\\?/([0-9A-Za-z_-]+)\\?/""")
        private val STS_RE = Regex("""(?:signatureTimestamp|sts)"?\s*[:=]\s*(\d{4,})""")

        fun extractSts(js: String): Int? = STS_RE.find(js)?.groupValues?.get(1)?.toIntOrNull()
    }
}
