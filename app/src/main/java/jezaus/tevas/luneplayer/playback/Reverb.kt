/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 *
 * Convolution reverb after Limusic (crates/player: `reverb_filter`, assets/generate_reverb.py):
 * the six rooms are synthesised the way Limusic's generator makes its impulse responses (diffuse
 * noise, darkening and decaying, plus a few early wall reflections), here at the stream's own rate
 * and straight at the wanted length, so nothing has to be shipped or resampled.
 */
package jezaus.tevas.luneplayer.playback

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.sqrt

/** In-place iterative radix-2 complex FFT of a fixed size, tables precomputed. */
internal class Fft(private val n: Int) {
    // Twiddles stage by stage: the stage with half-length h reads tw[h until 2h] in order (one
    // long table read with a stride would miss the cache on every butterfly of the early stages).
    private val twr = FloatArray(n)
    private val twi = FloatArray(n)
    private val rev = IntArray(n)

    init {
        val bits = Integer.numberOfTrailingZeros(n)
        for (i in 0 until n) rev[i] = Integer.reverse(i) ushr (32 - bits)
        var h = 1
        while (h < n) {
            for (k in 0 until h) {
                twr[h + k] = cos(PI * k / h).toFloat()
                twi[h + k] = -sin(PI * k / h).toFloat()
            }
            h = h shl 1
        }
    }

    fun transform(re: FloatArray, im: FloatArray, inverse: Boolean) {
        for (i in 0 until n) {
            val j = rev[i]
            if (i < j) {
                var t = re[i]; re[i] = re[j]; re[j] = t
                t = im[i]; im[i] = im[j]; im[j] = t
            }
        }
        val sign = if (inverse) -1f else 1f
        var half = 1
        while (half < n) {
            val len = half shl 1
            var i = 0
            while (i < n) {
                var t = half
                var k = i
                val end = i + half
                while (k < end) {
                    val wr = twr[t]
                    val wi = twi[t] * sign
                    val b = k + half
                    val br = re[b]; val bi = im[b]
                    val xr = br * wr - bi * wi
                    val xi = br * wi + bi * wr
                    val ar = re[k]; val ai = im[k]
                    re[b] = ar - xr; im[b] = ai - xi
                    re[k] = ar + xr; im[k] = ai + xi
                    t++; k++
                }
                i += len
            }
            half = len
        }
        if (inverse) {
            val s = 1f / n
            for (i in 0 until n) { re[i] *= s; im[i] *= s }
        }
    }
}

/**
 * Uniformly partitioned overlap-save convolution of a stereo signal with a stereo impulse response
 * (taps [from, to) of it), block size [b]. Both channels share one complex FFT: left in the real
 * part, right in the imaginary, separated in the spectrum.
 */
internal class ConvolutionStage(private val b: Int, irL: FloatArray, irR: FloatArray, from: Int, to: Int) {
    private val n = 2 * b
    private val bins = b + 1
    private val parts = maxOf(1, (to - from + b - 1) / b)
    private val fft = Fft(n)
    // Spectra interleaved per bin as [left re, left im, right re, right im]: the multiply-add
    // below then reads three streams, not twelve (a small core's 4-way cache thrashes on twelve).
    private val h = FloatArray(parts * bins * 4)
    private val x = FloatArray(parts * bins * 4)
    private val y = FloatArray(bins * 4)
    private val winRe = FloatArray(n); private val winIm = FloatArray(n)
    private val wr = FloatArray(n); private val wi = FloatArray(n)
    private var head = 0

    /** Forgets the signal: the room falls silent. */
    fun clear() {
        winRe.fill(0f); winIm.fill(0f)
        x.fill(0f)
        head = 0
    }

    init {
        for (p in 0 until parts) {
            wr.fill(0f); wi.fill(0f)
            for (i in 0 until b) {
                val tap = from + p * b + i
                if (tap >= to) break
                wr[i] = irL[tap]; wi[i] = irR[tap]
            }
            fft.transform(wr, wi, inverse = false)
            split(p * bins * 4, h)
        }
    }

