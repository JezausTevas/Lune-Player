/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.pow

/**
 * Reverb settings, as in Limusic (`player::Reverb`). Dry and wet are independent levels, not a
 * crossfade.
 */
data class ReverbConfig(
    val enabled: Boolean = false,
    /** 1..6: small, medium, large room; medium, large hall; plate. */
    val preset: Int = 3,
    val dry: Int = 100,
    val wet: Int = 25,
    /** Nominal RT60, seconds. */
    val decay: Double = 1.1,
    /** Extra delay of the wet signal, ms. */
    val preDelay: Int = 0,
    /** High cut of the wet signal, Hz. */
    val damping: Int = 8000,
    /** Level of the first 80 ms of the room, relative to its later tail, %. */
    val reflections: Int = 100,
) {
    /** What the room itself depends on: a change rebuilds it (and resets its tail). */
    fun roomKey() = listOf(preset, decay, preDelay, damping, reflections)

    fun toJson(): JSONObject = JSONObject()
        .put("enabled", enabled).put("preset", preset).put("dry", dry).put("wet", wet)
        .put("decay", decay).put("preDelay", preDelay).put("damping", damping).put("reflections", reflections)

    companion object {
        /** Each room's natural length (Limusic's REVERB_DECAYS). */
        val ROOM_DECAYS = doubleArrayOf(0.4, 0.7, 1.1, 1.8, 3.2, 1.8)

        fun from(o: JSONObject?, base: ReverbConfig = ReverbConfig()): ReverbConfig {
            if (o == null) return base
            return ReverbConfig(
                enabled = if (o.has("enabled")) o.optBoolean("enabled") else base.enabled,
                preset = o.optInt("preset", base.preset).coerceIn(1, 6),
                dry = o.optInt("dry", base.dry).coerceIn(0, 100),
                wet = o.optInt("wet", base.wet).coerceIn(0, 100),
                decay = o.optDouble("decay", base.decay).takeIf { it.isFinite() }?.coerceIn(0.1, 10.0) ?: base.decay,
                preDelay = o.optInt("preDelay", base.preDelay).coerceIn(0, 200),
                damping = o.optInt("damping", base.damping).coerceIn(500, 20000),
                reflections = o.optInt("reflections", base.reflections).coerceIn(0, 100),
            )
        }
    }
}

/** One output channel of the upmix: how much of the left and right input, delayed, filtered. */
data class MixChannel(
    val l: Double,
    val r: Double,
    /** ms */
    val delay: Double = 0.0,
    /** Low-pass, Hz (0: none). The LFE channel's crossover, or a surround's high cut. */
    val lowpass: Int = 0,
) {
    fun toJson(): JSONObject = JSONObject().put("l", l).put("r", r).put("delay", delay).put("lowpass", lowpass)

    companion object {
        fun from(o: JSONObject) = MixChannel(
            l = o.optDouble("l", 0.0).finiteOr(0.0).coerceIn(-2.0, 2.0),
            r = o.optDouble("r", 0.0).finiteOr(0.0).coerceIn(-2.0, 2.0),
            delay = o.optDouble("delay", 0.0).finiteOr(0.0).coerceIn(0.0, 50.0),
            lowpass = o.optInt("lowpass", 0).let { if (it <= 0) 0 else it.coerceIn(40, 20000) },
        )
    }
}

/**
 * Stereo to 5.1 or 7.1. [channels] are in Android's order: FL FR FC LFE BL BR (+ SL SR for 7.1).
 * [preset] only names where the matrix came from (the page keeps the presets).
 */
data class UpmixConfig(
    val layout: String = STEREO,
    val preset: String = "",
    val channels: List<MixChannel> = emptyList(),
    val gainDb: Double = 0.0,
) {
    val channelCount: Int get() = when (layout) { L51 -> 6; L71 -> 8; else -> 2 }

    fun toJson(): JSONObject = JSONObject()
        .put("layout", layout).put("preset", preset).put("gainDb", gainDb)
        .put("channels", JSONArray(channels.map { it.toJson() }))

    companion object {
        const val STEREO = "stereo"
        const val L51 = "5.1"
        const val L71 = "7.1"

        fun from(o: JSONObject?, base: UpmixConfig = UpmixConfig()): UpmixConfig {
            if (o == null) return base
            val layout = o.optString("layout", base.layout).takeIf { it in setOf(STEREO, L51, L71) } ?: base.layout
            val count = when (layout) { L51 -> 6; L71 -> 8; else -> 0 }
            val given = o.optJSONArray("channels")
            val channels = when {
                count == 0 -> emptyList()
                given != null && given.length() == count -> List(count) { MixChannel.from(given.getJSONObject(it)) }
                base.channels.size == count -> base.channels
                else -> defaultMatrix(count)
            }
            return UpmixConfig(
                layout = layout,
                preset = o.optString("preset", base.preset).take(40),
                channels = channels,
                gainDb = o.optDouble("gainDb", base.gainDb).finiteOr(0.0).coerceIn(-12.0, 6.0),
            )
        }

        /** Something sensible when a layout is picked without a matrix: stereo on every speaker pair. */
        fun defaultMatrix(count: Int): List<MixChannel> {
            val base = listOf(
                MixChannel(1.0, 0.0), MixChannel(0.0, 1.0), MixChannel(0.5, 0.5),
                MixChannel(0.5, 0.5, lowpass = 120), MixChannel(0.7, 0.0, 10.0), MixChannel(0.0, 0.7, 10.0),
            )
            return if (count == 8) base + listOf(MixChannel(0.7, 0.0, 5.0), MixChannel(0.0, 0.7, 5.0)) else base
        }
    }
}

