/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.core.graphics.scale
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewFeature
import jezaus.tevas.luneplayer.auth.WebLogin
import jezaus.tevas.luneplayer.auth.WebSession
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.CompletableFuture

/**
 * Google's sign-in page in a WebView laid over the TV's UI, remote-controlled from the phone via
 * [WebLogin]. When the page lands on music.youtube.com, the YouTube cookies (plus the page's
 * visitorData and dataSyncId) become the app's [WebSession].
 */
class LoginBrowser(
    private val activity: Activity,
    private val root: FrameLayout,
    /** Shows Android's Google account picker; gets the chosen address, or null if none was picked. */
    private val pickGoogleAccount: ((String?) -> Unit) -> Unit,
) : WebLogin.Host {

    private val main = Handler(Looper.getMainLooper())
    private var view: WebView? = null
    private var captured = false

    val isOpen: Boolean get() = view != null

    override fun openLogin(url: String, pickAccount: Boolean) {
        main.post { open(url, offerDeviceAccounts = pickAccount) }
    }

    private var accountButton: Button? = null

    /**
     * "Use an account on this device", over the sign-in page when sign-in was started on this
     * device: Google's picker lists the device's accounts, and the chosen one's address is filled
     * in, leaving just the password (or Google's "tap Yes on your phone"). Offered, not opened by
     * itself: an app can't tell whether the device has a Google account, and on one without, the
     * picker goes straight to adding an account to the device.
     */
    private fun addAccountButton(wv: WebView) {
        val b = Button(activity).apply {
            text = activity.getString(R.string.use_device_account)
            isAllCaps = false
            nextFocusDownId = wv.id
            // A remote has to see where it is: the app's accent when focused, dark grey otherwise.
            val radius = 10 * activity.resources.displayMetrics.density
            fun pill(color: Int) = GradientDrawable().apply { cornerRadius = radius; setColor(color) }
            background = StateListDrawable().apply {
                addState(intArrayOf(android.R.attr.state_focused), pill(Color.rgb(0xE5, 0x2D, 0x6B)))
                addState(intArrayOf(android.R.attr.state_pressed), pill(Color.rgb(0xE5, 0x2D, 0x6B)))
                addState(intArrayOf(), pill(Color.argb(0xE6, 0x3A, 0x36, 0x3A)))
            }
            setTextColor(Color.WHITE)
            val pad = (14 * activity.resources.displayMetrics.density).toInt()
            setPadding(pad * 2, pad, pad * 2, pad)
            setOnClickListener {
                pickGoogleAccount { email ->
                    if (email != null) main.post { view?.loadUrl(WebLogin.loginUrl(email)) }
                }
            }
        }
        val margin = (16 * activity.resources.displayMetrics.density).toInt()
        root.addView(b, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.END).apply {
            setMargins(margin, margin, margin, margin)
        })
        // On a TV, the remote starts on it: OK picks an account, Down goes into the page.
        b.requestFocus()
        accountButton = b
    }

    // The X-Requested-With allow-list is deprecated because WebView is phasing the header out on its
    // own, but older WebViews (the box runs 112) still send it.
    @Suppress("DEPRECATION")
    @SuppressLint("SetJavaScriptEnabled", "RestrictedApi")
    private fun open(url: String, offerDeviceAccounts: Boolean) {
        close()
        captured = false
        val cookies = CookieManager.getInstance()
        cookies.setAcceptCookie(true)
        // A clean jar, so Google asks for the account rather than reusing an old one.
        cookies.removeAllCookies(null)

        val wv = WebView(activity)
        cookies.setAcceptThirdPartyCookies(wv, true)
        wv.settings.javaScriptEnabled = true
        wv.settings.domStorageEnabled = true
        // Google turns away sign-ins it can tell come from an embedded WebView ("This browser or
        // app may not be secure"): the `; wv` user-agent token and the X-Requested-With header
        // are the two tells, so drop both. The engine underneath is real Chrome.
        wv.settings.userAgentString = wv.settings.userAgentString
            .replace("; wv", "")
            .replace(Regex("""Version/\d+(\.\d+)* """), "")
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(wv.settings, emptySet())
        }
        wv.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                Log.i(TAG, "page: ${url.substringBefore('?')}")
            }

            override fun onPageFinished(view: WebView, url: String) = check()

            override fun doUpdateVisitedHistory(view: WebView, url: String, isReload: Boolean) = check()

            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = false
        }
        wv.id = View.generateViewId()
        root.addView(wv, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        wv.requestFocus()
        wv.loadUrl(url)
        view = wv
        if (offerDeviceAccounts) addAccountButton(wv)
        sentToMusic = false
        lastCookieNames = ""
        main.removeCallbacks(poll)
        main.postDelayed(poll, POLL_MS)
        Log.i(TAG, "sign-in browser open")
    }

    private var sentToMusic = false
    private var lastCookieNames = ""

    /** Page events can be missed (single-page apps, redirects via script), so also look every second. */
    private val poll = object : Runnable {
        override fun run() {
            if (view == null || captured) return
            check()
            main.postDelayed(this, POLL_MS)
        }
    }

    /**
     * Signed in once a YouTube page has the account's cookies. Google's flow may pass through
     * security-checkup and consent pages and can end on www.youtube.com instead of YouTube Music.
     */
    private fun check() {
        val wv = view ?: return
        if (captured) return
        val host = wv.url?.let { android.net.Uri.parse(it).host } ?: return
        if (!host.endsWith("youtube.com") || host == "accounts.youtube.com" || host == "consent.youtube.com") return
        val cookie = CookieManager.getInstance().getCookie("https://${WebLogin.DONE_HOST}") ?: return
        val names = cookie.split(';').map { it.substringBefore('=').trim() }.sorted().joinToString(",")
        if (names != lastCookieNames) {
            lastCookieNames = names
            Log.i(TAG, "cookies on $host: $names")
        }
        if (WebSession(cookie, null, null).sapisid == null) return // not signed in (yet)
        if (host != WebLogin.DONE_HOST) {
            // Signed in, but the page's visitorData / account id are YouTube Music's to give.
            if (!sentToMusic) {
                sentToMusic = true
                wv.loadUrl("https://${WebLogin.DONE_HOST}/")
                return
            }
            // YouTube Music sent it elsewhere again: the cookies alone will do.
            if (wv.progress < 100) return
        }
        capture(wv, cookie)
    }

    /** Signed in: read the cookie jar and the page's own visitorData / dataSyncId. */
    private fun capture(wv: WebView, cookie: String) {
        captured = true
        val session = WebSession(cookie, null, null)
        var done = false
        fun finish(visitorData: String?, dataSyncId: String?) {
            if (done) return
            done = true
            Log.i(TAG, "signed in (visitorData ${if (visitorData != null) "found" else "missing"}, dataSyncId ${if (dataSyncId != null) "found" else "missing"})")
            WebLogin.complete(session.copy(visitorData = visitorData, dataSyncId = WebSession.normalizeDataSyncId(dataSyncId)))
        }
        // The page may still be busy starting up; the cookies are what matter, so don't wait long.
        main.postDelayed({ finish(null, null) }, 5000)
        wv.evaluateJavascript(
            "(function(){var c=(window.ytcfg&&ytcfg.data_)||(window.yt&&yt.config_)||{};" +
                "return [c.VISITOR_DATA||(c.INNERTUBE_CONTEXT&&c.INNERTUBE_CONTEXT.client&&c.INNERTUBE_CONTEXT.client.visitorData)||null," +
                "c.DATASYNC_ID||null];})()"
        ) { raw ->
            val arr = runCatching { JSONArray(raw) }.getOrNull()
            fun str(i: Int) = arr?.opt(i)?.let { it as? String }?.ifEmpty { null }
            finish(str(0), str(1))
        }
    }

    override fun closeLogin() {
        main.post { close() }
    }

    private fun close() {
        main.removeCallbacks(poll)
        accountButton?.let(root::removeView)
        accountButton = null
        val wv = view ?: return
        view = null
        root.removeView(wv)
        wv.destroy()
        // Give the remote's focus back to the UI.
        (root.getChildAt(0))?.requestFocus()
    }

    // --- remote control -----------------------------------------------------------------------

    override fun frame(result: CompletableFuture<ByteArray?>) {
        main.post {
            val wv = view
            // Only while the screen is actually showing: with the app in the background (Google's
            // "tap Yes" prompt, the account picker) its window has no surface, and PixelCopy
            // throws "Window doesn't have a backing surface!", which used to crash the app.
            val visible = (activity as? LifecycleOwner)?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.RESUMED) ?: true
            if (wv == null || wv.width == 0 || wv.height == 0 || !visible || !wv.isShown) {
                result.complete(null)
                return@post
            }
            val bmp = Bitmap.createBitmap(wv.width, wv.height, Bitmap.Config.ARGB_8888)
            val finish = { ok: Boolean ->
                result.complete(if (ok) runCatching { encode(bmp) }.getOrNull() else null)
                bmp.recycle()
            }
            try {
                if (Build.VERSION.SDK_INT >= 26) {
                    // The real pixels, as the GPU composed them (a WebView won't reliably draw
                    // itself into a software canvas).
                    val loc = IntArray(2)
                    wv.getLocationInWindow(loc)
                    val rect = Rect(loc[0], loc[1], loc[0] + wv.width, loc[1] + wv.height)
                    PixelCopy.request(activity.window, rect, bmp, { finish(it == PixelCopy.SUCCESS) }, main)
                } else {
                    wv.draw(Canvas(bmp))
                    finish(true)
                }
            } catch (e: RuntimeException) {
                // The surface went away between the check and the copy: no picture this time.
                Log.d(TAG, "no sign-in frame: $e")
                finish(false)
            }
        }
    }

    private fun encode(bmp: Bitmap): ByteArray {
        val w = minOf(bmp.width, 1280)
        val scaled = if (w < bmp.width) bmp.scale(w, bmp.height * w / bmp.width) else bmp
        val out = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.JPEG, 70, out)
        if (scaled !== bmp) scaled.recycle()
        return out.toByteArray()
    }

    override fun tap(x: Float, y: Float) {
        main.post {
            val wv = view ?: return@post
            val px = x * wv.width
            val py = y * wv.height
            val down = SystemClock.uptimeMillis()
            fun send(action: Int, at: Long) {
                val e = MotionEvent.obtain(down, at, action, px, py, 0)
                e.source = InputDevice.SOURCE_TOUCHSCREEN
                wv.dispatchTouchEvent(e)
                e.recycle()
            }
            send(MotionEvent.ACTION_DOWN, down)
            main.postDelayed({ send(MotionEvent.ACTION_UP, SystemClock.uptimeMillis()) }, 60)
            // The tap focuses a field, which raises the TV's on-screen keyboard; the phone does the
            // typing, and the keyboard would squash the page the phone is looking at.
            for (delay in longArrayOf(250, 700)) main.postDelayed(::hideKeyboard, delay)
        }
    }

    private fun hideKeyboard() {
        val wv = view ?: return
        activity.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(wv.windowToken, 0)
    }

    override fun typeText(text: String) {
        main.post {
            // Into whatever field has focus, as typing would: insertText fires the input events
            // Google's form listens to.
            view?.evaluateJavascript(
                "(function(t){var e=document.activeElement;if(!e)return false;" +
                    "if(document.execCommand('insertText',false,t))return true;" +
                    "if('value' in e){e.value+=t;e.dispatchEvent(new Event('input',{bubbles:true}));return true;}" +
                    "return false;})(${JSONObject.quote(text)})",
                null,
            )
        }
    }

    override fun key(name: String) {
        val code = when (name) {
            "Enter" -> KeyEvent.KEYCODE_ENTER
            "Backspace" -> KeyEvent.KEYCODE_DEL
            "Tab" -> KeyEvent.KEYCODE_TAB
            else -> return
        }
        main.post {
            val wv = view ?: return@post
            wv.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
            wv.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        }
    }

    override fun scroll(dy: Int) {
        main.post { view?.evaluateJavascript("window.scrollBy(0,$dy)", null) }
    }

    companion object {
        private const val TAG = "LoginBrowser"
        private const val POLL_MS = 1000L
    }
}