    /** The two real spectra packed in wr/wi, into [dst] at [off], interleaved. */
    private fun split(off: Int, dst: FloatArray) {
        var o = off
        for (k in 0..b) {
            val kc = (n - k) and (n - 1)
            val zr = wr[k]; val zi = wi[k]
            val cr = wr[kc]; val ci = -wi[kc]
            dst[o] = (zr + cr) * 0.5f; dst[o + 1] = (zi + ci) * 0.5f
            dst[o + 2] = (zi - ci) * 0.5f; dst[o + 3] = -(zr - cr) * 0.5f
            o += 4
        }
    }

    /** Convolves the next [b] input frames; writes (or adds) [b] output frames. */
    fun process(inL: FloatArray, inR: FloatArray, outL: FloatArray, outR: FloatArray, add: Boolean) {
        System.arraycopy(winRe, b, winRe, 0, b); System.arraycopy(winIm, b, winIm, 0, b)
        System.arraycopy(inL, 0, winRe, b, b); System.arraycopy(inR, 0, winIm, b, b)
        System.arraycopy(winRe, 0, wr, 0, n); System.arraycopy(winIm, 0, wi, 0, n)
        fft.transform(wr, wi, inverse = false)
        head = if (head == 0) parts - 1 else head - 1
        split(head * bins * 4, x)

        val y = y
        val x = x
        val h = h
        y.fill(0f)
        val stride = bins * 4
        var slot = head
        for (p in 0 until parts) {
            var xo = slot * stride
            var ho = p * stride
            var yo = 0
            val end = stride
            while (yo < end) {
                val ar = x[xo]; val ai = x[xo + 1]; val cr = x[xo + 2]; val ci = x[xo + 3]
                val br = h[ho]; val bi = h[ho + 1]; val dr = h[ho + 2]; val di = h[ho + 3]
                y[yo] += ar * br - ai * bi
                y[yo + 1] += ar * bi + ai * br
                y[yo + 2] += cr * dr - ci * di
                y[yo + 3] += cr * di + ci * dr
                xo += 4; ho += 4; yo += 4
            }
            slot = if (slot == parts - 1) 0 else slot + 1
        }
        // Left + i·right: the inverse transform hands back both real outputs at once.
        for (k in 0..b) {
            val o = k * 4
            wr[k] = y[o] - y[o + 3]; wi[k] = y[o + 1] + y[o + 2]
        }
        for (k in 1 until b) {
            val o = k * 4
            wr[n - k] = y[o] + y[o + 3]; wi[n - k] = y[o + 2] - y[o + 1]
        }
        fft.transform(wr, wi, inverse = true)
        if (add) for (i in 0 until b) { outL[i] += wr[b + i]; outR[i] += wi[b + i] }
        else { System.arraycopy(wr, b, outL, 0, b); System.arraycopy(wi, b, outR, 0, b) }
    }
}

/**
 * A room at one sample rate, convolved in three stages of growing block size (non-uniform
 * partitioning: long blocks are cheap per sample but late):
 *  - taps [0, MID_FROM) in [HEAD_BLOCK]s, the only latency (one head block);
 *  - [MID_FROM, FAR_FROM) in [MID_BLOCK]s, whose result is due one mid block after its input;
 *  - [FAR_FROM, end) in [FAR_BLOCK]s on a worker thread, due two far blocks after its input, so
 *    the worker has a whole block's time (~0.7 s) to finish.
 * Feed it [HEAD_BLOCK] frames at a time with [process].
 */
