/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * crates/innertube/src/transport.rs (SAPISIDHASH, cookie rotation) and metadata.rs (dataSyncId).
 */
package jezaus.tevas.luneplayer.auth

import java.security.MessageDigest

/**
 * A YouTube Music web session: the Google cookies a real browser sign-in left behind, plus the
 * visitorData and dataSyncId of the page they came from. Unlike the activation-code (OAuth) token,
 * YouTube Music's own API accepts this, so the personalised home (with Speed Dial) and the library
 * come back as on music.youtube.com.
 */
data class WebSession(
    /** A `Cookie:` header for music.youtube.com. */
    val cookie: String,
    /** The page's own visitorData: requests must carry this one, not an anonymous one. */
    val visitorData: String?,
    /** `onBehalfOfUser` for the selected channel (brand accounts); null for the main channel. */
    val dataSyncId: String?,
) {
    /** `SAPISID` (or its newer `__Secure-3PAPISID` alias): what the authorization hash is made from. */
    val sapisid: String? get() = cookieValue("SAPISID") ?: cookieValue("__Secure-3PAPISID")

    val isValid: Boolean get() = sapisid != null

    fun cookieValue(name: String): String? = cookie.split(';').firstNotNullOfOrNull {
        val i = it.indexOf('=')
        if (i > 0 && it.substring(0, i).trim() == name) it.substring(i + 1).trim() else null
    }

    /** `Authorization: SAPISIDHASH <ts>_<sha1(ts + " " + SAPISID + " " + origin)>`. */
    fun authorization(origin: String): String? {
        val sid = sapisid ?: return null
        val ts = System.currentTimeMillis() / 1000
        val digest = MessageDigest.getInstance("SHA-1").digest("$ts $sid $origin".toByteArray())
        return "SAPISIDHASH ${ts}_" + digest.joinToString("") { "%02x".format(it) }
    }

    /**
     * Google rotates the short-lived `__Secure-*SIDTS` cookies on authenticated responses; keeping
     * the jar current is what keeps the session alive. Returns null when nothing changed.
     */
    fun withSetCookies(setCookies: List<String>): WebSession? {
        if (setCookies.isEmpty()) return null
        val jar = LinkedHashMap<String, String>()
        for (kv in cookie.split(';')) {
            val i = kv.indexOf('=')
            if (i > 0) jar[kv.substring(0, i).trim()] = kv.substring(i + 1).trim()
        }
        var changed = false
        for (sc in setCookies) {
            val first = sc.substringBefore(';')
            val i = first.indexOf('=')
            if (i <= 0) continue
            val name = first.substring(0, i).trim()
            val value = first.substring(i + 1).trim()
            val expired = Regex("(?i)max-age=0|expires=Thu, 01 Jan 1970").containsMatchIn(sc)
            if (expired) {
                if (jar.remove(name) != null) changed = true
            } else if (jar[name] != value) {
                jar[name] = value
                changed = true
            }
        }
        if (!changed) return null
        return copy(cookie = jar.entries.joinToString("; ") { "${it.key}=${it.value}" })
    }

    companion object {
        /** `DATASYNC_ID` is `"<delegated>||<user>"`: the delegated (brand) id when there is one. */
        fun normalizeDataSyncId(raw: String?): String? {
            val s = raw?.trim()?.ifEmpty { null } ?: return null
            if (!s.contains("||")) return s
            val (before, after) = s.split("||", limit = 2)
            return before.ifEmpty { after }.ifEmpty { null }
        }
    }
}
