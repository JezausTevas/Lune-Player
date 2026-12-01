/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * src-tauri/src/cipher/mod.rs, extractor.rs and the harness in webview.rs.
 */
package jezaus.tevas.luneplayer.playback.cipher

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import okhttp3.OkHttpClient
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.net.URLDecoder
import java.net.URLEncoder
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Deciphers web-client stream URLs by running YouTube's own `player.js` in a hidden WebView.
 *
 * The registry config names the entry points; they live inside player.js's IIFE closure, so the
 * exports are spliced in just before `})(_yt_player);`. Every public method degrades gracefully:
 * a failure yields `null` / the URL unchanged and the resolver falls through to the next client.
 *
 * Blocking API: call from background threads only (ExoPlayer's loader threads), never the main thread.
 */
class CipherRuntime(context: Context, http: OkHttpClient) {

    private val appContext = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val fetcher = PlayerJsFetcher(http, appContext.cacheDir)
    private val configs = PlayerConfigStore(http, appContext.filesDir)

    private class Loaded(
        val hash: String,
        val sts: Int?,
        val epoch: Long,
        val webView: WebView?,
        val sigOk: Boolean,
        val nOk: Boolean,
        val at: Long,
        /** The WebView question is settled: built, or impossible for this player. */
        val complete: Boolean,
    )

    @Volatile private var loaded: Loaded? = null
    private var lastHeal = 0L
    private val buildLock = Any()
    private val builder = Executors.newSingleThreadExecutor { r -> Thread(r, "cipher-build") }

    /** STS for `/player`; needs only analysis, never the WebView. */
    fun signatureTimestamp(): Int? = runCatching { ensure(wantWebView = false).sts }
        .onFailure { Log.w(TAG, "STS unavailable: $it") }.getOrNull()

    /** `signatureCipher` query string → signed stream URL, or null. */
    fun decipher(signatureCipher: String): String? {
        val parts = parseQuery(signatureCipher)
        val s = parts["s"] ?: return null
        val base = parts["url"] ?: return null
        val sp = parts["sp"] ?: "signature"
        val l = runCatching { ensure(wantWebView = true) }
            .onFailure { Log.w(TAG, "cipher runtime unavailable", it) }.getOrNull() ?: return null
        if (!l.sigOk || l.webView == null) {
            Log.w(TAG, "no signature function for player ${l.hash}")
            return null
        }
        val sig = eval(l.webView, "(function(){try{return String(window._cipherSigFunc(${jsString(s)}));}catch(e){return null;}})()")
            as? String ?: return null
        if (sig.isEmpty() || sig == "null") return null
        val sep = if (base.contains('?')) '&' else '?'
        return "$base$sep$sp=${URLEncoder.encode(sig, "UTF-8")}"
    }

    /** Solve the `n` throttling challenge; returns [url] unchanged on any failure. */
    fun transformN(url: String): String {
        val m = N_RE.find(url) ?: return url
        val group = m.groups[1] ?: return url
        val l = runCatching { ensure(wantWebView = true) }.getOrNull() ?: return url
        if (!l.nOk || l.webView == null) return url
        val n = URLDecoder.decode(group.value, "UTF-8")
        val out = eval(l.webView, "(function(){try{return String(window._nTransformFunc(${jsString(n)}));}catch(e){return null;}})()")
            as? String ?: return url
        if (out.isEmpty() || out == n || out == "null") return url
        return url.replaceRange(group.range, URLEncoder.encode(out, "UTF-8"))
    }

    /**
     * A deciphered URL was refused: re-check the registries and re-fetch player.js next time. At
     * most once per [HEAL_COOLDOWN_MS]: a refusal can be about the track, not the cipher, and a
     * rebuild per refused track would churn a whole web process for nothing (Limusic `claim_heal`).
     */
    fun onStreamRejected() {
        synchronized(this) {
            val now = SystemClock.elapsedRealtime()
            if (lastHeal != 0L && now - lastHeal < HEAL_COOLDOWN_MS) return
            lastHeal = now
        }
        configs.refreshRateLimited()
        fetcher.invalidate()
        synchronized(buildLock) {
            loaded?.webView?.let(::destroy)
            loaded = null
        }
    }

    // --- analysis & webview -------------------------------------------------------------------

    private fun usable(l: Loaded?, wantWebView: Boolean) = l != null && fresh(l) && (!wantWebView || l.complete)

    /**
     * Builds run on their own thread: ExoPlayer interrupts a loader thread it no longer needs, and
     * an interrupted build would leave a half-made WebView behind. The caller just stops waiting.
     */
    private fun ensure(wantWebView: Boolean): Loaded {
        loaded?.let { if (usable(it, wantWebView)) return it }
        return builder.submit(Callable { ensureLocked(wantWebView) }).get(BUILD_TIMEOUT_S, TimeUnit.SECONDS)
    }

    private fun ensureLocked(wantWebView: Boolean): Loaded {
        synchronized(buildLock) {
            loaded?.let { if (usable(it, wantWebView)) return it }
            val player = fetcher.fetch()
            var cfg = configs.get(player.hash)
            if (cfg == null && configs.refreshRateLimited()) cfg = configs.get(player.hash)
            val sts = cfg?.sts ?: PlayerJsFetcher.extractSts(player.js)
            val now = SystemClock.elapsedRealtime()
            loaded?.webView?.let(::destroy)
            if (cfg == null) {
                // Nothing to splice in, so a WebView could only prove what we already know.
                Log.i(TAG, "no registry config for player ${player.hash}; deciphering unavailable")
                return Loaded(player.hash, sts, configs.epoch, null, false, false, now, complete = true).also { loaded = it }
            }
            if (!wantWebView) {
                // STS callers never pay for a web process; the first decipher builds it.
                return Loaded(player.hash, sts, configs.epoch, null, false, false, now, complete = false).also { loaded = it }
            }
            val (wv, sigOk, nOk) = build(injection(player.js, cfg))
            Log.i(TAG, "player ${player.hash}: sts=$sts sig=$sigOk n=$nOk")
            val keep = if (sigOk || nOk) wv else wv?.let { destroy(it); null }
            return Loaded(player.hash, sts, configs.epoch, keep, sigOk, nOk, now, complete = true).also { loaded = it }
        }
    }

    /** Player.js rotates; re-check the hash at most every [RECHECK_MS], and on a config change. */
    private fun fresh(l: Loaded) = l.epoch == configs.epoch && SystemClock.elapsedRealtime() - l.at < RECHECK_MS

    /** Turn player.js into a self-exporting script (Limusic `build_injection`). */
    private fun injection(js: String, cfg: PlayerConfig): String {
        val sigCall = cfg.sigExpr.replace("INPUT", "s")
        val exports = ";try{window._cipherSigFunc=function(s){try{return $sigCall;}catch(e){return null;}};}catch(e){}" +
            "try{window._nTransformFunc=function(n){try{" +
            "var u=new g.${cfg.nClass}('https://x.googlevideo.com/videoplayback?n='+n,true);" +
            "var t=u.get('n');return(t&&t!==n)?t:n;}catch(e){return n;}};}catch(e){}" + IIFE_TAIL
        val idx = js.lastIndexOf(IIFE_TAIL)
        return if (idx >= 0) js.substring(0, idx) + exports + js.substring(idx + IIFE_TAIL.length) else "$js\n$exports"
    }

    /** Build the hidden WebView, load the harness + injected player, run discovery. */
    @SuppressLint("SetJavaScriptEnabled")
    private fun build(injectedJs: String): Triple<WebView?, Boolean, Boolean> {
        val playerBytes = injectedJs.toByteArray()
        val webRef = AtomicReference<WebView?>()
        val pageDone = CountDownLatch(1)
        main.post {
            try {
                val wv = WebView(appContext)
                wv.settings.javaScriptEnabled = true
                wv.settings.domStorageEnabled = true
                wv.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        Log.d(TAG, "js ${m.messageLevel()}: ${m.message().take(300)} (${m.sourceId().takeLast(40)}:${m.lineNumber()})")
                        return true
                    }
                }
                wv.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse {
                        if (request.url.host == HARNESS_HOST) when (request.url.path) {
                            "/", "/index.html" ->
                                return WebResourceResponse("text/html", "utf-8", ByteArrayInputStream(HARNESS_HTML.toByteArray()))
                            "/player.js" -> {
                                Log.d(TAG, "serving player.js (${playerBytes.size} bytes)")
                                return WebResourceResponse("text/javascript", "utf-8", ByteArrayInputStream(playerBytes))
                            }
                        }
                        // Nothing else may load: the harness needs no network.
                        Log.d(TAG, "blocked harness request ${request.url}")
                        return WebResourceResponse("text/plain", "utf-8", 404, "Not Found", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                    }

                    override fun onPageFinished(view: WebView, url: String) {
                        pageDone.countDown()
                    }
                }
                webRef.set(wv)
                // Served by the interceptor above: a real https origin, and nothing touches the network.
                wv.loadUrl("https://$HARNESS_HOST/")
            } catch (t: Throwable) {
                Log.e(TAG, "cipher WebView unavailable", t)
                pageDone.countDown()
            }
        }
        if (!pageDone.await(LOAD_TIMEOUT_S, TimeUnit.SECONDS)) Log.w(TAG, "harness load timed out")
        val wv = webRef.get() ?: return Triple(null, false, false)
        val deadline = SystemClock.elapsedRealtime() + LOAD_TIMEOUT_S * 1000
        while (eval(wv, "window.__cipher_loaded===true") != true && SystemClock.elapsedRealtime() < deadline) {
            Thread.sleep(100)
        }
        val diag = eval(wv, "JSON.stringify({rs:document.readyState,href:location.href,loaded:window.__cipher_loaded," +
            "yt:typeof window._yt_player,ytKeys:Object.keys(window._yt_player||{}).length,sig:typeof window._cipherSigFunc," +
            "n:typeof window._nTransformFunc,err:window.__jserr,scripts:document.scripts.length})")
        Log.d(TAG, "harness state: $diag")
        val sigOk = eval(wv, "window.__sig_ok===true") == true
        val nOk = eval(wv, "window.__n_ok===true") == true
        return Triple(wv, sigOk, nOk)
    }

    /** Evaluate [js] in [wv] and wait for its JSON result. */
    private fun eval(wv: WebView, js: String): Any? {
        check(Looper.myLooper() != Looper.getMainLooper()) { "CipherRuntime must not block the main thread" }
        val result = AtomicReference<String?>()
        val done = CountDownLatch(1)
        main.post {
            try {
                wv.evaluateJavascript(js) { r -> result.set(r); done.countDown() }
            } catch (t: Throwable) {
                done.countDown()
            }
        }
        if (!done.await(CALL_TIMEOUT_S, TimeUnit.SECONDS)) return null
        val raw = result.get() ?: return null
        return runCatching { JSONArray("[$raw]").opt(0) }.getOrNull()?.takeIf { it != JSONObject.NULL }
    }

    private fun destroy(wv: WebView) = main.post { runCatching { wv.destroy() } }

    companion object {
        private const val TAG = "CipherRuntime"
        private const val HARNESS_HOST = "lune-cipher.invalid"
        private const val IIFE_TAIL = "})(_yt_player);"
        private const val LOAD_TIMEOUT_S = 20L
        private const val BUILD_TIMEOUT_S = 60L
        private const val HEAL_COOLDOWN_MS = 5 * 60 * 1000L
        private const val CALL_TIMEOUT_S = 5L
        private const val RECHECK_MS = 60 * 60 * 1000L
        private val N_RE = Regex("""[?&]n=([^&]+)""")

        /**
         * The harness document: `_yt_player` is the IIFE argument player.js expects; the error
         * hooks surface load failures; discovery proves the exports work on a probe input.
         */
        private val HARNESS_HTML = """
            <!doctype html><html><head><meta charset="utf-8"></head><body>
            <script>
            window.__jserr=null;window._yt_player=window._yt_player||{};
            window.addEventListener('error',function(e){window.__jserr=String((e&&e.message)||e);});
            </script>
            <script src="/player.js"></script>
            <script>
            (function(){
              var t="grut12Abc_-";
              function ok(s){return typeof s==='string'&&/^[A-Za-z0-9_-]+${'$'}/.test(s)&&s!==t;}
              window.__n_ok=false;window.__sig_ok=false;
              try{window.__n_ok=(typeof window._nTransformFunc==='function'&&ok(window._nTransformFunc(t)));}catch(e){}
              try{window.__sig_ok=(typeof window._cipherSigFunc==='function'&&typeof window._cipherSigFunc(t)==='string');}catch(e){}
              window.__cipher_loaded=true;
            })();
            </script></body></html>
        """.trimIndent()

        private fun jsString(s: String) = JSONObject.quote(s)

        private fun parseQuery(q: String): Map<String, String> = q.split('&').mapNotNull {
            val i = it.indexOf('=')
            if (i <= 0) null else it.substring(0, i) to URLDecoder.decode(it.substring(i + 1), "UTF-8")
        }.toMap()
    }
}
