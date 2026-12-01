/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.cec

import android.content.Context
import android.os.Build
import android.util.Log
import dadb.AdbAuthException
import dadb.AdbConnectException
import dadb.AdbKeyPair
import dadb.Dadb
import dadb.InstallResult
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/**
 * Turns the TV and the sound system on and off and changes their volume over HDMI-CEC.
 *
 * Android lets only system apps and the shell use HDMI-CEC, so Lune connects to the device's own
 * ADB (127.0.0.1:5555, there once USB/network debugging is on) with a key of its own, approved
 * once on the screen ("Allow USB debugging?"), and runs [CecShell] from its apk as the shell user.
 * On a rooted device it can use `su` instead ([METHOD_ROOT]): no debugging needed, and root may
 * use HDMI-CEC as well.
 * Only the fixed commands below are ever run: nothing from a request reaches the shell unchecked.
 *
 * Blocking (ADB, and the shell starting a VM): call off the main thread.
 */
class HdmiCec(context: Context) {

    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val keyDir = File(app.filesDir, "adb")
    private val privateKey = File(keyDir, "adbkey")
    private val publicKey = File(keyDir, "adbkey.pub")
    private val lock = Any()
    private var adb: Dadb? = null

    /**
     * The device has HDMI-CEC at all: Android runs its HDMI-CEC service only where the device
     * declares the feature (TVs and set-top boxes; not phones or tablets). And dadb's keys need
     * java.util.Base64 (Android 8).
     */
    val supported: Boolean by lazy {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            app.packageManager.hasSystemFeature(FEATURE_HDMI_CEC)
    }

    /** How commands reach the shell: [METHOD_ADB] or [METHOD_ROOT], null until set up. */
    val method: String?
        get() = prefs.getString(KEY_METHOD, null)
            ?: METHOD_ADB.takeIf { prefs.getBoolean(KEY_SET_UP, false) } // set up before root existed

    /** Lune's key was approved on the screen, or root was granted, at least once. */
    val isSetUp: Boolean get() = method != null

    /**
     * [METHOD_ADB]: connects to ADB, which asks on the screen to allow Lune's key. [METHOD_ROOT]:
     * asks for root, which the root manager (Magisk, KernelSU…) may ask about on the screen. Waits
     * up to a minute for an answer. Then the state, as [status].
     */
    fun setUp(how: String = METHOD_ADB): JSONObject = synchronized(lock) {
        check(supported) { "This device has no HDMI-CEC (or runs Android older than 8)" }
        require(how == METHOD_ADB || how == METHOD_ROOT) { "method must be adb or root" }
        close()
        if (how == METHOD_ROOT) {
            val id = su("id -u", APPROVE_TIMEOUT_MS.toLong()).trim()
            if (id.lines().lastOrNull()?.trim() != "0") {
                throw IOException("Root wasn't granted${id.takeIf { it.isNotEmpty() }?.let { ": ${it.take(200)}" } ?: ""}")
            }
            prefs.edit().putString(KEY_METHOD, METHOD_ROOT).putBoolean(KEY_SET_UP, true).apply()
            return@synchronized statusLocked()
        }
        if (!privateKey.exists()) AdbKeyPair.generate(privateKey, publicKey)
        val d = Dadb.create(HOST, PORT, AdbKeyPair.read(privateKey, publicKey), CONNECT_TIMEOUT_MS, APPROVE_TIMEOUT_MS)
        try {
            val r = d.shell("echo ok")
            if (r.exitCode != 0) throw IOException(r.allOutput.trim())
        } catch (e: IOException) {
            runCatching { d.close() }
            throw IOException(explain(e), e)
        }
        runCatching { d.close() } // later commands use the shorter timeout
        prefs.edit().putString(KEY_METHOD, METHOD_ADB).putBoolean(KEY_SET_UP, true).apply()
        statusLocked()
    }

    /**
     * Forgets the key and the chosen method: ADB (or root) has to be allowed again. (Revoke it on
     * the device, or in the root manager, to lock Lune out.)
     */
    fun forget(): JSONObject = synchronized(lock) {
        close()
        privateKey.delete()
        publicKey.delete()
        prefs.edit().remove(KEY_SET_UP).remove(KEY_METHOD).apply()
        statusLocked()
    }