internal class Room(
    val key: List<Any>,
    irL: FloatArray,
    irR: FloatArray,
    /** Run the far stage on the calling thread (tests): no worker, never late. */
    inline: Boolean = false,
) {
    private val size = irL.size
    private val head = ConvolutionStage(HEAD_BLOCK, irL, irR, 0, minOf(size, MID_FROM))
    private val mid = if (size > MID_FROM) ConvolutionStage(MID_BLOCK, irL, irR, MID_FROM, minOf(size, FAR_FROM)) else null
    private val far = if (size > FAR_FROM) ConvolutionStage(FAR_BLOCK, irL, irR, FAR_FROM, size) else null

    private val midAccL = FloatArray(MID_BLOCK); private val midAccR = FloatArray(MID_BLOCK)
    private val midOutL = FloatArray(MID_BLOCK); private val midOutR = FloatArray(MID_BLOCK)

    // The far stage: input gathered here, handed to the worker in a copy; results in a ring of
    // three blocks (the one being heard, the next, the one the worker is writing).
    private val worker = if (far != null && !inline) Executors.newSingleThreadExecutor { r -> Thread(r, "reverb-tail").apply { isDaemon = true } } else null

    private fun onWorker(task: () -> Unit) {
        val w = worker
        if (w == null) task() else w.execute(task)
    }
    private val farAccL = if (far != null) FloatArray(FAR_BLOCK) else FloatArray(0)
    private val farAccR = if (far != null) FloatArray(FAR_BLOCK) else FloatArray(0)
    private val jobs = Array(2) { Array(2) { if (far != null) FloatArray(FAR_BLOCK) else FloatArray(0) } }
    private val ringL = Array(3) { if (far != null) FloatArray(FAR_BLOCK) else FloatArray(0) }
    private val ringR = Array(3) { if (far != null) FloatArray(FAR_BLOCK) else FloatArray(0) }
    /** Which far block each ring slot holds (with the run it belongs to), -1: none. */
    private val ringBlock = java.util.concurrent.atomic.AtomicLongArray(3).apply { for (i in 0 until 3) set(i, -1) }
    @Volatile private var run = 0L
    private var frames = 0L // since the last clear

    /** Forgets the signal: the room falls silent. */
    fun clear() {
        head.clear(); mid?.clear()
        midOutL.fill(0f); midOutR.fill(0f)
        frames = 0
        if (far != null) {
            val r = ++run
            for (i in 0 until 3) ringBlock.set(i, -1)
            onWorker { if (run == r) far.clear() }
        }
    }

    fun release() { worker?.shutdownNow() }

    /** The wet signal for the next [HEAD_BLOCK] input frames. */
    fun process(inL: FloatArray, inR: FloatArray, outL: FloatArray, outR: FloatArray) {
        head.process(inL, inR, outL, outR, add = false)
        if (mid != null) {
            val pos = (frames % MID_BLOCK).toInt()
            for (i in 0 until HEAD_BLOCK) { outL[i] += midOutL[pos + i]; outR[i] += midOutR[pos + i] }
            System.arraycopy(inL, 0, midAccL, pos, HEAD_BLOCK); System.arraycopy(inR, 0, midAccR, pos, HEAD_BLOCK)
            if (pos + HEAD_BLOCK == MID_BLOCK) mid.process(midAccL, midAccR, midOutL, midOutR, add = false)
        }
        if (far != null) {
            val pos = (frames % FAR_BLOCK).toInt()
            val block = frames / FAR_BLOCK
            val slot = (block % 3).toInt()
            val tag = run * TAG_RUN + block
            if (ringBlock.get(slot) == tag) {
                val l = ringL[slot]; val r = ringR[slot]
                for (i in 0 until HEAD_BLOCK) { outL[i] += l[pos + i]; outR[i] += r[pos + i] }
            } else if (block >= 2 && pos == 0) {
                Log.w("Reverb", "tail block $block late")
            }
            System.arraycopy(inL, 0, farAccL, pos, HEAD_BLOCK); System.arraycopy(inR, 0, farAccR, pos, HEAD_BLOCK)
            if (pos + HEAD_BLOCK == FAR_BLOCK) {
                val job = jobs[(block % 2).toInt()]
                System.arraycopy(farAccL, 0, job[0], 0, FAR_BLOCK); System.arraycopy(farAccR, 0, job[1], 0, FAR_BLOCK)
                val due = block + 2
                val dueSlot = (due % 3).toInt()
                val r = run
                onWorker {
                    if (run == r) {
                        far.process(job[0], job[1], ringL[dueSlot], ringR[dueSlot], add = false)
                        if (run == r) ringBlock.set(dueSlot, r * TAG_RUN + due)
                    }
                }
            }
        }
        frames += HEAD_BLOCK
    }

    companion object {
        const val HEAD_BLOCK = 1024
        private const val MID_BLOCK = 8192
        private const val FAR_BLOCK = 32768
        private const val MID_FROM = 8192
        private const val FAR_FROM = 65536
        private const val TAG_RUN = 1L shl 40

        // Limusic's PRESETS: first reflection (s) and initial high-frequency damping per room.
        private val FIRST = doubleArrayOf(0.008, 0.014, 0.022, 0.03, 0.045, 0.006)
        private val HF = doubleArrayOf(0.55, 0.6, 0.65, 0.7, 0.75, 0.9)
        private val WALLS = listOf(1.0 to 0.7, 1.6 to -0.5, 2.4 to 0.35, 3.7 to -0.25)
        private const val EARLY_S = 0.08

        fun build(cfg: ReverbConfig, rate: Int): Room {
            val p = cfg.preset - 1
            val pre = FIRST[p]
            val decay = cfg.decay
            val frames = (rate * (pre + decay * 1.5)).toInt().coerceAtLeast(64)
            val delay = rate * cfg.preDelay / 1000
            val channels = Array(2) { ch ->
                val rng = java.util.Random(742L + p * 2 + ch)
                val s = DoubleArray(frames)
                var low = 0.0
                for (i in (rate * pre).toInt() until frames) {
                    val t = i.toDouble() / rate - pre
                    val alpha = HF[p] * exp(-t / decay)
                    low += alpha * (rng.nextDouble() * 2 - 1 - low)
                    s[i] = low * exp(-ln(1000.0) * t / decay)
                }
                // The plate has dense, bright reflections rather than discrete wall bounces.
                if (p != 5) for ((multiple, gain) in WALLS) {
                    val i = (rate * (pre * multiple + ch * 0.001)).toInt()
                    if (i < frames) s[i] += gain
                }
                val energy = sqrt(s.sumOf { it * it }).takeIf { it > 0 } ?: 1.0
                val early = (rate * EARLY_S).toInt()
                val out = FloatArray(delay + frames)
                val lp = if (cfg.damping < rate * 0.45) Biquad.lowpass(cfg.damping.toDouble(), rate) else null
                for (i in 0 until frames) {
                    var v = s[i] / energy
                    if (i < early) v *= cfg.reflections / 100.0
                    out[delay + i] = (lp?.next(v) ?: v).toFloat()
                }
                out
            }
            return Room(cfg.roomKey() + rate, channels[0], channels[1])
        }
    }
}

