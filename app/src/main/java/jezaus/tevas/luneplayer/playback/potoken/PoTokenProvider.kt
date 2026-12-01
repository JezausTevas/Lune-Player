/*
 * Lune Player — remote music player for Android TV.
 * Ported from NewPipe (https://github.com/TeamNewPipe/NewPipe), GPL-3.0-or-later:
 * app/src/main/java/org/schabi/newpipe/util/potoken/PoTokenProviderImpl.kt.
 */
package jezaus.tevas.luneplayer.playback.potoken

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import okhttp3.OkHttpClient

/**
 * The two PoTokens a web client's playback needs (yt-dlp's model, as NewPipe uses it):
 * - [player], bound to the videoId, goes in the `/player` request body;
 * - [streaming], bound to the session's visitorData, goes on every stream URL as `&pot=`.
 * Both only hold for requests made with that same [visitorData].
 */
data class PoTokens(val player: String, val streaming: String, val visitorData: String)

class PoTokenProvider(
    private val context: Context,
    private val http: OkHttpClient,
    /** The visitorData every InnerTube request carries. */
    private val visitorData: () -> String?,
) {
    private val lock = Any()
    private var generator: PoTokenGenerator? = null
    private var generatorVisitorData: String? = null
    private var streamingPot: String? = null

    /** Set when this device's WebView can't run BotGuard at all; then stop trying. */
    @Volatile private var unsupported = false

    /** Tokens for [videoId], or null when none can be made (playback then tries without). Blocking. */
    fun forVideo(videoId: String): PoTokens? {
        if (unsupported) return null
        return try {
            tokens(videoId, forceRecreate = false)
        } catch (e: Exception) {
            Log.w(TAG, "PoToken for $videoId failed, retrying with a fresh BotGuard: $e")
            try {
                tokens(videoId, forceRecreate = true)
            } catch (e2: Exception) {
                Log.w(TAG, "PoToken unavailable: $e2")
                if (e2.message?.contains("WebView can't run BotGuard") == true) unsupported = true
                null
            }
        }
    }

    private fun tokens(videoId: String, forceRecreate: Boolean): PoTokens {
        val vd = visitorData() ?: throw PoTokenException("no visitorData")
        val (gen, streaming) = synchronized(lock) {
            val current = generator
            if (current == null || forceRecreate || current.isExpired || generatorVisitorData != vd) {
                current?.let { old -> Handler(Looper.getMainLooper()).post { old.close() } }
                // Re-roll BotGuard until its integrity token is the short class googlevideo honours
                // (Limusic: the class is decided per bootstrap, and the length tells it up front).
                var fresh = PoTokenGenerator.create(context, http)
                val sizes = mutableListOf<Int>()
                for (attempt in 1..MAX_BOOTSTRAPS) {
                    fresh.mint(vd) // waits for BotGuard to be ready
                    sizes += fresh.integrityTokenSize
                    if (fresh.integrityTokenSize <= SHORT_CLASS_MAX || attempt == MAX_BOOTSTRAPS) break
                    val old = fresh
                    Handler(Looper.getMainLooper()).post { old.close() }
                    fresh = PoTokenGenerator.create(context, http)
                }
                Log.i(TAG, "BotGuard integrity token sizes over ${sizes.size} bootstrap(s): $sizes")
                generator = fresh
                generatorVisitorData = vd
                // The streaming token must be minted once, before any player token (NewPipe).
                streamingPot = fresh.mint(vd)
            }
            generator!! to streamingPot!!
        }
        return PoTokens(player = gen.mint(videoId), streaming = streaming, visitorData = vd)
    }

    companion object {
        private const val TAG = "PoTokenProvider"
        private const val MAX_BOOTSTRAPS = 8
        /** Limusic: honoured tokens come from 62–64-byte integrity tokens, rejected ones from 66–68. */
        private const val SHORT_CLASS_MAX = 64
    }
}
