/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * The graphic equalizer ([EqConfig]): one RBJ peaking filter per octave band (Q √2, about an
 * octave wide), then the preamp and a limiter so boosts can't clip. The web UI draws the same
 * filters' response. Bands at 0 dB are skipped; off, the audio passes straight through.
 *
 * A buffer is filtered band by band over the whole buffer, not sample by sample through all the
 * bands: the small cores of TV boxes do much better with one short loop at a time. Gains follow
 * the settings live (new coefficients, same filter state, so no click from a reset).
 */
@OptIn(UnstableApi::class)
class EqualizerProcessor(private val fx: AudioFx) : BaseAudioProcessor() {
    private var rate = 0
    private var applied: EqConfig? = null
    private var appliedRate = 0
    private val n = EqConfig.BANDS.size
    // Per band: b0 b1 b2 a1 a2 (normalised), and whether it does anything.
    private val coef = DoubleArray(n * 5)
    private val active = BooleanArray(n)
    // Per band and channel: x1 x2 y1 y2.
    private val state = DoubleArray(n * 2 * 4)
    private var preamp = 1f
    private var env = 0f
    private var bufL = FloatArray(0)
    private var bufR = FloatArray(0)

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) return AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        rate = inputAudioFormat.sampleRate
        state.fill(0.0)
        env = 0f
    }

    override fun onReset() {
        applied = null
        state.fill(0.0)
    }

    private fun setUp(cfg: EqConfig) {
        applied = cfg
        appliedRate = rate
        for (b in 0 until n) {
            val f = EqConfig.BANDS[b]
            val g = cfg.gains.getOrElse(b) { 0.0 }
            active[b] = abs(g) >= 0.05 && f < rate * 0.45
            if (active[b]) peaking(f, g, rate).copyInto(coef, b * 5)
        }
        preamp = 10.0.pow(cfg.preampDb / 20).toFloat()
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val cfg = fx.eq
        val frames = inputBuffer.remaining() / 4
        if (frames == 0) return
        if (!cfg.enabled) {
            replaceOutputBuffer(inputBuffer.remaining()).put(inputBuffer).flip()
            return
        }
        if (cfg !== applied || rate != appliedRate) setUp(cfg)
        if (bufL.size < frames) { bufL = FloatArray(frames); bufR = FloatArray(frames) }
        val l = bufL; val r = bufR
        for (i in 0 until frames) {
            l[i] = inputBuffer.short / 32768f
            r[i] = inputBuffer.short / 32768f
        }
        for (b in 0 until n) {
            if (!active[b]) continue
            run(b, 0, l, frames)
            run(b, 1, r, frames)
        }
        val out = replaceOutputBuffer(frames * 4)
        val gain = preamp
        for (i in 0 until frames) {
            var a = l[i] * gain
            var c = r[i] * gain
            val peak = maxOf(abs(a), abs(c))
            env = if (peak > env) peak else env + (peak - env) * RELEASE
            if (env > CEILING) { val g = CEILING / env; a *= g; c *= g }
            out.putShort((a * 32767f).toInt().coerceIn(-32768, 32767).toShort())
            out.putShort((c * 32767f).toInt().coerceIn(-32768, 32767).toShort())
        }
        out.flip()
    }

    /** One band's filter over one channel, in place (direct form I, double state). */
    private fun run(band: Int, channel: Int, x: FloatArray, frames: Int) {
        val o = band * 5
        val b0 = coef[o]; val b1 = coef[o + 1]; val b2 = coef[o + 2]; val a1 = coef[o + 3]; val a2 = coef[o + 4]
        val s = (band * 2 + channel) * 4
        var x1 = state[s]; var x2 = state[s + 1]; var y1 = state[s + 2]; var y2 = state[s + 3]
        for (i in 0 until frames) {
            val xi = x[i].toDouble()
            val y = b0 * xi + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1; x1 = xi; y2 = y1; y1 = y
            x[i] = y.toFloat()
        }
        // Denormals would slow a silent tail to a crawl: flush what's inaudible to zero.
        if (abs(y1) < 1e-20) y1 = 0.0
        if (abs(y2) < 1e-20) y2 = 0.0
        state[s] = x1; state[s + 1] = x2; state[s + 2] = y1; state[s + 3] = y2
    }

    companion object {
        /** About one octave wide: neighbouring bands overlap into a smooth curve. */
        const val Q = 1.41

        /** RBJ peaking EQ at [hz], [db] gain: b0 b1 b2 a1 a2, normalised by a0. */
        fun peaking(hz: Double, db: Double, rate: Int): DoubleArray {
            val a = 10.0.pow(db / 40)
            val w = 2 * PI * hz / rate
            val alpha = sin(w) / (2 * Q)
            val c = cos(w)
            val a0 = 1 + alpha / a
            return doubleArrayOf((1 + alpha * a) / a0, -2 * c / a0, (1 - alpha * a) / a0, -2 * c / a0, (1 - alpha / a) / a0)
        }
        private const val RELEASE = 0.0004f
        private const val CEILING = 0.98f
    }
}