    /**
     * `{supported, setUp, ...CecShell's status}`: this device's CEC role and the devices it knows
     * of, or `error` if they couldn't be asked.
     */
    fun status(): JSONObject = synchronized(lock) { statusLocked() }

    private fun statusLocked(): JSONObject {
        val base = JSONObject().put("supported", supported).put("setUp", isSetUp).put("method", method ?: JSONObject.NULL)
        if (!supported || !isSetUp) return base
        return try {
            val s = cecShell("status")
            for (k in s.keys()) if (k != "ok") base.put(k, s.get(k))
            base
        } catch (e: IOException) {
            base.put("error", e.message)
        }
    }

    /** [address]: a CEC logical address (0 TV, 5 audio system, 15 everyone). */
    fun power(address: Int, on: Boolean) = synchronized(lock) {
        require(address in 0..15) { "address must be 0–15" }
        try {
            cecShell(if (on) "on" else "standby", address.toString())
        } catch (e: UnsupportedCec) {
            // A TV that misses One Touch Play through the service: the shell's own command, or a
            // wake-up, which makes a sleeping box announce itself (and so turn the TV on).
            if (!(on && address == 0)) throw e
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) shell("cmd hdmi_control onetouchplay")
            else shell("input keyevent KEYCODE_WAKEUP")
        }
    }

    /** [key]: "up", "down" or "mute". */
    fun volume(key: String) = synchronized(lock) {
        val (cec, keyEvent) = when (key) {
            "up" -> "volume_up" to "KEYCODE_VOLUME_UP"
            "down" -> "volume_down" to "KEYCODE_VOLUME_DOWN"
            "mute" -> "mute" to "KEYCODE_VOLUME_MUTE"
            else -> throw IllegalArgumentException("key must be up, down or mute")
        }
        try {
            cecShell("key", cec)
        } catch (_: UnsupportedCec) {
            // As if pressed on the remote: Android passes it on over CEC when "HDMI-CEC volume
            // control" is on, else it changes this device's own volume.
            shell("input keyevent $keyEvent")
        }
    }

    /**
     * Installs [apk] (an update of this app) through the shell, without Android's confirmation:
     * streamed over ADB, or `pm install` as root. Replacing the app ends this process, so a
     * successful install may never return. False when not set up; an IOException if it failed.
     */
    fun installApk(apk: File): Boolean = synchronized(lock) {
        when (method) {
            null -> false
            METHOD_ROOT -> {
                val out = su("pm install -r ${quote(apk.absolutePath)}", INSTALL_TIMEOUT_MS)
                if (!out.contains("Success")) throw IOException("Install failed: ${out.trim().take(300)}")
                true
            }
            else -> {
                // A connection of its own: the answer comes after the install, past the usual timeout.
                val d = Dadb.create(HOST, PORT, AdbKeyPair.read(privateKey, publicKey), CONNECT_TIMEOUT_MS, INSTALL_TIMEOUT_MS.toInt())
                val r = try {
                    d.install(apk, "-r")
                } catch (e: IOException) {
                    throw IOException(explain(e), e)
                } finally {
                    runCatching { d.close() }
                }
                if (r is InstallResult.Failure) throw IOException("Install failed: ${r.reason.trim().take(300)}")
                true
            }
        }
    }

    // --- ADB ----------------------------------------------------------------------------------

    private class UnsupportedCec(message: String) : IOException(message)

    /** Runs [CecShell] as the shell user; its JSON, or an IOException with its error. */
    private fun cecShell(vararg args: String): JSONObject {
        val apk = app.applicationInfo.sourceDir
        val out = shell("CLASSPATH=${quote(apk)} app_process / ${CecShell::class.java.name} ${args.joinToString(" ")}")
        val json = out.lineSequence().map { it.trim() }.lastOrNull { it.startsWith("{") }
            ?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: throw IOException("HDMI-CEC helper failed: ${out.trim().take(300)}")
        if (!json.optBoolean("ok")) {
            val message = json.optString("error").ifEmpty { "HDMI-CEC command failed" }
            throw if (json.optBoolean("unsupported")) UnsupportedCec(message) else IOException(message)
        }
        return json
    }

    private fun shell(command: String): String {
        val how = method ?: throw IllegalStateException("Set up TV control first")
        if (how == METHOD_ROOT) return su(command, COMMAND_TIMEOUT_MS.toLong())
        val r = try {
            connection().shell(command)
        } catch (e: IOException) {
            // A stale connection (adbd restarted, debugging switched off): once more, afresh.
            close()
            try {
                connection().shell(command)
            } catch (e2: IOException) {
                close()
                throw IOException(explain(e2), e2)
            }
        }
        Log.d(TAG, "$command → ${r.exitCode}")
        return r.output + r.errorOutput
    }

    /**
     * [command] as root through `su -c` (Magisk, KernelSU, SuperSU…); its output, stdout and
     * stderr together. A denied request or a missing `su` is an IOException.
     */
    private fun su(command: String, timeoutMs: Long): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) throw IllegalStateException("Needs Android 8 or later")
        val p = try {
            ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()
        } catch (e: IOException) {
            throw IOException("No su here: this device isn't rooted, or Lune can't see su", e)
        }
        p.outputStream.close()
        val out = StringBuilder()
        val reader = thread(name = "su-output") {
            runCatching { p.inputStream.bufferedReader().use { out.append(it.readText()) } }
        }
        if (!p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)) {
            p.destroy()
            throw IOException("Root didn't answer in time: allow Lune in the root manager")
        }
        reader.join(1_000) // (also makes what it read visible here)
        val text = out.toString()
        Log.d(TAG, "su: $command → ${p.exitValue()}")
        // The root manager's refusal: su gives up before running anything.
        if (p.exitValue() != 0 && text.contains("denied", ignoreCase = true) && !text.contains("{")) {
            throw IOException("Root was denied: allow Lune in the root manager")
        }
        return text
    }

    private fun connection(): Dadb = adb ?: Dadb.create(
        HOST, PORT, AdbKeyPair.read(privateKey, publicKey), CONNECT_TIMEOUT_MS, COMMAND_TIMEOUT_MS,
    ).also { adb = it }

    private fun close() {
        runCatching { adb?.close() }
        adb = null
    }

    private fun explain(e: IOException): String = when (e) {
        is AdbConnectException -> "Couldn't reach this device's debugging connection (port $PORT). " +
            "Turn on USB debugging (and network debugging, if listed) in Developer options."
        is AdbAuthException -> "Lune wasn't allowed: choose Allow (with “Always allow”) when the screen asks."
        else -> e.message ?: e.javaClass.simpleName
    }

    private fun quote(s: String) = "'" + s.replace("'", "'\\''") + "'"

    companion object {
        private const val TAG = "HdmiCec"
        private const val PREFS = "cec"
        private const val KEY_SET_UP = "set_up"
        private const val KEY_METHOD = "method"
        /** PackageManager.FEATURE_HDMI_CEC, a system-API constant. */
        private const val FEATURE_HDMI_CEC = "android.hardware.hdmi.cec"
        /** Through the device's own ADB (debugging on). */
        const val METHOD_ADB = "adb"
        /** Through `su`, on a rooted device. */
        const val METHOD_ROOT = "root"
        private const val HOST = "127.0.0.1"
        private const val PORT = 5555
        private const val CONNECT_TIMEOUT_MS = 3_000
        /** Time to answer "Allow USB debugging?" (or the root manager's prompt) on the screen. */
        private const val APPROVE_TIMEOUT_MS = 60_000
        /** One Touch Play waits up to 10 s for the TV; the shell's VM takes a moment to start. */
        private const val COMMAND_TIMEOUT_MS = 20_000
        /** Installing an update: dex optimisation can take a while on a slow box. */
        private const val INSTALL_TIMEOUT_MS = 180_000L
    }
}
