/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioOutputProvider.OutputConfig
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider

/**
 * Keeps a multichannel output open across a seek. Media3's sink releases its AudioTrack on every
 * flush (every seek) and opens a new one. A stereo track plays through Android's mixer, which keeps
 * running, so that costs nothing. But 5.1 / 7.1 PCM gets an HDMI output of its own: releasing the
 * track closes it, the HDMI audio stops, and the TV or receiver goes quiet for a second or two
 * while it locks on again, with the music (and the visualiser) already playing.
 *
 * So a multichannel output that is released is paused, emptied (flush) and parked instead. When
 * the sink asks for an output with the same setup (right after the seek), it gets that one back,
 * and the HDMI stream never stops. One that isn't asked for again within [PARK_MS] is released
 * for real, so a stop or a long pause still frees the output.
 */
@OptIn(UnstableApi::class)
class KeepAliveAudioOutputProvider(delegate: AudioOutputProvider) : ForwardingAudioOutputProvider(delegate) {

    private class Parked(val config: OutputConfig, val output: AudioOutput)

    // Used on the playback thread only (the sink's), like the sink itself.
    private var parked: Parked? = null
    private var handler: Handler? = null
    private val releaseParked = Runnable { dropParked() }

    override fun getAudioOutput(config: OutputConfig): AudioOutput {
        val p = parked
        parked = null
        handler?.removeCallbacks(releaseParked)
        if (p != null) {
            if (p.config == config) {
                Log.d(TAG, "multichannel output kept open across a seek")
                return Kept(p.output, config)
            }
            p.output.release()
        }
        val output = super.getAudioOutput(config)
        return if (keepable(config)) Kept(output, config) else output
    }

    override fun release() {
        handler?.removeCallbacks(releaseParked)
        dropParked()
        super.release()
    }

    private fun dropParked() {
        parked?.output?.release()
        parked = null
    }

    private fun park(output: AudioOutput, config: OutputConfig) {
        // Paused and emptied: a fresh output as far as the sink is concerned (flush also resets
        // its position), but the AudioTrack, and with it the HDMI stream, stays.
        val ok = runCatching {
            output.pause()
            output.flush()
        }.isSuccess
        val looper = Looper.myLooper()
        if (!ok || looper == null) {
            output.release()
            return
        }
        dropParked()
        parked = Parked(config, output)
        val h = handler?.takeIf { it.looper == looper } ?: Handler(looper).also { handler = it }
        h.removeCallbacks(releaseParked)
        h.postDelayed(releaseParked, PARK_MS)
    }

    /** What the sink holds: released, it's parked rather than closed. */
    private inner class Kept(private val output: AudioOutput, private val config: OutputConfig) : ForwardingAudioOutput(output) {
        private val listeners = ArrayList<AudioOutput.Listener>()
        private var released = false

        override fun addListener(listener: AudioOutput.Listener) {
            listeners += listener
            super.addListener(listener)
        }

        override fun removeListener(listener: AudioOutput.Listener) {
            listeners -= listener
            super.removeListener(listener)
        }

        override fun release() {
            if (released) return
            released = true
            // The sink that held it is done with it: its listeners go, and hear it as released.
            for (l in listeners) {
                output.removeListener(l)
                l.onReleased()
            }
            listeners.clear()
            park(output, config)
        }
    }

    private companion object {
        const val TAG = "KeepAliveAudioOutput"
        const val PARK_MS = 3000L

        /** Plain PCM with more than two channels: what gets an HDMI output of its own. */
        fun keepable(c: OutputConfig): Boolean =
            !c.isOffload && !c.isTunneling && Util.isEncodingLinearPcm(c.encoding) &&
                Integer.bitCount(c.channelMask) > 2
    }
}
