/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.server

import android.os.SystemClock
import android.util.Base64
import jezaus.tevas.luneplayer.playback.Spectrum
import java.io.InputStream

/**
 * The visualiser's feed as Server-Sent Events: one `data: <base64 bands>` event every
 * [FRAME_MS] while there is sound, a keep-alive every [IDLE_MS] while there isn't. One long-lived
 * response instead of a request per frame (which a TV box can't serve fast enough).
 *
 * Served as NanoHTTPD's chunked body: [read] blocks until the next frame is due. NanoHTTPD closes
 * the stream when the client goes away, and the stream ends itself after [MAX_LIFETIME_MS] so a
 * forgotten browser tab can't hold a server thread for ever (EventSource reconnects on its own).
 */
class SpectrumStream : InputStream() {

    @Volatile private var closed = false
    private val started = SystemClock.elapsedRealtime()
    private var pending = "retry: 1000\n\n".toByteArray()
    private var offset = 0
    private var last: ByteArray? = null
    private var lastSentAt = 0L
    private var nextAt = SystemClock.elapsedRealtime()

    override fun read(): Int {
        val one = ByteArray(1)
        return if (read(one, 0, 1) <= 0) -1 else one[0].toInt() and 0xff
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (len == 0) return 0
        while (offset >= pending.size) {
            if (closed || SystemClock.elapsedRealtime() - started > MAX_LIFETIME_MS) return -1
            nextFrame()
        }
        val n = minOf(len, pending.size - offset)
        System.arraycopy(pending, offset, b, off, n)
        offset += n
        return n
    }

    /** Waits for the next frame time, then queues an event (or nothing, while unchanged). */
    private fun nextFrame() {
        val wait = nextAt - SystemClock.elapsedRealtime()
        if (wait > 0) Thread.sleep(wait)
        nextAt = maxOf(nextAt + FRAME_MS, SystemClock.elapsedRealtime())
        val bands = Spectrum.current()
        val now = SystemClock.elapsedRealtime()
        val same = last?.contentEquals(bands) == true
        if (same && now - lastSentAt < IDLE_MS) return
        last = bands
        lastSentAt = now
        pending = ("data: " + Base64.encodeToString(bands, Base64.NO_WRAP) + "\n\n").toByteArray()
        offset = 0
    }

    override fun available(): Int = pending.size - offset

    override fun close() {
        closed = true
    }

    companion object {
        const val MIME = "text/event-stream"
        private const val FRAME_MS = 25L // 40 updates a second; the page smooths between them
        private const val IDLE_MS = 1000L
        private const val MAX_LIFETIME_MS = 15 * 60_000L
    }
}
