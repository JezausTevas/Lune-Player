/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer

import android.Manifest
import android.annotation.SuppressLint
import android.accounts.AccountManager
import com.google.android.gms.common.AccountPicker
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import android.app.UiModeManager
import android.media.AudioManager
import android.content.ActivityNotFoundException
import androidx.activity.result.contract.ActivityResultContracts
import java.lang.ref.WeakReference
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.KeyEvent
import android.webkit.ConsoleMessage
import android.webkit.WebChromeClient
import android.view.View
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.TextView
import jezaus.tevas.luneplayer.auth.WebLogin
import androidx.activity.OnBackPressedCallback
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

/**
 * Shows the same web UI phones use, served by [PlayerService] on 127.0.0.1. On a TV in TV mode
 * (`?tv=1`): D-pad spatial navigation, OK/long-press OK, Back handled by the page. On a phone or
 * tablet as the touch UI (`?app=1`: the app, which has its own media notification), in either
 * orientation and clear of the system bars.
 */
class MainActivity : AppCompatActivity() {

    private val handler = Handler(Looper.getMainLooper())
    private lateinit var web: WebView
    private lateinit var status: TextView
    private lateinit var splash: View
    private lateinit var login: LoginBrowser
    private var loadedUrl: String? = null

    /** Waits for the service to have its server up, then loads the page. */
    private val waitForServer = object : Runnable {
        override fun run() {
            val port = PlayerService.instance?.serverPort
            if (port == null) {
                handler.postDelayed(this, 250)
                return
            }
            load("http://127.0.0.1:$port/?${if (isTv()) "tv" else "app"}=1")
        }
    }

