/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import android.os.SystemClock
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The frequency spectrum of what is playing *now*, for the web UI's visualiser.
 *
 * Decoded audio reaches the sink up to a second before it is heard (the AudioTrack buffer), so
 * every analysed buffer is kept with its presentation time and [current] picks the one matching
 * the sink's reported playback position. No microphone or Visualizer permission involved.
 */
@OptIn(UnstableApi::class)
object Spectrum {
    const val BANDS = 48
    private const val FFT_SIZE = 2048
    /** One spectrum per this much audio, however the decoder happens to chunk it. */
    private const val HOP_MS = 20
    private const val HISTORY = 200 // 4 s of hops: more than the AudioTrack's buffer holds
    private const val MIN_HZ = 32.0
    private const val MAX_HZ = 16_000.0
    private const val FLOOR_DB = -62f
    private const val CEIL_DB = -4f

    private class Frame(val ptsUs: Long, val bands: ByteArray)

    private val frames = ArrayDeque<Frame>()
    @Volatile private var playedUs = C.TIME_UNSET
    @Volatile private var playedAtMs = 0L
    @Volatile private var playing = false
    /** Extrapolate the position at most this far past the sink's last report. */
    private const val MAX_EXTRAPOLATION_US = 1_000_000L

    // Analysis state, touched only from the playback thread.
    private val window = FloatArray(FFT_SIZE) { (0.5 - 0.5 * cos(2 * PI * it / (FFT_SIZE - 1))).toFloat() }
    private val ring = FloatArray(FFT_SIZE) // rolling mono input
    private var ringPos = 0 // where the next sample goes (so also the oldest one)
    private var filled = 0
    private var sinceHop = 0
    private val re = FloatArray(FFT_SIZE)
    private val im = FloatArray(FFT_SIZE)
    private var bandEdges = IntArray(0)
    private var edgesForRate = 0

    private val silent = ByteArray(BANDS)

    /** The player's tempo: media time runs this much faster than the clock. */
    @Volatile var speed = 1f

    /** The bands (0–255, low to high) of the audio being heard; silence when nothing plays. */
    fun current(): ByteArray {
        val reported = playedUs
        if (reported == C.TIME_UNSET) return silent
        // ExoPlayer asks the sink where it is only ~10 times a second for audio-only playback
        // (dynamic scheduling); between reports the audio keeps going at the tempo.
        val now = if (playing) {
            reported + ((SystemClock.elapsedRealtime() - playedAtMs) * 1000 * speed).toLong().coerceIn(0, MAX_EXTRAPOLATION_US)
        } else reported
        synchronized(frames) {
            if (frames.isEmpty()) return silent
            var best: Frame? = null
            for (f in frames) if (f.ptsUs <= now) best = f else break
            return best?.bands ?: silent
        }
    }

    internal fun onPosition(positionUs: Long) {
        if (positionUs == AudioSink.CURRENT_POSITION_NOT_SET || positionUs == playedUs) return
        playedAtMs = SystemClock.elapsedRealtime()
        playedUs = positionUs
    }

    internal fun onPlaying(on: Boolean) {
        if (on && !playing) playedAtMs = SystemClock.elapsedRealtime()
        playing = on
    }

    internal fun clear() {
        synchronized(frames) { frames.clear() }
        filled = 0
        sinceHop = 0
        playedUs = C.TIME_UNSET
        playing = false
    }

