/*
 * Lune Player — remote music player for Android TV.
 * Ported from Limusic (https://github.com/SimoHypers/limusic), GPL-3.0-or-later:
 * src-tauri/src/audioproxy.rs.
 */
package jezaus.tevas.luneplayer.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * Splits an open-ended read of a googlevideo URL into bounded ranges.
 *
 * googlevideo throttles a streaming download (`Range: bytes=X-`) to roughly 2x realtime, while a
 * bounded range (`bytes=X-Y`) is served at full speed (Limusic measured 32 KB/s vs 9.4 MB/s). ExoPlayer
 * opens progressive media open-ended, so this wrapper asks upstream for [chunkSize] at a time and
 * stitches the chunks back into one stream. Non-YouTube URLs pass straight through.
 */
@OptIn(UnstableApi::class)
class ChunkedDataSource(
    private val upstream: HttpDataSource,
    private val chunkSize: Long = 4L * 1024 * 1024,
) : DataSource {

    private var spec: DataSpec? = null
    private var chunked = false
    private var upstreamOpen = false

    /** Absolute offset of the next byte to hand out. */
    private var position = 0L

    /** Absolute exclusive end of what the caller asked for, or -1 while unknown. */
    private var end = -1L
    private var chunkRemaining = 0L

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        chunked = isYouTubeStream(dataSpec.uri)
        if (!chunked) {
            upstreamOpen = true
            return upstream.open(dataSpec)
        }
        position = dataSpec.position
        end = if (dataSpec.length != C.LENGTH_UNSET.toLong()) dataSpec.position + dataSpec.length else -1L
        openChunk()
        if (end < 0) totalLength(upstream.responseHeaders)?.let { end = it }
        return if (end >= 0) end - dataSpec.position else C.LENGTH_UNSET.toLong()
    }

    private fun openChunk() {
        val len = if (end >= 0) minOf(chunkSize, end - position) else chunkSize
        val sub = spec!!.buildUpon().setPosition(position).setLength(len).build()
        val opened = upstream.open(sub)
        upstreamOpen = true
        chunkRemaining = if (opened == C.LENGTH_UNSET.toLong()) len else opened
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (!chunked) return upstream.read(buffer, offset, length)
        if (length == 0) return 0
        while (true) {
            if (end in 0..position) return C.RESULT_END_OF_INPUT
            if (chunkRemaining > 0) {
                val n = upstream.read(buffer, offset, minOf(length.toLong(), chunkRemaining).toInt())
                if (n == C.RESULT_END_OF_INPUT) {
                    if (end < 0) return C.RESULT_END_OF_INPUT
                    throw IOException("upstream chunk ended early at $position of $end")
                }
                position += n
                chunkRemaining -= n
                return n
            }
            // This chunk is done: fetch the next bounded range.
            upstream.close()
            upstreamOpen = false
            try {
                openChunk()
            } catch (e: HttpDataSource.InvalidResponseCodeException) {
                // 416 past the end of a file whose length we never learned.
                if (end < 0 && e.responseCode == 416) return C.RESULT_END_OF_INPUT
                throw e
            }
            if (chunkRemaining == 0L) return C.RESULT_END_OF_INPUT
        }
    }

    override fun getUri(): Uri? = if (upstreamOpen) upstream.uri else spec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        if (upstreamOpen) {
            upstreamOpen = false
            upstream.close()
        }
    }

    companion object {
        fun isYouTubeStream(uri: Uri): Boolean {
            val host = uri.host ?: return false
            return host.endsWith(".googlevideo.com") || host.endsWith(".c.youtube.com")
        }

        /** `Content-Range: bytes 0-4194303/123456` → 123456. */
        private fun totalLength(headers: Map<String, List<String>>): Long? {
            val value = headers.entries.firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull() ?: return null
            return value.substringAfterLast('/', "").trim().toLongOrNull()
        }
    }
}
