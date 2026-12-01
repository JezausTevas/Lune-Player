/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import android.os.SystemClock
import org.json.JSONObject

/**
 * The latest player state, shared between the main thread (which publishes it) and the web
 * server's request threads (which long-poll it). Plays the role of Limusic's Tauri events
 * (`queue-changed`, `now-playing`, `playback-state`, `position`, `volume`, ...).
 *
 * Position is not versioned: it is anchored (position + when + playing) so a request computes it
 * fresh, and clients interpolate between polls. That keeps a version bump to real changes only.
 */
class StateHub {
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN") // wait/notify needs a java.lang.Object
    private val lock = Object()
    private var version = 0L
    private var state = JSONObject()

    /**
     * This server run. [version] starts over at every start, so clients must not compare versions
     * across runs (an old page would ignore every new state as "older").
     */
    private val epoch = System.currentTimeMillis()

    /** Which app build serves the page (its install time): a page from another build reloads. */
    @Volatile var build = 0L

    private var anchorPos = 0L
    private var anchorAt = 0L
    private var anchorPlaying = false
    private var anchorSpeed = 1f
    private var durationMs = 0L

    fun publish(newState: JSONObject, positionMs: Long, playing: Boolean, duration: Long, speed: Float = 1f) {
        synchronized(lock) {
            version++
            state = newState
            setAnchor(positionMs, playing, duration, speed)
            lock.notifyAll()
        }
    }

    fun updateAnchor(positionMs: Long, playing: Boolean, duration: Long, speed: Float = 1f) {
        synchronized(lock) { setAnchor(positionMs, playing, duration, speed) }
    }

    private fun setAnchor(positionMs: Long, playing: Boolean, duration: Long, speed: Float) {
        anchorPos = positionMs
        anchorAt = SystemClock.elapsedRealtime()
        anchorPlaying = playing
        anchorSpeed = speed
        durationMs = duration
    }

    /** Current state; blocks up to [timeoutMs] while the version still equals [sinceVersion]. */
    fun await(sinceVersion: Long?, timeoutMs: Long): JSONObject {
        synchronized(lock) {
            if (sinceVersion != null) {
                val deadline = SystemClock.elapsedRealtime() + timeoutMs
                while (version == sinceVersion) {
                    val remaining = deadline - SystemClock.elapsedRealtime()
                    if (remaining <= 0) break
                    lock.wait(remaining)
                }
            }
            return snapshotLocked()
        }
    }

    fun snapshot(): JSONObject = synchronized(lock) { snapshotLocked() }

    private fun snapshotLocked(): JSONObject {
        val out = JSONObject(state.toString())
        out.put("version", version)
        out.put("epoch", epoch)
        out.put("build", build)
        out.put("positionMs", positionLocked())
        out.put("durationMs", durationMs)
        // When positionMs was true, on this device's clock: a client tells by it how long this
        // answer took to arrive compared with its quickest ones, and moves the position on by that.
        out.put("serverTime", SystemClock.elapsedRealtime())
        return out
    }

    private fun positionLocked(): Long {
        var pos = anchorPos
        if (anchorPlaying) pos += ((SystemClock.elapsedRealtime() - anchorAt) * anchorSpeed).toLong()
        if (durationMs > 0) pos = pos.coerceAtMost(durationMs)
        return pos.coerceAtLeast(0)
    }
}
