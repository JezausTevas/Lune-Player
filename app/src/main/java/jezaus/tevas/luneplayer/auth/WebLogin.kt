/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 *
 * Google sign-in for a YouTube Music web session, typed on the phone. Google's own sign-in page
 * runs in a browser (WebView) on the TV, because that is where the cookies have to end up; the
 * phone's web UI shows a live picture of it and sends its taps and typing over. Limusic's sign-in
 * (src-tauri/src/session.rs) is the same page and the same cookie capture, without the remote.
 */
package jezaus.tevas.luneplayer.auth

import android.util.Log
import org.json.JSONObject
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

object WebLogin {

    /** Where sign-in starts, and where it must end (the completion signal). */
    const val LOGIN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https://music.youtube.com/"
    const val DONE_HOST = "music.youtube.com"

    enum class Status { IDLE, WAITING_FOR_TV, ACTIVE, FAILED }

    /** The TV-side browser: implemented by the activity that can show a WebView. */
    interface Host {
        /** [pickAccount]: offer the device's Google accounts first (sign-in started on this device). */
        fun openLogin(url: String, pickAccount: Boolean)
        fun closeLogin()
        fun frame(result: CompletableFuture<ByteArray?>)
        fun tap(x: Float, y: Float)
        fun typeText(text: String)
        fun key(name: String)
        fun scroll(dy: Int)
    }

    @Volatile var status = Status.IDLE
        private set
    @Volatile var error: String? = null
        private set

    @Volatile private var host: Host? = null

    /** Fired when anything above changes (the state feed republishes). */
    @Volatile var onChanged: (() -> Unit)? = null

    /** Receives the captured session. */
    @Volatile var onSession: ((WebSession) -> Unit)? = null

    /** Asks the app to bring its TV screen up when sign-in starts with it in the background. */
    @Volatile var bringToFront: (() -> Unit)? = null

    /** Asked on the device itself (not from a phone driving the TV's page from afar). */
    @Volatile private var pickAccount = false

    /**
     * [local]: started on the device that runs the server. Its own Google accounts can then be
     * offered first (Android's picker is a system screen, which a phone's mirror couldn't show).
     */
    fun start(local: Boolean = false) {
        error = null
        pickAccount = local
        val h = host
        if (h == null) {
            status = Status.WAITING_FOR_TV
            bringToFront?.invoke()
        } else {
            status = Status.ACTIVE
            h.openLogin(LOGIN_URL, pickAccount)
        }
        onChanged?.invoke()
    }

    /** The sign-in page with [email] filled in (Google's `Email` login hint). */
    fun loginUrl(email: String?): String =
        if (email.isNullOrBlank()) LOGIN_URL else "$LOGIN_URL&Email=" + java.net.URLEncoder.encode(email, "UTF-8")

    fun cancel() {
        host?.closeLogin()
        status = Status.IDLE
        onChanged?.invoke()
    }

    /** The activity is up (or went away): a pending sign-in opens now. */
    fun attach(h: Host?) {
        host = h
        if (h != null && status == Status.WAITING_FOR_TV) {
            status = Status.ACTIVE
            h.openLogin(LOGIN_URL, pickAccount)
            onChanged?.invoke()
        }
    }

    fun complete(session: WebSession) {
        Log.i(TAG, "web sign-in complete")
        host?.closeLogin()
        status = Status.IDLE
        onSession?.invoke(session)
        onChanged?.invoke()
    }

    fun fail(message: String) {
        host?.closeLogin()
        error = message
        status = Status.FAILED
        onChanged?.invoke()
    }

    // --- remote control (from the web server's request threads) ------------------------------

    fun frame(): ByteArray? {
        val h = host ?: return null
        if (status != Status.ACTIVE) return null
        val f = CompletableFuture<ByteArray?>()
        h.frame(f)
        return runCatching { f.get(3, TimeUnit.SECONDS) }.getOrNull()
    }

    fun tap(x: Float, y: Float) = active()?.tap(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
    fun typeText(text: String) = active()?.typeText(text.take(256))
    fun key(name: String) = active()?.key(name)
    fun scroll(dy: Int) = active()?.scroll(dy.coerceIn(-2000, 2000))

    private fun active(): Host? = host.takeIf { status == Status.ACTIVE }

    fun toJson(): JSONObject = JSONObject().put("status", status.name.lowercase()).apply {
        error?.let { put("error", it) }
    }

    private const val TAG = "WebLogin"
}
