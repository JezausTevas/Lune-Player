/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.server

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Lune players find each other on the LAN with DNS-SD over mDNS (Android's NsdManager): each one
 * announces `_luneplayer._tcp` while it accepts network connections, and every one keeps a list of
 * the others, for the web UI's "Other players".
 */
class Discovery(context: Context, name: String, private val isTv: Boolean) {

    /** What this player announces itself as. */
    @Volatile var name: String = name
        private set

    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    private val main = Handler(Looper.getMainLooper())

    /** Another player: what it calls itself, where its web UI is, and whether it's a TV. */
    data class Peer(val name: String, val host: String, val port: Int, val tv: Boolean) {
        val url get() = "http://$host:$port/"
        fun toJson(): JSONObject = JSONObject().put("name", name).put("url", url).put("tv", tv)
    }

    private val peers = ConcurrentHashMap<String, Peer>() // by service name
    /** What our own announcement ended up called (NsdManager renames on a clash). */
    @Volatile private var ownName: String? = null
    @Volatile private var ownPort = 0

    fun peers(): List<Peer> = peers.values.sortedBy { it.name.lowercase() }

    fun toJson(): JSONArray = JSONArray(peers().map { it.toJson() })

    /** Is [host]:[port] one of the players found (so the app may open its page)? */
    fun isPeer(host: String?, port: Int): Boolean = peers.values.any { it.host == host && it.port == port }

    // --- announcing ourselves ------------------------------------------------------------------

    private var registration: NsdManager.RegistrationListener? = null

    /** A new name: announced again under it, if announcing now. */
    fun rename(newName: String) {
        if (newName == name) return
        name = newName
        if (registration != null) announce(ownPort)
    }

    /** Announce [port] (null: stop announcing, e.g. network control off). */
    fun announce(port: Int?) {
        registration?.let { runCatching { nsd.unregisterService(it) } }
        registration = null
        ownName = null
        if (port == null) return
        ownPort = port
        val info = NsdServiceInfo().apply {
            serviceName = name
            serviceType = TYPE
            this.port = port
            setAttribute("tv", if (isTv) "1" else "0")
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                ownName = info.serviceName
                peers.remove(info.serviceName)
                Log.i(TAG, "announced as \"${info.serviceName}\" on port $port")
            }
            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) { Log.w(TAG, "announce failed: $code") }
            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) {}
        }
        registration = listener
        runCatching { nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { Log.w(TAG, "announce failed: $it") }
    }

    // --- finding the others ----------------------------------------------------------------------

    private var discovery: NsdManager.DiscoveryListener? = null
    private var multicast: WifiManager.MulticastLock? = null
    // Older Androids resolve one service at a time: the rest wait their turn.
    private val toResolve = ArrayDeque<NsdServiceInfo>()
    private var resolving = false

    fun start() {
        if (discovery != null) return
        // Some Wi-Fi drivers drop multicast (mDNS) without this.
        multicast = wifi?.createMulticastLock("Lune:discovery")?.apply { setReferenceCounted(false); acquire() }
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) { Log.i(TAG, "looking for other players") }
            override fun onDiscoveryStopped(type: String) {}
            override fun onStartDiscoveryFailed(type: String, code: Int) { Log.w(TAG, "discovery failed: $code") }
            override fun onStopDiscoveryFailed(type: String, code: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                if (info.serviceName == ownName) return
                main.post { toResolve.addLast(info); resolveNext() }
            }
            override fun onServiceLost(info: NsdServiceInfo) {
                if (peers.remove(info.serviceName) != null) Log.i(TAG, "gone: ${info.serviceName}")
            }
        }
        discovery = listener
        runCatching { nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }
            .onFailure { Log.w(TAG, "discovery failed: $it"); discovery = null }
    }

    private fun resolveNext() {
        if (resolving) return
        val info = toResolve.removeFirstOrNull() ?: return
        resolving = true
        @Suppress("DEPRECATION") // the replacement (registerServiceInfoCallback) is API 34+
        nsd.resolveService(info, object : NsdManager.ResolveListener {
            override fun onServiceResolved(r: NsdServiceInfo) {
                @Suppress("DEPRECATION")
                val host = r.host?.hostAddress
                val self = r.serviceName == ownName || (host == Network.lanAddress() && r.port == ownPort)
                if (host != null && !host.contains(':') && !self) {
                    val tv = r.attributes["tv"]?.let { String(it) } == "1"
                    peers[r.serviceName] = Peer(r.serviceName, host, r.port, tv)
                    Log.i(TAG, "found \"${r.serviceName}\" at $host:${r.port}")
                }
                done()
            }
            override fun onResolveFailed(r: NsdServiceInfo, code: Int) {
                Log.d(TAG, "couldn't resolve ${r.serviceName}: $code")
                done()
            }
            private fun done() = main.post { resolving = false; resolveNext() }
        })
    }

    fun stop() {
        announce(null)
        discovery?.let { runCatching { nsd.stopServiceDiscovery(it) } }
        discovery = null
        multicast?.release()
        multicast = null
        peers.clear()
    }

    companion object {
        private const val TAG = "Discovery"
        const val TYPE = "_luneplayer._tcp."
    }
}