/**
 * A 10-band graphic equalizer, one band per octave from 31 Hz to 16 kHz, each ±12 dB, after a
 * preamp (−12..+6 dB) that makes room for boosts. [preset] only names where the gains came from.
 */
data class EqConfig(
    val enabled: Boolean = false,
    val preset: String = "flat",
    val preampDb: Double = 0.0,
    val gains: List<Double> = List(BANDS.size) { 0.0 },
) {
    fun toJson(): JSONObject = JSONObject()
        .put("enabled", enabled).put("preset", preset).put("preamp", preampDb)
        .put("gains", JSONArray(gains))

    companion object {
        /** Centre frequencies, Hz (ISO octave bands). */
        val BANDS = doubleArrayOf(31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)

        fun from(o: JSONObject?, base: EqConfig = EqConfig()): EqConfig {
            if (o == null) return base
            val given = o.optJSONArray("gains")
            val gains = if (given != null && given.length() == BANDS.size) {
                List(BANDS.size) { (Math.round(given.optDouble(it, 0.0).finiteOr(0.0) * 2) / 2.0).coerceIn(-12.0, 12.0) }
            } else base.gains
            return EqConfig(
                enabled = if (o.has("enabled")) o.optBoolean("enabled") else base.enabled,
                preset = o.optString("preset", base.preset).take(40),
                preampDb = o.optDouble("preamp", base.preampDb).finiteOr(0.0).coerceIn(-12.0, 6.0),
                gains = gains,
            )
        }
    }
}

private fun Double.finiteOr(fallback: Double) = if (isFinite()) this else fallback

/**
 * The TV's sound effects: tempo, pitch, reverb (Limusic's "Tempo, Pitch & Reverb"), the equalizer and the upmix,
 * with presets saved by the user. Kept across restarts, unlike Limusic's (a TV is set up once).
 * The audio thread reads [reverb] and [upmix] directly; the player applies [speed] and [semitones].
 */