    // Google's account picker (Play services), for the sign-in (LoginBrowser). Needs no permission:
    // the user picks, and only the picked account's address comes back. Not Android's own
    // AccountManager picker: on the TV box it listed none of the device's Google accounts and went
    // straight to adding one.
    private var onAccountPicked: ((String?) -> Unit)? = null
    private val accountPicker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val email = if (r.resultCode == RESULT_OK) r.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME) else null
        onAccountPicked?.invoke(email)
        onAccountPicked = null
    }

    /** Backing out, or a device without Play services, gives null: the sign-in page opens as usual. */
    private fun pickGoogleAccount(done: (String?) -> Unit) {
        if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) != ConnectionResult.SUCCESS) {
            return done(null)
        }
        val intent = AccountPicker.newChooseAccountIntent(
            AccountPicker.AccountChooserOptions.Builder()
                .setAllowableAccountsTypes(listOf("com.google"))
                .setAlwaysShowAccountPicker(true)
                .setTitleOverrideText(getString(R.string.choose_account))
                .build()
        )
        onAccountPicked = done
        try {
            accountPicker.launch(intent)
        } catch (_: ActivityNotFoundException) {
            onAccountPicked = null
            done(null)
        }
    }

    /** A TV (or set-top box) rather than a phone or tablet. */
    private fun isTv(): Boolean =
        getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    private fun keepScreenOn(on: Boolean) {
        if (on) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    /**
     * `window.JTApp` in the page. Keeping the screen on also holds off the TV's screensaver; it
     * only lasts while this activity is on screen, so leaving the app lets the device sleep again.
     */
    private inner class ScreenBridge {
        @android.webkit.JavascriptInterface
        fun keepScreenOn(on: Boolean) {
            runOnUiThread { this@MainActivity.keepScreenOn(on) }
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        // Drawn edge to edge on every version (Android 15 insists anyway); the page is kept clear
        // of the status and navigation bars, and of the keyboard, by padding below.
        enableEdgeToEdge(SystemBarStyle.dark(Color.TRANSPARENT), SystemBarStyle.dark(Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        setContentView(R.layout.activity_main)
        web = findViewById(R.id.web)
        status = findViewById(R.id.status)
        splash = findViewById(R.id.splash)
        val root = web.parent as FrameLayout
        login = LoginBrowser(this, root, ::pickGoogleAccount)
        root.setBackgroundColor(Color.rgb(0x0e, 0x0b, 0x0d)) // the page's background, behind the bars
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(bars.left, bars.top, bars.right, maxOf(bars.bottom, ime.bottom))
            WindowInsetsCompat.CONSUMED
        }

        web.setBackgroundColor(Color.TRANSPARENT)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.mediaPlaybackRequiresUserGesture = true // the TV plays through the service, not the page
        // The page asks to keep the screen on while its full-screen player (cover, lyrics) is open.
        // It is all the bridge does, so a page of another player on the LAN may use it too.
        web.addJavascriptInterface(ScreenBridge(), "JTApp")
        web.webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(m: ConsoleMessage): Boolean {
                Log.println(
                    if (m.messageLevel() == ConsoleMessage.MessageLevel.ERROR) Log.ERROR else Log.DEBUG,
                    "WebUI", "${m.message()} (${m.sourceId().substringAfterLast('/')}:${m.lineNumber()})",
                )
                return true
            }
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String, favicon: android.graphics.Bitmap?) {
                // A new page starts with its full screen closed.
                keepScreenOn(false)
            }

            override fun onPageFinished(view: WebView, url: String) {
                web.visibility = View.VISIBLE
                splash.visibility = View.GONE
                // Another player's page: the volume buttons follow it, minimized or locked too.
                val u = android.net.Uri.parse(url)
                PlayerService.instance?.controlling(
                    if (u.host != null && u.host != "127.0.0.1" && u.host != "localhost") "${u.scheme}://${u.host}:${u.port}/" else null
                )
                // Also called for the UI's in-page (#hash) navigations: requesting focus then makes
                // Chromium move the page's focus to its first link, undoing the page's own focus.
                if (!web.hasFocus()) web.requestFocus()
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (!request.isForMainFrame) return
                // The server may still be binding after a restart: try again shortly.
                splash.visibility = View.VISIBLE
                status.text = getString(R.string.starting)
                handler.postDelayed({ loadedUrl?.let(web::loadUrl) }, 1000)
            }

            // Our own page, and the pages of other Lune players found on the LAN ("Other players").
            // Anything else is a link meant for phones: the app stays on the UI.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val url = request.url
                if (url.scheme == "lune") { // "Back to this device", from another player's page
                    showOwnPage()
                    return true
                }
                if (url.host == "127.0.0.1") return false
                return PlayerService.instance?.discovery?.isPeer(url.host, url.port) != true
            }
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (login.isOpen) {
                    WebLogin.cancel()
                    return
                }
                // The page closes what is open (menu, dialog, now playing, queue) or goes back a page.
                // Nothing left to close and already on Home: back to this device's own page when
                // another player's is showing, else leave the app (music keeps playing).
                web.evaluateJavascript("window.tvBack ? tvBack() : false") { handled ->
                    if (handled == "true") return@evaluateJavascript
                    if (web.url?.let { android.net.Uri.parse(it).host } != "127.0.0.1") showOwnPage()
                    else moveTaskToBack(true)
                }
            }
        })

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
        PlayerService.start(this)
        handler.post(waitForServer)
    }

    /** Another player's page is showing, not this device's own (127.0.0.1). */
    private fun showingOtherPlayer(): Boolean {
        val host = web.url?.let { android.net.Uri.parse(it).host } ?: return false
        return host != "127.0.0.1" && host != "localhost"
    }

    /** Back from another player's page to this device's own. */
    private fun showOwnPage() {
        val own = loadedUrl ?: return
        web.loadUrl(own)
        web.clearHistory()
    }

    private fun load(url: String) {
        if (url == loadedUrl) return
        loadedUrl = url
        web.loadUrl(url)
    }

    /** Media keys go straight to the player, whatever the page has focused. */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        // Showing another player's page ("Other players"): the volume buttons turn that player's
        // volume, through its page; held down, every repeat is a step. On our own page they keep
        // turning this device's volume, which is where the music plays.
        val volumeStep = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> 5
            KeyEvent.KEYCODE_VOLUME_DOWN -> -5
            else -> 0
        }
        if (volumeStep != 0 && showingOtherPlayer()) {
            if (event.action == KeyEvent.ACTION_DOWN) {
                web.evaluateJavascript("window.remoteVolume ? remoteVolume($volumeStep) : false") { handled ->
                    // An older player without remoteVolume: the buttons do what they normally do.
                    if (handled != "true") {
                        getSystemService(AudioManager::class.java)?.adjustStreamVolume(
                            AudioManager.STREAM_MUSIC,
                            if (volumeStep > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER,
                            AudioManager.FLAG_SHOW_UI,
                        )
                    }
                }
            }
            return true // the matching key-up too, so the system doesn't also change our volume
        }
        val controller = PlayerService.instance?.controller
        if (controller != null && event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK -> { controller.toggle(); return true }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { controller.play(); return true }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { controller.pause(); return true }
                KeyEvent.KEYCODE_MEDIA_NEXT -> { controller.next(); return true }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { controller.previous(); return true }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { controller.seekTo(controller.player.currentPosition + 10_000); return true }
                KeyEvent.KEYCODE_MEDIA_REWIND -> { controller.seekTo(controller.player.currentPosition - 10_000); return true }
            }
        }
        if (event.keyCode in MEDIA_KEYS) return true // swallow the matching ACTION_UP
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        // The sign-in browser lives here, so a sign-in started from a phone can open.
        WebLogin.attach(login)
    }

    override fun onPause() {
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        // Closed for good (not just minimized): the buttons go back to this device.
        if (isFinishing) PlayerService.instance?.controlling(null)
        if (current?.get() === this) current = null
        WebLogin.attach(null)
        handler.removeCallbacksAndMessages(null)
        web.destroy()
        super.onDestroy()
    }

    companion object {
        /** The open screen, if any, so the notification's Exit can close it. */
        @Volatile private var current: WeakReference<MainActivity>? = null

        /** Closes the app's screen (and drops it from recents) if it's open. */
        fun closeIfOpen() {
            current?.get()?.finishAndRemoveTask()
            current = null
        }

        private val MEDIA_KEYS = setOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK, KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND,
        )
    }
}
