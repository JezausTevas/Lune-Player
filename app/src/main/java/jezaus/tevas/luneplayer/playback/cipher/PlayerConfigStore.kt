/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * src-tauri/src/cipher/config.rs.
 */
package jezaus.tevas.luneplayer.playback.cipher

import android.os.SystemClock
import android.util.Log
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File

/**
 * One player's decipher recipe. Static regex extraction is dead on the 2025+ VM-dispatch players,
 * so community registries publish, per player hash, a JS *expression* to evaluate inside
 * player.js's own closure: `sig` like `Yo(2,7910,INPUT)` and the player's URL class `nClass`.
 */
data class PlayerConfig(val sts: Int?, val sigExpr: String, val nClass: String)

/** The registries Limusic and Metrolist read, merged; refreshed at most once per cooldown. */
class PlayerConfigStore(private val http: OkHttpClient, cacheRoot: File) {

    private val cacheFile = File(File(cacheRoot, "cipher_cache").apply { mkdirs() }, "player_configs.json")
    private val entries = HashMap<String, PlayerConfig>()
    private var lastRefresh = 0L

    /** Bumped whenever the table changes, so the cipher webview knows to rebuild. */
    @Volatile var epoch = 0L
        private set

    init {
        if (cacheFile.isFile) synchronized(entries) { entries.putAll(parseTable(cacheFile.readText())) }
    }

    fun get(hash: String): PlayerConfig? = synchronized(entries) { entries[hash] }

    /** Re-fetch both registries, rate-limited. True when the table changed. */
    fun refreshRateLimited(force: Boolean = false): Boolean {
        synchronized(this) {
            val now = SystemClock.elapsedRealtime()
            if (!force && lastRefresh != 0L && now - lastRefresh < REFRESH_COOLDOWN_MS) return false
            lastRefresh = now
        }
        val incoming = HashMap<String, PlayerConfig>()
        for (url in REGISTRY_URLS) {
            try {
                http.newCall(Request.Builder().url(url).build()).execute().use { resp ->
                    if (resp.isSuccessful) incoming.putAll(parseTable(resp.body.string()))
                    else Log.d(TAG, "registry $url: HTTP ${resp.code}")
                }
            } catch (e: Exception) {
                Log.d(TAG, "registry $url failed: $e")
            }
        }
        if (incoming.isEmpty()) return false
        val changed = synchronized(entries) {
            val changed = incoming.any { (k, v) -> entries[k] != v }
            entries.putAll(incoming)
            if (changed) cacheFile.writeText(serialize(entries))
            changed
        }
        if (changed) {
            epoch++
            Log.i(TAG, "player config table updated (${incoming.size} entries)")
        }
        return changed
    }

    companion object {
        private const val TAG = "PlayerConfigStore"
        private const val REFRESH_COOLDOWN_MS = 5 * 60 * 1000L
        private val REGISTRY_URLS = listOf(
            "https://raw.githubusercontent.com/ZemerTeam/zemer-cipher/master/library/src/main/assets/player_configs.json",
            "https://raw.githubusercontent.com/MetrolistGroup/faraday/master/registry/player_configs.json",
        )

        // These strings are spliced into JS that runs in the webview: anything that is not exactly
        // `name(int,int,INPUT)` / a bare identifier is a code-injection vector and is dropped.
        private val SIG_RE = Regex("""^[A-Za-z0-9_$]{1,8}\(\d+,\d+,INPUT\)$""")
        private val NCLASS_RE = Regex("""^[A-Za-z0-9_$]{1,8}$""")

        fun parseTable(json: String): Map<String, PlayerConfig> {
            val out = HashMap<String, PlayerConfig>()
            val players = try { JSONObject(json).optJSONObject("players") } catch (e: Exception) { null } ?: return out
            for (hash in players.keys()) {
                val e = players.optJSONObject(hash) ?: continue
                val sig = e.optString("sig")
                val nClass = e.optString("nClass")
                if (!SIG_RE.matches(sig) || !NCLASS_RE.matches(nClass)) {
                    Log.w(TAG, "rejecting malformed config for $hash")
                    continue
                }
                val cfg = PlayerConfig(if (e.has("sts")) e.optInt("sts") else null, sig, nClass)
                out[hash] = cfg
                val aliases = e.optJSONArray("aliases")
                if (aliases != null) for (i in 0 until aliases.length()) out[aliases.optString(i)] = cfg
            }
            return out
        }

        private fun serialize(entries: Map<String, PlayerConfig>): String {
            val players = JSONObject()
            for ((hash, c) in entries) {
                players.put(hash, JSONObject().put("sig", c.sigExpr).put("nClass", c.nClass).apply {
                    c.sts?.let { put("sts", it) }
                })
            }
            return JSONObject().put("schemaVersion", 1).put("players", players).toString()
        }
    }
}
