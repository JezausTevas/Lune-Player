/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.cec

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import org.json.JSONArray
import org.json.JSONObject
import java.lang.reflect.InvocationTargetException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.exitProcess

/**
 * The HDMI-CEC side of HdmiCec, run as the `shell` user over the device's own ADB:
 *
 *     CLASSPATH=<this app's apk> app_process / jezaus.tevas.luneplayer.cec.CecShell <command> [args]
 *
 * The shell holds android.permission.HDMI_CEC, which only system apps get otherwise, so this
 * talks to the HDMI-CEC service (IHdmiControlService, a hidden interface) directly. Not an app
 * process: no Context, and no hidden-API restrictions. Prints one line of JSON.
 *
 * Commands:
 * - `status`: this device's CEC role, address and the devices it knows of.
 * - `standby <address>`: <Standby> to a logical address (0 TV, 5 audio system, 15 everyone).
 * - `on <address>`: the TV (0) by One Touch Play, which also switches it to this device;
 *   anything else by <User Control Pressed> "Power On Function".
 * - `key <volume_up|volume_down|mute>`: to whatever plays the sound (the audio system when
 *   System Audio Mode is on, else the TV), as the framework routes volume keys.
 */
object CecShell {

    @JvmStatic
    fun main(args: Array<String>) {
        val out = try {
            JSONObject().put("ok", true).also { run(args.toList(), it) }
        } catch (t: Throwable) {
            val e = if (t is InvocationTargetException) t.targetException else t
            JSONObject().put("ok", false).put("error", e.message ?: e.javaClass.simpleName)
                .put("unsupported", e is UnsupportedOperationException)
        }
        println(out)
        System.out.flush()
        exitProcess(if (out.optBoolean("ok")) 0 else 1)
    }

    private fun run(args: List<String>, out: JSONObject) {
        when (args.firstOrNull()) {
            "status" -> status(out)
            "standby" -> {
                val address = address(args.getOrNull(1))
                // Android 11+. Before that only "the TV" (where a source sends its <Standby>).
                if (has("powerOffRemoteDevice")) call("powerOffRemoteDevice", address, POWER_STATUS_UNKNOWN)
                else if (address == ADDR_TV) call("sendStandby", localType(), 0)
                else throw UnsupportedOperationException("Turning off other devices needs Android 11 or later")
            }
            "on" -> {
                val address = address(args.getOrNull(1))
                if (address == ADDR_TV) {
                    val result = withCallback { call("oneTouchPlay", it) }
                    out.put("result", result)
                    if (result != RESULT_SUCCESS) error("The TV didn't respond (${resultName(result)})")
                } else if (has("powerOnRemoteDevice")) {
                    call("powerOnRemoteDevice", address, POWER_STATUS_UNKNOWN)
                } else {
                    throw UnsupportedOperationException("Turning on other devices needs Android 11 or later")
                }
            }
            "key" -> {
                val keyCode = when (args.getOrNull(1)) {
                    "volume_up" -> KEYCODE_VOLUME_UP
                    "volume_down" -> KEYCODE_VOLUME_DOWN
                    "mute" -> KEYCODE_VOLUME_MUTE
                    else -> throw IllegalArgumentException("unknown key ${args.getOrNull(1)}")
                }
                // Android 11+ sends volume keys where the sound is; before, keys only go to the TV.
                val method = if (has("sendVolumeKeyEvent")) "sendVolumeKeyEvent" else "sendKeyEvent"
                val type = localType()
                call(method, type, keyCode, true)
                call(method, type, keyCode, false)
            }
            else -> throw IllegalArgumentException("usage: status | standby <addr> | on <addr> | key <name>")
        }
    }

    private fun status(out: JSONObject) {
        val types = (call("getSupportedTypes") as? IntArray)?.toList().orEmpty()
        out.put("types", JSONArray(types))
        out.put("physicalAddress", runCatching { call("getPhysicalAddress") as Int }.getOrDefault(-1))
        runCatching { call("getSystemAudioMode") as Boolean }.onSuccess { out.put("systemAudio", it) }
        // Android 12+ keeps the CEC network for every role; before, only a TV did (empty here).
        val devices = runCatching { call("getDeviceList") as? List<*> }.getOrNull().orEmpty()
        out.put("devices", JSONArray(devices.filterNotNull().map(::deviceJson)))
        runCatching { call("getActiveSource") }.getOrNull()?.let { out.put("activeSource", deviceJson(it)) }
        out.put("api", android.os.Build.VERSION.SDK_INT)
        out.put("canPowerOthers", has("powerOffRemoteDevice"))
    }

