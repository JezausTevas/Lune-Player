/*
 * Lune Player — remote music player for Android TV.
 * Ported from NewPipe (https://github.com/TeamNewPipe/NewPipe), GPL-3.0-or-later:
 * app/src/main/java/org/schabi/newpipe/util/potoken/PoTokenWebView.kt and JavaScriptUtil.kt.
 */
package jezaus.tevas.luneplayer.playback.potoken

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class PoTokenException(message: String) : IOException(message)

/**
 * Runs YouTube's BotGuard in a hidden WebView and mints PoTokens from it: the challenge comes from
 * `jnn/v1/Create`, BotGuard's answer is exchanged at `jnn/v1/GenerateIT` for an integrity token,
 * and the minter BotGuard leaves behind turns an identifier (a videoId or the visitorData) into a
 * token. Blocking API for background threads; one instance lives until it expires.
 */
class PoTokenGenerator private constructor(
    private val context: Context,
    private val http: OkHttpClient,
) {
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "potoken-io") }
    private lateinit var webView: WebView
    private val ready = CompletableFuture<Unit>()
    private val pending = ConcurrentHashMap<String, CompletableFuture<String>>()
    @Volatile private var expiresAtElapsed = 0L

    /**
     * Byte length of the integrity token. Limusic measured that googlevideo honours tokens minted
     * from the short class (62, later 64 bytes) and rejects the long one (66, later 68).
     */
    @Volatile var integrityTokenSize = 0
        private set

    val isExpired: Boolean get() = SystemClock.elapsedRealtime() >= expiresAtElapsed

    // --- initialization -----------------------------------------------------------------------

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    private fun start() {
        val html = context.assets.open("po_token.html").bufferedReader().use { it.readText() }
        main.post {
            try {
                webView = WebView(context.applicationContext)
                webView.settings.javaScriptEnabled = true
                webView.settings.userAgentString = USER_AGENT
                webView.settings.blockNetworkLoads = true // BotGuard needs no network: we fetch for it
                webView.addJavascriptInterface(Bridge(), JS_INTERFACE)
                webView.webChromeClient = object : WebChromeClient() {
                    override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                        if (m.message().contains("Uncaught")) {
                            // Everything that can fail is guarded, so this is a WebView too old for the code.
                            fail(PoTokenException("WebView can't run BotGuard: ${m.message()} (${m.lineNumber()})"))
                        }
                        return super.onConsoleMessage(m)
                    }
                }
                webView.loadDataWithBaseURL(
                    "https://www.youtube.com",
                    html.replaceFirst("</script>", "\n$JS_INTERFACE.downloadAndRunBotguard()</script>"),
                    "text/html", "utf-8", null,
                )
            } catch (t: Throwable) {
                fail(t)
            }
        }
    }

    private inner class Bridge {
        @JavascriptInterface
        fun downloadAndRunBotguard() {
            io.execute {
                try {
                    val challenge = parseChallengeData(botguardRequest(CREATE_URL, "[ \"$REQUEST_KEY\" ]"))
                    main.post {
                        webView.evaluateJavascript(
                            """try {
                                data = $challenge
                                runBotGuard(data).then(function (result) {
                                    this.webPoSignalOutput = result.webPoSignalOutput
                                    $JS_INTERFACE.onRunBotguardResult(result.botguardResponse)
                                }, function (error) {
                                    $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                                })
                            } catch (error) {
                                $JS_INTERFACE.onJsInitializationError(error + "\n" + error.stack)
                            }""",
                            null,
                        )
                    }
                } catch (t: Throwable) {
                    fail(t)
                }
            }
        }

        @JavascriptInterface
        fun onJsInitializationError(error: String) = fail(PoTokenException("BotGuard failed: ${error.take(300)}"))

        @JavascriptInterface
        fun onRunBotguardResult(botguardResponse: String) {
            io.execute {
                try {
                    val raw = botguardRequest(GENERATE_IT_URL, "[ \"$REQUEST_KEY\", \"$botguardResponse\" ]")
                    val data = JSONArray(raw)
                    val itBytes = decodeYoutubeBase64(data.getString(0))
                    integrityTokenSize = itBytes.size
                    val integrityToken = newUint8Array(itBytes)
                    val ttlS = data.optLong(1, 3600)
                    // Ten minutes of margin, as NewPipe does.
                    expiresAtElapsed = SystemClock.elapsedRealtime() + (ttlS - 600).coerceAtLeast(60) * 1000
                    main.post {
                        webView.evaluateJavascript("this.integrityToken = $integrityToken") {
                            Log.i(TAG, "BotGuard ready (integrity token ${itBytes.size} bytes, valid ${ttlS}s)")
                            ready.complete(Unit)
                        }
                    }
                } catch (t: Throwable) {
                    fail(t)
                }
            }
        }

        @JavascriptInterface
        fun onObtainPoTokenResult(identifier: String, poTokenU8: String) {
            val f = pending.remove(identifier) ?: return
            try {
                f.complete(u8ToBase64(poTokenU8))
            } catch (t: Throwable) {
                f.completeExceptionally(t)
            }
        }

        @JavascriptInterface
        fun onObtainPoTokenError(identifier: String, error: String) {
            pending.remove(identifier)?.completeExceptionally(PoTokenException("mint failed: ${error.take(300)}"))
        }
    }

    private fun fail(t: Throwable) {
        Log.w(TAG, "PoToken generator failed: $t")
        ready.completeExceptionally(t)
        pending.values.forEach { it.completeExceptionally(t) }
        pending.clear()
    }

    private fun botguardRequest(url: String, body: String): String {
        val req = Request.Builder().url(url)
            .post(body.toRequestBody("application/json+protobuf".toMediaType()))
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json")
            .header("x-goog-api-key", GOOGLE_API_KEY)
            .header("x-user-agent", "grpc-web-javascript/0.1")
            .build()
        http.newCall(req).execute().use { r ->
            if (r.code != 200) throw PoTokenException("$url: HTTP ${r.code}")
            return r.body.string()
        }
    }

    // --- minting ------------------------------------------------------------------------------

    /** A PoToken bound to [identifier] (a videoId, or the visitorData). Blocking. */
    fun mint(identifier: String): String {
        ready.get(INIT_TIMEOUT_S, TimeUnit.SECONDS)
        val f = CompletableFuture<String>()
        pending[identifier] = f
        val u8 = newUint8Array(identifier.toByteArray())
        main.post {
            webView.evaluateJavascript(
                """try {
                    identifier = ${JSONObject.quote(identifier)}
                    u8Identifier = $u8
                    poTokenU8 = obtainPoToken(webPoSignalOutput, integrityToken, u8Identifier)
                    poTokenU8String = ""
                    for (i = 0; i < poTokenU8.length; i++) {
                        if (i != 0) poTokenU8String += ","
                        poTokenU8String += poTokenU8[i]
                    }
                    $JS_INTERFACE.onObtainPoTokenResult(identifier, poTokenU8String)
                } catch (error) {
                    $JS_INTERFACE.onObtainPoTokenError(identifier, error + "\n" + error.stack)
                }""",
                null,
            )
        }
        return f.get(MINT_TIMEOUT_S, TimeUnit.SECONDS)
    }

    fun close() {
        io.shutdownNow()
        main.post {
            if (::webView.isInitialized) runCatching {
                webView.loadUrl("about:blank")
                webView.destroy()
            }
        }
    }

    companion object {
        private const val TAG = "PoTokenGenerator"
        private const val CREATE_URL = "https://www.youtube.com/api/jnn/v1/Create"
        private const val GENERATE_IT_URL = "https://www.youtube.com/api/jnn/v1/GenerateIT"

        // Public values BotGuard's own requests carry (NewPipe, from observing YouTube's web player).
        private const val GOOGLE_API_KEY = "AIzaSyDyT5W0Jh49F30Pqqtyfdf7pDLFKLJoAnw"
        private const val REQUEST_KEY = "O43z0dpjhgX20SCx4KAo"
        private const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.3"
        private const val JS_INTERFACE = "PoTokenWebView"
        private const val INIT_TIMEOUT_S = 30L
        private const val MINT_TIMEOUT_S = 10L

        /** Build a generator and start BotGuard; [mint] waits for it to be ready. */
        fun create(context: Context, http: OkHttpClient): PoTokenGenerator =
            PoTokenGenerator(context, http).also { it.start() }

        /** The Create response, possibly scrambled, as the object `runBotGuard` takes. */
        fun parseChallengeData(raw: String): String {
            val scrambled = JSONArray(raw)
            val challenge = if (scrambled.length() > 1 && scrambled.opt(1) is String) {
                JSONArray(String(decodeYoutubeBase64(scrambled.getString(1)).map { (it + 97).toByte() }.toByteArray(), Charsets.UTF_8))
            } else {
                scrambled.getJSONArray(0)
            }
            fun firstString(i: Int): String? {
                val a = challenge.optJSONArray(i) ?: return null
                return (0 until a.length()).map { a.opt(it) }.firstOrNull { it is String } as String?
            }
            return JSONObject()
                .put("messageId", challenge.optString(0))
                .put("interpreterJavascript", JSONObject()
                    .put("privateDoNotAccessOrElseSafeScriptWrappedValue", firstString(1))
                    .put("privateDoNotAccessOrElseTrustedResourceUrlWrappedValue", firstString(2)))
                .put("interpreterHash", challenge.optString(3))
                .put("program", challenge.optString(4))
                .put("globalName", challenge.optString(5))
                .put("clientExperimentsStateBlob", challenge.optString(7))
                .toString()
        }

        /** YouTube's base64 flavour: URL-safe alphabet with `.` for padding. */
        fun decodeYoutubeBase64(s: String): ByteArray =
            Base64.decode(s.replace('-', '+').replace('_', '/').replace('.', '='), Base64.DEFAULT)

        private fun newUint8Array(bytes: ByteArray) =
            "new Uint8Array([" + bytes.joinToString(",") { (it.toInt() and 0xff).toString() } + "])"

        /** `Uint8Array.toString()` output ("97,98,99") → the URL-safe base64 a PoToken travels as. */
        fun u8ToBase64(csv: String): String {
            val bytes = csv.split(",").map { it.trim().toInt().toByte() }.toByteArray()
            return Base64.encodeToString(bytes, Base64.NO_WRAP).replace('+', '-').replace('/', '_')
        }
    }
}
