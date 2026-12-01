/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer

import android.content.Context
import jezaus.tevas.luneplayer.playback.SponsorBlock
import org.json.JSONObject

/**
 * The TV's own settings, changed from any device's Settings page and sent to all of them with the
 * state (so the TV's screen applies a change made on a phone straight away). Per-device ones
 * (a phone's own effects, its notification controls) live in that browser instead.
 */
class AppSettings(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Fired after a change. */
    @Volatile var onChanged: (() -> Unit)? = null

    /** Start the player (and its web server) when the TV boots. */
    val autostart: Boolean get() = prefs.getBoolean(KEY_AUTOSTART, false)

    /** Look for a new release on GitHub now and then (Updater); installing is always asked for. */
    val updateCheck: Boolean get() = prefs.getBoolean(KEY_UPDATE_CHECK, true)

    /** Skip what SponsorBlock's users marked as the non-music part of a music video. */
    val skipNonMusic: Boolean get() = prefs.getBoolean(KEY_SKIP_NON_MUSIC, true)

    /** Skip sponsor reads, self-promotion and "subscribe" reminders (SponsorBlock). */
    val skipSponsored: Boolean get() = prefs.getBoolean(KEY_SKIP_SPONSORED, true)

    /** The SponsorBlock categories to skip; empty: SponsorBlock isn't asked at all. */
    fun skipCategories(): Set<String> = buildSet {
        if (skipNonMusic) add(SponsorBlock.NON_MUSIC)
        if (skipSponsored) addAll(SponsorBlock.SPONSORED)
    }

    /**
     * Let other devices on the network connect: the web server listens on every interface
     * (0.0.0.0). Off, the default, it listens on 127.0.0.1 only and just this device plays.
     */
    val allowNetwork: Boolean get() = prefs.getBoolean(KEY_ALLOW_NETWORK, false)

    /** Fired when [allowNetwork] changed: the server has to listen somewhere else. */
    @Volatile var onNetworkChanged: (() -> Unit)? = null

    /** The device's own name (the system's, or maker and model): what [deviceName] falls back to. */
    @Volatile var defaultDeviceName: () -> String = { "Lune" }

    /** The name chosen in Settings, "" for the default. */
    val customDeviceName: String get() = prefs.getString(KEY_DEVICE_NAME, "").orEmpty()

    /** What other players list this one as ("Other players"). */
    val deviceName: String get() = customDeviceName.ifBlank { defaultDeviceName() }

    /** Fired when [deviceName] changed: the announcement on the network has to change too. */
    @Volatile var onDeviceNameChanged: ((String) -> Unit)? = null

    fun toJson(): JSONObject = JSONObject()
        .put("autostart", autostart)
        .put("updateCheck", updateCheck)
        .put("skipNonMusic", skipNonMusic)
        .put("skipSponsored", skipSponsored)
        .put("allowNetwork", allowNetwork)
        .put("tvEffects", prefs.getString(KEY_TV_EFFECTS, "auto"))
        // Custom: which effects are on (missing ones are on).
        .put("tvFx", runCatching { JSONObject(prefs.getString(KEY_TV_FX, "{}")!!) }.getOrDefault(JSONObject()))
        .put("tvBurnIn", prefs.getBoolean(KEY_TV_BURN_IN, true))
        // How the spectrum is drawn on the TV's full screen (the web UI's BAR_STYLES).
        .put("tvBarStyle", prefs.getString(KEY_TV_BAR_STYLE, "bars"))
        .put("fxResetAt", prefs.getLong(KEY_FX_RESET_AT, 0L))
        .put("lyricsOffset", lyricsOffsetMs)
        .put("deviceName", customDeviceName)
        .put("deviceNameDefault", defaultDeviceName())

    /**
     * How much earlier (ms, negative: later) to show lyrics than the player's position says. What
     * the speakers play trails what Android reports by an amount that depends on the box and the
     * TV (HDMI, the TV's sound processing), so it is set by ear. Until then, [LYRICS_OFFSET_DEFAULT].
     */
    val lyricsOffsetMs: Int get() = prefs.getInt(KEY_LYRICS_OFFSET, LYRICS_OFFSET_DEFAULT)

    /** Applies the known keys of [changes]; anything else is ignored. */
    fun update(changes: JSONObject) {
        val e = prefs.edit()
        val networkBefore = allowNetwork
        val nameBefore = deviceName
        if (changes.has("deviceName")) {
            // One DNS-SD label: 63 bytes at most, so a short name (and no control characters).
            val name = changes.optString("deviceName").replace(Regex("\\p{Cntrl}"), "").trim().take(MAX_NAME)
            e.putString(KEY_DEVICE_NAME, name)
        }
        if (changes.has("autostart")) e.putBoolean(KEY_AUTOSTART, changes.optBoolean("autostart"))
        if (changes.has("updateCheck")) e.putBoolean(KEY_UPDATE_CHECK, changes.optBoolean("updateCheck"))
        if (changes.has("skipNonMusic")) e.putBoolean(KEY_SKIP_NON_MUSIC, changes.optBoolean("skipNonMusic"))
        if (changes.has("skipSponsored")) e.putBoolean(KEY_SKIP_SPONSORED, changes.optBoolean("skipSponsored"))
        if (changes.has("allowNetwork")) e.putBoolean(KEY_ALLOW_NETWORK, changes.optBoolean("allowNetwork"))
        if (changes.has("tvBurnIn")) e.putBoolean(KEY_TV_BURN_IN, changes.optBoolean("tvBurnIn"))
        if (changes.has("lyricsOffset")) {
            e.putInt(KEY_LYRICS_OFFSET, changes.optInt("lyricsOffset").coerceIn(-LYRICS_OFFSET_MAX, LYRICS_OFFSET_MAX))
        }
        changes.optString("tvEffects").takeIf { it in EFFECTS }?.let { e.putString(KEY_TV_EFFECTS, it) }
        changes.optString("tvBarStyle").takeIf { it in BAR_STYLES }?.let { e.putString(KEY_TV_BAR_STYLE, it) }
        changes.optJSONObject("tvFx")?.let { fx ->
            // Each effect's strength, 0 (off) to 2 (200 %, overdrive); on/off from earlier versions
            // count as 1 and 0.
            val clean = JSONObject()
            for (k in FX_KEYS) {
                val strength = when (val v = fx.opt(k)) {
                    is Boolean -> if (v) 1.0 else 0.0
                    is Number -> v.toDouble().coerceIn(0.0, 2.0)
                    else -> continue
                }
                clean.put(k, strength)
            }
            e.putString(KEY_TV_FX, clean.toString())
        }
        // "Measure again": the TV's page forgets the effects level it settled on.
        if (changes.optBoolean("fxReset")) e.putLong(KEY_FX_RESET_AT, System.currentTimeMillis())
        e.apply()
        onChanged?.invoke()
        if (allowNetwork != networkBefore) onNetworkChanged?.invoke()
        if (deviceName != nameBefore) onDeviceNameChanged?.invoke(deviceName)
    }

    companion object {
        private const val PREFS = "settings"
        private const val KEY_AUTOSTART = "autostart"
        private const val KEY_UPDATE_CHECK = "update_check"
        private const val KEY_SKIP_NON_MUSIC = "skip_non_music"
        private const val KEY_SKIP_SPONSORED = "skip_sponsored"
        private const val KEY_ALLOW_NETWORK = "allow_network"
        private const val KEY_TV_EFFECTS = "tv_effects"
        private const val KEY_TV_BURN_IN = "tv_burn_in"
        private const val KEY_TV_BAR_STYLE = "tv_bar_style"
        private const val KEY_FX_RESET_AT = "fx_reset_at"
        private const val KEY_TV_FX = "tv_fx"
        private const val KEY_LYRICS_OFFSET = "lyrics_offset_ms"
        private const val KEY_DEVICE_NAME = "device_name"
        const val MAX_NAME = 40
        const val LYRICS_OFFSET_MAX = 2000
        /** 0.4 s earlier: what sounded right on a TV box over HDMI, the common case. */
        const val LYRICS_OFFSET_DEFAULT = 400
        // "high"…"off" are the fixed levels of earlier versions, still understood by the page.
        val EFFECTS = setOf("auto", "custom", "high", "medium", "low", "off")
        /** The spectrum's looks (the web UI's BAR_STYLES). */
        val BAR_STYLES = setOf("bars", "peaks", "curve", "waves")
        /** The full-screen effects that can be switched one by one (see the web UI's `EFFECTS`). */
        val FX_KEYS = listOf("drift", "beat", "glow", "pulse", "float", "bars", "smooth")
    }
}