    /** Adds one decoded PCM buffer (not consumed: read through a duplicate). */
    internal fun analyze(buffer: ByteBuffer, ptsUs: Long, encoding: Int, channels: Int, sampleRate: Int) {
        if (channels <= 0 || sampleRate <= 0) return
        val b = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val bytesPerSample = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_FLOAT -> 4
            else -> return
        }
        val frameCount = b.remaining() / (bytesPerSample * channels)
        if (frameCount == 0) return
        val hop = sampleRate * HOP_MS / 1000
        // Mix to mono into the ring; every HOP_MS of audio, analyse the last FFT_SIZE samples and
        // stamp the result with the time of the sample just added. Decoders hand over 20–100 ms at
        // a time, so one spectrum per buffer would be far too coarse.
        for (i in 0 until frameCount) {
            var sum = 0f
            repeat(channels) {
                sum += if (bytesPerSample == 2) b.short / 32768f else b.float
            }
            ring[ringPos] = sum / channels
            ringPos = (ringPos + 1) % FFT_SIZE
            if (filled < FFT_SIZE) filled++
            if (++sinceHop >= hop && filled >= FFT_SIZE / 2) {
                sinceHop = 0
                // A window's energy is centred half a window back from its newest sample.
                val stamp = ptsUs + (i - FFT_SIZE / 2) * 1_000_000L / sampleRate
                add(stamp, transform(sampleRate))
            }
        }
    }

    private fun add(stamp: Long, bands: ByteArray) {
        synchronized(frames) {
            while (frames.isNotEmpty() && frames.last().ptsUs >= stamp) frames.removeLast() // after a seek
            frames.addLast(Frame(stamp, bands))
            while (frames.size > HISTORY) frames.removeFirst()
        }
    }

    private fun transform(sampleRate: Int): ByteArray {
        for (i in 0 until FFT_SIZE) {
            re[i] = ring[(ringPos + i) % FFT_SIZE] * window[i] // oldest first
            im[i] = 0f
        }
        fft(re, im)
        if (edgesForRate != sampleRate) {
            // Log-spaced band edges in FFT bins, each band at least one bin wide.
            bandEdges = IntArray(BANDS + 1) { i ->
                val hz = MIN_HZ * (MAX_HZ / MIN_HZ).pow(i.toDouble() / BANDS)
                (hz * FFT_SIZE / sampleRate).toInt().coerceIn(1, FFT_SIZE / 2 - 1)
            }
            for (i in 1..BANDS) if (bandEdges[i] <= bandEdges[i - 1]) bandEdges[i] = bandEdges[i - 1] + 1
            edgesForRate = sampleRate
        }
        val out = ByteArray(BANDS)
        val norm = 2f / (FFT_SIZE * 0.5f) // Hann window's coherent gain is 0.5
        for (band in 0 until BANDS) {
            val from = bandEdges[band]
            val to = bandEdges[band + 1].coerceAtMost(FFT_SIZE / 2)
            var peak = 0f
            for (k in from until to) {
                val m = sqrt(re[k] * re[k] + im[k] * im[k])
                if (m > peak) peak = m
            }
            // Music's energy falls off with frequency; tilt it back a little so the treble shows.
            val tilt = 1.5f * (band.toFloat() / BANDS) * 9f // ~9 octaves across the bands
            val db = 20f * log10(peak * norm + 1e-9f) + tilt
            val v = ((db - FLOOR_DB) / (CEIL_DB - FLOOR_DB)).coerceIn(0f, 1f)
            out[band] = (v * 255).toInt().toByte()
        }
        return out
    }

    /** In-place iterative radix-2 FFT. */
    private fun fft(re: FloatArray, im: FloatArray) {
        val n = re.size
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        var len = 2
        while (len <= n) {
            val ang = -2 * PI / len
            val wr = cos(ang).toFloat()
            val wi = sin(ang).toFloat()
            var i = 0
            while (i < n) {
                var cr = 1f
                var ci = 0f
                for (k in 0 until len / 2) {
                    val a = i + k
                    val b = a + len / 2
                    val xr = re[b] * cr - im[b] * ci
                    val xi = re[b] * ci + im[b] * cr
                    re[b] = re[a] - xr; im[b] = im[a] - xi
                    re[a] += xr; im[a] += xi
                    val ncr = cr * wr - ci * wi
                    ci = cr * wi + ci * wr
                    cr = ncr
                }
                i += len
            }
            len = len shl 1
        }
    }
}

/** Passes everything through to the real sink, analysing each new PCM buffer on the way. */
@OptIn(UnstableApi::class)
class AnalyzingAudioSink(sink: AudioSink) : ForwardingAudioSink(sink) {
    private var encoding = C.ENCODING_INVALID
    private var channels = 0
    private var sampleRate = 0
    // The renderer offers the same buffer again until the sink has taken all of it.
    private var lastBuffer: ByteBuffer? = null
    private var lastPtsUs = Long.MIN_VALUE

    override fun configure(config: AudioSink.AudioSinkConfig) {
        encoding = config.format.pcmEncoding
        channels = config.format.channelCount
        sampleRate = config.format.sampleRate
        super.configure(config)
    }

    override fun handleBuffer(buffer: ByteBuffer, presentationTimeUs: Long, encodedAccessUnitCount: Int): Boolean {
        if (buffer !== lastBuffer || presentationTimeUs != lastPtsUs) {
            lastBuffer = buffer
            lastPtsUs = presentationTimeUs
            try {
                Spectrum.analyze(buffer, presentationTimeUs, encoding, channels, sampleRate)
            } catch (_: RuntimeException) {
                // Never let the visualiser get in the way of playback.
            }
        }
        return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long =
        super.getCurrentPositionUs(sourceEnded).also(Spectrum::onPosition)

    override fun play() {
        super.play()
        Spectrum.onPlaying(true)
    }

    override fun pause() {
        Spectrum.onPlaying(false)
        super.pause()
    }

    override fun flush() {
        Spectrum.clear()
        lastBuffer = null
        lastPtsUs = Long.MIN_VALUE
        super.flush()
    }

    override fun reset() {
        Spectrum.clear()
        super.reset()
    }
}