    /** HdmiDeviceInfo, a hidden class, read by its getters. */
    private fun deviceJson(info: Any): JSONObject {
        fun get(name: String): Any? = runCatching { info.javaClass.getMethod(name).invoke(info) }.getOrNull()
        return JSONObject()
            .put("address", get("getLogicalAddress"))
            .put("name", get("getDisplayName"))
            .put("type", get("getDeviceType"))
            .put("physicalAddress", get("getPhysicalAddress"))
            .put("vendorId", get("getVendorId"))
            .put("power", get("getDevicePowerStatus"))
    }

    // --- the service --------------------------------------------------------------------------

    private val service: Any by lazy {
        val binder = Class.forName("android.os.ServiceManager")
            .getMethod("getService", String::class.java)
            .invoke(null, "hdmi_control") as? IBinder
            ?: throw UnsupportedOperationException("This device has no HDMI-CEC service")
        Class.forName("android.hardware.hdmi.IHdmiControlService\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder)!!
    }

    private fun has(name: String) = service.javaClass.methods.any { it.name == name }

    private fun call(name: String, vararg args: Any?): Any? {
        val m = service.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.size == args.size }
            ?: throw UnsupportedOperationException("$name isn't available on this Android version")
        return try {
            m.invoke(service, *args)
        } catch (e: InvocationTargetException) {
            throw e.targetException
        }
    }

    /** What this device is on the CEC bus: a playback device (a TV box), else its first role. */
    private fun localType(): Int {
        val types = (call("getSupportedTypes") as? IntArray)?.toList().orEmpty()
        return if (DEVICE_PLAYBACK in types) DEVICE_PLAYBACK
        else types.firstOrNull() ?: throw UnsupportedOperationException("HDMI-CEC is off or not supported here")
    }

    private fun address(arg: String?): Int =
        arg?.toIntOrNull()?.takeIf { it in 0..15 } ?: throw IllegalArgumentException("address must be 0–15")

    /**
     * Calls [block] with an IHdmiControlCallback and waits for its result. The callback is a hidden
     * interface: its Stub's asInterface() wraps our plain Binder in a proxy, so the service's
     * onComplete(int) arrives at [Binder.onTransact] (on a binder thread, which app_process runs).
     * Never null: the service would call it regardless.
     */
    private fun withCallback(block: (Any) -> Unit): Int {
        val done = CountDownLatch(1)
        val result = AtomicInteger(RESULT_TIMEOUT)
        val binder = object : Binder() {
            override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
                if (code == FIRST_CALL_TRANSACTION) {
                    data.enforceInterface(CALLBACK)
                    result.set(data.readInt())
                    done.countDown()
                    return true
                }
                return super.onTransact(code, data, reply, flags)
            }
        }
        val callback = Class.forName("$CALLBACK\$Stub")
            .getMethod("asInterface", IBinder::class.java)
            .invoke(null, binder)!!
        block(callback)
        done.await(CALLBACK_WAIT_S, TimeUnit.SECONDS)
        return result.get()
    }

    private fun resultName(r: Int) = when (r) {
        RESULT_TIMEOUT -> "timeout"
        2 -> "source not available"
        3 -> "target not available"
        5 -> "incorrect mode"
        6 -> "communication failed"
        else -> "error $r"
    }

    private const val CALLBACK = "android.hardware.hdmi.IHdmiControlCallback"
    private const val CALLBACK_WAIT_S = 10L

    // HdmiDeviceInfo / HdmiControlManager constants (public in the system SDK).
    private const val DEVICE_PLAYBACK = 4
    private const val ADDR_TV = 0
    private const val POWER_STATUS_UNKNOWN = -1
    private const val RESULT_SUCCESS = 0
    private const val RESULT_TIMEOUT = 1

    // android.view.KeyEvent
    private const val KEYCODE_VOLUME_UP = 24
    private const val KEYCODE_VOLUME_DOWN = 25
    private const val KEYCODE_VOLUME_MUTE = 164
}
