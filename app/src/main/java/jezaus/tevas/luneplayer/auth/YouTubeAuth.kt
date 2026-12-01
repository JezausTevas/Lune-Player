/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 *
 * The signed-in account: a YouTube Music browser session (see WebLogin and WebSession), persisted
 * on the TV. Display-only account details are kept beside it; nothing here is sent to the web UI
 * but the name, email and photo.
 */
package jezaus.tevas.luneplayer.auth

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

class YouTubeAuth(context: Context, private val http: OkHttpClient, private val scope: CoroutineScope) {

    private val prefs = context.getSharedPreferences("youtube_auth", Context.MODE_PRIVATE)

    /** Display-only account details. */
    data class Account(val name: String?, val email: String?, val photo: String?)

    @Volatile private var lastError: String? = null

    /** Fired (on any thread) whenever the sign-in state changes. */
    var onChanged: (() -> Unit)? = null

    /** Lets the app fill in name/email/photo once signed in. */
    var accountLoader: (() -> Account?)? = null

    init {
        dropActivationCodeSignIn()
    }

    @Volatile private var web: WebSession? = prefs.getString(KEY_WEB_COOKIE, null)?.let {
        WebSession(it, prefs.getString(KEY_WEB_VISITOR, null), prefs.getString(KEY_WEB_DATASYNC, null))
    }?.takeIf { it.isValid }

    val isSignedIn: Boolean get() = web != null

    fun webSession(): WebSession? = web

    /** A finished browser sign-in. Replaces any earlier session. */
    @Synchronized
    fun setWebSession(session: WebSession) {
        store(session)
        lastError = null
        changed()
    }

    /** Google rotated the cookies: keep the jar current, quietly. */
    @Synchronized
    fun saveWebSession(session: WebSession) {
        // A rotation arriving after a sign-out must not sign back in.
        if (web == null) return
        store(session)
    }

    private fun store(session: WebSession) {
        web = session
        prefs.edit()
            .putString(KEY_WEB_COOKIE, session.cookie)
            .putString(KEY_WEB_VISITOR, session.visitorData)
            .putString(KEY_WEB_DATASYNC, session.dataSyncId)
            .apply()
    }

    fun signOut() {
        clearSession()
        lastError = null
        changed()
    }

    /** YouTube stopped accepting the session (signed out elsewhere, password changed, ...). */
    fun sessionExpired() {
        if (web == null) return
        Log.w(TAG, "YouTube Music no longer accepts the session; signing out")
        clearSession()
        lastError = "Your sign-in expired. Sign in again."
        changed()
    }

    @Synchronized
    private fun clearSession() {
        web = null
        prefs.edit().apply {
            listOf(KEY_WEB_COOKIE, KEY_WEB_VISITOR, KEY_WEB_DATASYNC, KEY_NAME, KEY_EMAIL, KEY_PHOTO).forEach(::remove)
        }.apply()
    }

    fun loadAccount() {
        val a = runCatching { accountLoader?.invoke() }.onFailure { Log.w(TAG, "account lookup failed: $it") }.getOrNull()
        if (a != null && web != null) {
            prefs.edit().putString(KEY_NAME, a.name).putString(KEY_EMAIL, a.email).putString(KEY_PHOTO, a.photo).apply()
        }
        changed()
    }

    /**
     * Earlier versions signed in with an activation code (OAuth device flow) and the user's own
     * Google Cloud client. Forget all of it, and tell Google the token is no longer used.
     */
    private fun dropActivationCodeSignIn() {
        val legacy = LEGACY_KEYS.filter(prefs::contains)
        if (legacy.isEmpty()) return
        val refresh = prefs.getString(LEGACY_REFRESH, null)
        prefs.edit().apply { legacy.forEach(::remove) }.apply()
        // The name/photo came from the old sign-in; a browser session loads its own.
        if (prefs.getString(KEY_WEB_COOKIE, null) == null) {
            prefs.edit().remove(KEY_NAME).remove(KEY_EMAIL).remove(KEY_PHOTO).apply()
        }
        Log.i(TAG, "removed the activation-code sign-in (${legacy.size} stored values)")
        if (refresh != null) scope.launch(Dispatchers.IO) {
            runCatching {
                http.newCall(Request.Builder().url(REVOKE_URL).post(FormBody.Builder().add("token", refresh).build()).build())
                    .execute().close()
            }
        }
    }

    private fun changed() = onChanged?.invoke()

    /** What the web UI sees: status and display-only account details. */
    fun toJson(): JSONObject {
        val o = JSONObject()
        if (isSignedIn) {
            o.put("status", "signedIn")
            prefs.getString(KEY_NAME, null)?.let { o.put("name", it) }
            prefs.getString(KEY_EMAIL, null)?.let { o.put("email", it) }
            prefs.getString(KEY_PHOTO, null)?.let { o.put("photo", it) }
        } else {
            o.put("status", "signedOut")
        }
        lastError?.let { o.put("error", it) }
        return o
    }

    companion object {
        private const val TAG = "YouTubeAuth"
        private const val REVOKE_URL = "https://oauth2.googleapis.com/revoke"

        private const val KEY_NAME = "account_name"
        private const val KEY_EMAIL = "account_email"
        private const val KEY_PHOTO = "account_photo"
        private const val KEY_WEB_COOKIE = "web_cookie"
        private const val KEY_WEB_VISITOR = "web_visitor_data"
        private const val KEY_WEB_DATASYNC = "web_data_sync_id"

        private const val LEGACY_REFRESH = "refresh_token"
        private val LEGACY_KEYS = listOf(
            LEGACY_REFRESH, "access_token", "access_expires_at", "oauth_client_id", "oauth_client_secret",
            "custom_client_id", "custom_client_secret", "device_id",
        )
    }
}