/** RBJ biquad (Butterworth Q). */
internal class Biquad(private val b0: Double, private val b1: Double, private val b2: Double, private val a1: Double, private val a2: Double) {
    private var x1 = 0.0; private var x2 = 0.0; private var y1 = 0.0; private var y2 = 0.0

    fun next(x: Double): Double {
        val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
        x2 = x1; x1 = x; y2 = y1; y1 = y
        return y
    }

    fun clear() { x1 = 0.0; x2 = 0.0; y1 = 0.0; y2 = 0.0 }

    companion object {
        fun lowpass(hz: Double, rate: Int): Biquad {
            val w = 2 * PI * hz.coerceAtMost(rate * 0.45) / rate
            val alpha = sin(w) / (2 * 0.7071)
            val c = cos(w)
            val a0 = 1 + alpha
            return Biquad((1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
        }
    }
}

/**
 * The reverb, after tempo and pitch (as in Limusic, where the song is stretched before the room).
 * Off, it passes the audio straight through. On, it works in blocks of [Room.HEAD_BLOCK] frames,
 * holding back up to one block (~21 ms). Levels glide, so moving a slider doesn't click; turning it
 * off lets the room fade out before it goes back to passing through. A new room (preset, length,
 * pre-delay, brightness, reflections) is built off the audio thread and starts with an empty tail.
 */
@OptIn(UnstableApi::class)
class ReverbProcessor(private val fx: AudioFx) : BaseAudioProcessor() {
    private val builder = Executors.newSingleThreadExecutor { r -> Thread(r, "reverb-room").apply { isDaemon = true } }
    @Volatile private var built: Room? = null
    private var requested: List<Any>? = null
    private var room: Room? = null
    private var rate = 0

    private val b = Room.HEAD_BLOCK
    private val inL = FloatArray(b); private val inR = FloatArray(b)
    private val wetL = FloatArray(b); private val wetR = FloatArray(b)
    private var fill = 0
    private var running = false
    private var wetG = 0f
    private var dryG = 1f
    private var env = 0f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2) return AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: androidx.media3.common.audio.AudioProcessor.StreamMetadata) {
        rate = inputAudioFormat.sampleRate
        restart()
        running = false
        wetG = 0f
        dryG = 1f
    }

    override fun onReset() {
        room?.release()
        room = null
        running = false
        fill = 0
    }

    /** After a seek or a new stream: the room's tail belongs to what played before. */
    private fun restart() {
        fill = 0
        room?.clear()
    }