class AudioFx(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Volatile var speed = 1.0; private set
    @Volatile var semitones = 0; private set
    @Volatile var reverb = ReverbConfig(); private set
    @Volatile var upmix = UpmixConfig(); private set
    @Volatile var eq = EqConfig(); private set
    private var presets = JSONArray()
    /** Saved equalizer curves: a name, a preamp and the band gains. */
    private var eqPresets = JSONArray()
    /** Saved upmix matrices: a name, a layout (5.1 / 7.1), the output level and the channels. */
    private var upmixPresets = JSONArray()

    /**
     * The output picked in Surround ([deviceKey]: type and address, which survive a reconnect and a
     * restart, unlike the device's id); empty: Android's choice. One that isn't connected now
     * leaves it to Android until it's back.
     */
    @Volatile var outputDevice: String = prefs.getString(KEY_OUTPUT, "") ?: ""; private set

    /** Tempo or pitch changed: give them to the player (any thread). */
    @Volatile var onPlaybackParams: ((speed: Float, pitch: Float) -> Unit)? = null
    /** The number of output channels changed: the audio output has to be set up again. */
    @Volatile var onLayoutChanged: (() -> Unit)? = null
    @Volatile var onChanged: (() -> Unit)? = null
    /** The output picked changed: route the player to [preferredDevice]. */
    @Volatile var onOutputDeviceChanged: (() -> Unit)? = null

    val pitch: Float get() = 2.0.pow(semitones / 12.0).toFloat()

    /** Stereo upmixed to 5.1 or 7.1: the volume is [upmixVolume] then, not the system's. */
    val upmixing: Boolean get() = upmix.channelCount > 2

    /**
     * 0..100: the volume while [upmixing], applied after the matrix (VolumeProcessor). Follows the
     * system's media volume (PlaybackController.followSystemVolume), which a multichannel HDMI
     * output doesn't obey itself; set directly only where that volume is fixed.
     */
    @Volatile var upmixVolume = prefs.getInt(KEY_UPMIX_VOLUME, 100); private set

    /** Read live by the audio thread; saved for the next start. */
    fun setUpmixVolume(percent: Int) {
        upmixVolume = percent.coerceIn(0, 100)
        prefs.edit().putInt(KEY_UPMIX_VOLUME, upmixVolume).apply()
    }

    init {
        runCatching { JSONObject(prefs.getString(KEY, "{}")!!) }.getOrNull()?.let { apply(it, save = false) }
    }

    @Synchronized
    fun update(changes: JSONObject) = apply(changes, save = true)

    @Synchronized
    private fun apply(o: JSONObject, save: Boolean) {
        val before = Triple(speed, semitones, upmix.channelCount)
        if (o.has("speed")) speed = (Math.round(o.optDouble("speed", speed).finiteOr(1.0) * 100) / 100.0).coerceIn(0.5, 2.0)
        if (o.has("semitones")) semitones = o.optInt("semitones", semitones).coerceIn(-12, 12)
        if (o.has("reverb")) reverb = ReverbConfig.from(o.optJSONObject("reverb"), reverb)
        if (o.has("upmix")) upmix = UpmixConfig.from(o.optJSONObject("upmix"), upmix)
        if (o.has("eq")) eq = EqConfig.from(o.optJSONObject("eq"), eq)
        o.optJSONArray("presets")?.let { presets = cleanPresets(it) }
        o.optJSONArray("eqPresets")?.let { eqPresets = cleanNamed(it, ::eqPreset) }
        o.optJSONArray("upmixPresets")?.let { upmixPresets = cleanNamed(it, ::upmixPreset) }
        if (o.optBoolean("reset")) { speed = 1.0; semitones = 0; reverb = ReverbConfig() }
        val outputBefore = outputDevice
        if (o.has("outputDevice")) {
            outputDevice = o.optString("outputDevice").take(200)
            prefs.edit().putString(KEY_OUTPUT, outputDevice).apply()
        }
        if (save) {
            if (outputBefore != outputDevice) onOutputDeviceChanged?.invoke()
            prefs.edit().putString(KEY, toJson().toString()).apply()
            if (before.first != speed || before.second != semitones) onPlaybackParams?.invoke(speed.toFloat(), pitch)
            if (before.third != upmix.channelCount) onLayoutChanged?.invoke()
            onChanged?.invoke()
        }
    }

    /** Saved presets: a name and a sound, checked like Limusic's `readEffectPresets`. */
    private fun cleanPresets(given: JSONArray): JSONArray = cleanNamed(given) { p ->
        JSONObject()
            .put("speed", p.optDouble("speed", 1.0).finiteOr(1.0).coerceIn(0.5, 2.0))
            .put("semitones", p.optInt("semitones", 0).coerceIn(-12, 12))
            .put("reverb", ReverbConfig.from(p.optJSONObject("reverb")).toJson())
    }

    /** An equalizer preset's sound, checked as the equalizer's own settings are. */
    private fun eqPreset(p: JSONObject): JSONObject {
        val eq = EqConfig.from(p)
        return JSONObject().put("preamp", eq.preampDb).put("gains", JSONArray(eq.gains))
    }

    /** An upmix preset's matrix, checked as the upmix's own settings are; stereo isn't one. */
    private fun upmixPreset(p: JSONObject): JSONObject? {
        val u = UpmixConfig.from(p)
        if (u.channelCount == 2) return null
        return JSONObject().put("layout", u.layout).put("gainDb", u.gainDb)
            .put("channels", JSONArray(u.channels.map { it.toJson() }))
    }

    /**
     * Up to 40 presets, each a name (unique, ignoring case) and what [body] makes of the rest
     * (null: dropped).
     */
    private fun cleanNamed(given: JSONArray, body: (JSONObject) -> JSONObject?): JSONArray {
        val out = JSONArray()
        val names = HashSet<String>()
        for (i in 0 until minOf(given.length(), 40)) {
            val p = given.optJSONObject(i) ?: continue
            val name = p.optString("name").trim().take(80)
            if (name.isEmpty() || !names.add(name.lowercase())) continue
            out.put((body(p) ?: continue).put("name", name))
        }
        return out
    }

    @Synchronized
    fun toJson(): JSONObject = JSONObject()
        .put("speed", speed)
        .put("semitones", semitones)
        .put("reverb", reverb.toJson())
        .put("upmix", upmix.toJson())
        .put("eq", eq.toJson())
        .put("presets", JSONArray(presets.toString()))
        .put("eqPresets", JSONArray(eqPresets.toString()))
        .put("upmixPresets", JSONArray(upmixPresets.toString()))

    /**
     * For the page: the outputs connected (one per [deviceKey], each with the channel counts it
     * takes, empty if unknown), the one picked ([outputDevice], `missing` if it isn't connected),
     * and the one in use: the one picked, else, roughly, the most "external" one connected.
     */
    fun outputInfo(): JSONObject {
        val out = JSONObject().put("selected", outputDevice)
        val outputs = outputs()
        out.put("devices", JSONArray(outputs.map { (key, devices) ->
            val d = devices.first()
            JSONObject()
                .put("id", key)
                .put("type", deviceName(d.type))
                .put("name", productName(d))
                .put("channelCounts", JSONArray(channelCounts(devices)))
        }))
        val picked = outputs[outputDevice]
        if (outputDevice.isNotEmpty() && picked == null) out.put("missing", true)
        val inUse = picked ?: outputs.values.maxByOrNull { rank(it.first().type) } ?: return out
        val d = inUse.first()
        out.put("device", deviceName(d.type))
        out.put("channelCounts", JSONArray(channelCounts(inUse)))
        out.put("name", productName(d))
        return out
    }

    /** The output to route to: the one picked, if it's connected; null leaves it to Android. */
    fun preferredDevice(): AudioDeviceInfo? =
        outputDevice.takeIf { it.isNotEmpty() }?.let { outputs()[it]?.first() }

    /**
     * The outputs music can play through, by [deviceKey]. A device can be listed more than once
     * (an HDMI port per format, say): those are one output here.
     */
    private fun outputs(): Map<String, List<AudioDeviceInfo>> {
        val am = app.getSystemService(AudioManager::class.java) ?: return emptyMap()
        return am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink && rank(it.type) > 0 }
            .sortedByDescending { rank(it.type) }
            .groupBy(::deviceKey)
    }

    private fun channelCounts(devices: List<AudioDeviceInfo>) =
        devices.flatMap { it.channelCounts.toList() }.distinct().sorted()

    private fun deviceKey(d: AudioDeviceInfo): String {
        val address = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) d.address.orEmpty() else ""
        return if (address.isEmpty()) "${d.type}" else "${d.type}:$address"
    }

    private fun productName(d: AudioDeviceInfo): String {
        val name = d.productName?.toString()?.trim().orEmpty()
        // Built-in outputs carry the box's model as their name: no help in telling them apart.
        return if (name.isEmpty() || name == Build.MODEL) "" else name
    }

    // 0: not somewhere to play music (the earpiece, a phone line, a remote submix, ...).
    private fun rank(type: Int) = when (type) {
        AudioDeviceInfo.TYPE_HDMI, AudioDeviceInfo.TYPE_HDMI_ARC, TYPE_HDMI_EARC -> 6
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> 5
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> 4
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST -> 3
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_LINE_ANALOG, AudioDeviceInfo.TYPE_AUX_LINE, AudioDeviceInfo.TYPE_DOCK -> 2
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 1
        else -> 0
    }

    private fun deviceName(type: Int) = when (type) {
        AudioDeviceInfo.TYPE_HDMI -> "HDMI"
        AudioDeviceInfo.TYPE_HDMI_ARC -> "HDMI ARC"
        TYPE_HDMI_EARC -> "HDMI eARC"
        AudioDeviceInfo.TYPE_LINE_DIGITAL -> "S/PDIF"
        AudioDeviceInfo.TYPE_USB_DEVICE, AudioDeviceInfo.TYPE_USB_HEADSET, AudioDeviceInfo.TYPE_USB_ACCESSORY -> "USB audio"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth"
        TYPE_BLE_HEADSET, TYPE_BLE_SPEAKER, TYPE_BLE_BROADCAST -> "Bluetooth LE"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_WIRED_HEADSET -> "Headphones"
        AudioDeviceInfo.TYPE_LINE_ANALOG -> "Line out"
        AudioDeviceInfo.TYPE_AUX_LINE -> "AUX out"
        AudioDeviceInfo.TYPE_DOCK -> "Dock"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Speaker"
        else -> "Audio output"
    }

    companion object {
        private const val PREFS = "audio"
        private const val KEY = "fx"
        private const val KEY_UPMIX_VOLUME = "upmix_volume"
        private const val KEY_OUTPUT = "output_device"

        // Newer than minSdk's constants.
        private const val TYPE_BLE_HEADSET = 26
        private const val TYPE_BLE_SPEAKER = 27
        private const val TYPE_HDMI_EARC = 29
        private const val TYPE_BLE_BROADCAST = 30
    }
}
