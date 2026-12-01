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
 * The graphic equalizer ([EqConfig]): one RBJ peaking filter per octave band, then the preamp and
 * a limiter so boosts can't clip. Bands at 0 dB are skipped; off, the audio passes straight through.
 *
 * The filters are wider than an octave ([BANDWIDTH]), so neighbouring bands blend into one smooth curve
 * instead of sagging towards 0 dB between them. Wide filters add up, so each one's gain is solved
 * ([filterGains]) for the curve to pass through every band's setting at its centre. The web UI
 * draws the same filters with the same gains (eqFilterGains), so what's drawn is what's heard.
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
        val gains = filterGains(DoubleArray(n) { cfg.gains.getOrElse(it) { 0.0 } }, rate)
        for (b in 0 until n) {
            val f = EqConfig.BANDS[b]
            val g = gains[b]
            active[b] = abs(g) >= 0.01 && f < rate * 0.45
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
        /**
         * Each filter's width, in octaves: neighbouring bands overlap, so the curve flows from one
         * to the next. (At one octave, Q √2, two boosted neighbours sagged between them.) Given in
         * octaves rather than as a Q so the 16 kHz band, close to Nyquist, isn't squeezed narrower
         * than the rest. Same in the web UI (EQ_BW).
         */
        const val BANDWIDTH = 1.5

        /** Filter gains beyond this are clamped: settings no smooth curve can reach (+12 / −12 / +12…). */
        private const val MAX_FILTER_DB = 24.0

        /** The interaction matrix is measured at this gain (dB responses scale almost linearly). */
        private const val PROTOTYPE_DB = 12.0

        /** Response of one band's filter ([f], [db]) at [hz], in dB. */
        fun bandDb(f: Double, db: Double, hz: Double, rate: Int): Double {
            val c = peaking(f, db, rate)
            val w = 2 * PI * hz / rate
            val cw = cos(w); val c2 = cos(2 * w); val sw = sin(w); val s2 = sin(2 * w)
            val nr = c[0] + c[1] * cw + c[2] * c2; val ni = -(c[1] * sw + c[2] * s2)
            val dr = 1 + c[3] * cw + c[4] * c2; val di = -(c[3] * sw + c[4] * s2)
            return 10 * kotlin.math.log10((nr * nr + ni * ni) / (dr * dr + di * di))
        }

        /**
         * The filters' gains that make the summed response hit [target] (dB per band) at each band's
         * centre: an interaction matrix measured at [PROTOTYPE_DB], solved, then refined a few times
         * against the real response (the dB curves aren't quite linear in gain). Bands too close to
         * Nyquist for [rate] stay at 0. Mirrored by the web UI's eqFilterGains.
         */
        fun filterGains(target: DoubleArray, rate: Int): DoubleArray {
            val bands = EqConfig.BANDS
            val use = bands.indices.filter { bands[it] < rate * 0.45 }
            val out = DoubleArray(bands.size)
            if (use.isEmpty() || use.all { abs(target[it]) < 0.01 }) return out
            val m = use.size
            val matrix = Array(m) { i -> DoubleArray(m) { j -> bandDb(bands[use[j]], PROTOTYPE_DB, bands[use[i]], rate) / PROTOTYPE_DB } }
            val t = DoubleArray(m) { target[use[it]] }
            val g = solve(matrix, t)
            repeat(3) {
                val err = DoubleArray(m) { i ->
                    t[i] - use.indices.sumOf { j -> bandDb(bands[use[j]], g[j], bands[use[i]], rate) }
                }
                val d = solve(matrix, err)
                for (j in 0 until m) g[j] = (g[j] + d[j]).coerceIn(-MAX_FILTER_DB, MAX_FILTER_DB)
            }
            use.forEachIndexed { j, b -> out[b] = g[j] }
            return out
        }

        /** a · x = b by Gaussian elimination with partial pivoting (a small, well-conditioned system). */
        private fun solve(a: Array<DoubleArray>, b: DoubleArray): DoubleArray {
            val n = b.size
            val m = Array(n) { i -> a[i].copyOf(n + 1).also { it[n] = b[i] } }
            for (col in 0 until n) {
                val p = (col until n).maxBy { abs(m[it][col]) }
                val tmp = m[col]; m[col] = m[p]; m[p] = tmp
                val pivot = m[col][col]
                if (abs(pivot) < 1e-12) continue
                for (r in 0 until n) {
                    if (r == col) continue
                    val f = m[r][col] / pivot
                    if (f != 0.0) for (k in col..n) m[r][k] -= f * m[col][k]
                }
            }
            return DoubleArray(n) { i -> if (abs(m[i][i]) < 1e-12) 0.0 else m[i][n] / m[i][i] }
        }

        /**
         * RBJ peaking EQ at [hz], [db] gain, [BANDWIDTH] octaves wide (the cookbook's BW form, which
         * corrects for the bilinear transform's cramping near Nyquist): b0 b1 b2 a1 a2, over a0.
         */
        fun peaking(hz: Double, db: Double, rate: Int): DoubleArray {
            val a = 10.0.pow(db / 40)
            val w = 2 * PI * hz / rate
            val alpha = sin(w) * kotlin.math.sinh(kotlin.math.ln(2.0) / 2 * BANDWIDTH * w / sin(w))
            val c = cos(w)
            val a0 = 1 + alpha / a
            return doubleArrayOf((1 + alpha * a) / a0, -2 * c / a0, (1 - alpha * a) / a0, -2 * c / a0, (1 - alpha / a) / a0)
        }
        private const val RELEASE = 0.0004f
        private const val CEILING = 0.98f
    }
}