    /** The room for [cfg] at this rate: in use, ready, or asked for (meanwhile the old one stays). */
    private fun ensureRoom(cfg: ReverbConfig) {
        if (rate <= 0) return
        val key = cfg.roomKey() + rate
        if (room?.key == key) return
        val ready = built
        if (ready != null && ready.key == key) {
            room?.release()
            room = ready
            built = null
            fill = 0
            return
        }
        if (requested != key && cfg.enabled) {
            requested = key
            val r = rate
            builder.execute {
                val started = System.nanoTime()
                built = runCatching { Room.build(cfg, r) }.onFailure { Log.w(TAG, "room failed", it) }.getOrNull()
                Log.i(TAG, "room ${cfg.preset} ${cfg.decay}s at $r Hz built in ${(System.nanoTime() - started) / 1_000_000} ms")
            }
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val cfg = fx.reverb
        val wantWet = cfg.enabled && cfg.wet > 0
        if (wantWet || running) ensureRoom(cfg)
        val frames = inputBuffer.remaining() / 4
        if (frames == 0) return
        if (!running) {
            if (!wantWet || room == null) {
                replaceOutputBuffer(inputBuffer.remaining()).put(inputBuffer).flip()
                return
            }
            running = true
            restart()
        }
        val out = replaceOutputBuffer((frames + fill) * 4)
        while (inputBuffer.hasRemaining()) {
            inL[fill] = inputBuffer.short / 32768f
            inR[fill] = inputBuffer.short / 32768f
            if (++fill == b) {
                processBlock(cfg, wantWet, out, b)
                fill = 0
            }
        }
        // Faded out: hand over what is held back, dry, and pass through again.
        if (!wantWet && wetG < 1e-4f && abs(dryG - 1f) < 1e-3f) {
            for (i in 0 until fill) { out.putShort(toShort(inL[i])); out.putShort(toShort(inR[i])) }
            fill = 0
            running = false
            wetG = 0f; dryG = 1f
        }
        out.flip()
    }

    override fun onQueueEndOfStream() {
        if (!running || fill == 0) return
        val cfg = fx.reverb
        val held = fill
        for (i in fill until b) { inL[i] = 0f; inR[i] = 0f }
        val out = replaceOutputBuffer(held * 4)
        processBlock(cfg, cfg.enabled && cfg.wet > 0, out, held)
        fill = 0
        out.flip()
    }

    // How much of the audio thread the room takes, logged now and then.
    private var busyNs = 0L
    private var since = 0L

    private fun processBlock(cfg: ReverbConfig, wantWet: Boolean, out: ByteBuffer, count: Int) {
        val r = room
        val t0 = System.nanoTime()
        if (r != null) r.process(inL, inR, wetL, wetR) else { wetL.fill(0f); wetR.fill(0f) }
        val wetT = if (wantWet) cfg.wet / 100f else 0f
        val dryT = if (cfg.enabled) cfg.dry / 100f else 1f
        for (i in 0 until count) {
            wetG += (wetT - wetG) * GLIDE
            dryG += (dryT - dryG) * GLIDE
            var l = inL[i] * dryG + wetL[i] * wetG
            var rr = inR[i] * dryG + wetR[i] * wetG
            // A gentle limiter (Limusic: alimiter): rooms add energy, the sum must not clip.
            val a = maxOf(abs(l), abs(rr))
            env = if (a > env) a else env + (a - env) * RELEASE
            if (env > CEILING) { val g = CEILING / env; l *= g; rr *= g }
            out.putShort(toShort(l)); out.putShort(toShort(rr))
        }
        val t1 = System.nanoTime()
        if (since == 0L) since = t0
        busyNs += t1 - t0
        if (t1 - since > 30_000_000_000L) {
            Log.i(TAG, "reverb: %.1f %% of the audio thread".format(busyNs * 100.0 / (t1 - since)))
            busyNs = 0; since = t1
        }
    }

    private fun toShort(v: Float): Short = (v * 32767f).toInt().coerceIn(-32768, 32767).toShort()

    companion object {
        private const val TAG = "Reverb"
        private const val GLIDE = 0.0015f // ~15 ms at 44.1–48 kHz
        private const val RELEASE = 0.0004f
        private const val CEILING = 0.98f
    }
}
