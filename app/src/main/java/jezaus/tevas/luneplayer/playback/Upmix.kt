/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessorChain
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Stereo to 5.1 or 7.1 through a matrix (see [UpmixConfig]): each speaker gets some of the left
 * and right input, optionally delayed and low-passed (the LFE's crossover, a surround's high cut).
 * A passive matrix decoder, like Pro Logic without its steering logic.
 *
 * The channel count is fixed when the audio output is set up; gains, delays and filters follow
 * the settings live.
 */
@OptIn(UnstableApi::class)
class UpmixProcessor(private val fx: AudioFx) : BaseAudioProcessor() {
    private var count = 2
    private var applied: UpmixConfig? = null
    private var gl = DoubleArray(0)
    private var gr = DoubleArray(0)
    private var delays = IntArray(0)
    private var rings = arrayOf<FloatArray>()
    private var ringPos = 0
    private var filters = arrayOf<Array<Biquad>?>()
    private var gain = 1.0
    private var rate = 0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val u = fx.upmix
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || inputAudioFormat.channelCount != 2 || u.channelCount == 2) {
            return AudioFormat.NOT_SET
        }
        count = u.channelCount
        return AudioFormat(inputAudioFormat.sampleRate, count, C.ENCODING_PCM_16BIT)
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        rate = inputAudioFormat.sampleRate
        applied = null
    }

    override fun onReset() {
        applied = null
    }

    private fun setUp(u: UpmixConfig) {
        applied = u
        gl = DoubleArray(count) { u.channels.getOrNull(it)?.l ?: 0.0 }
        gr = DoubleArray(count) { u.channels.getOrNull(it)?.r ?: 0.0 }
        delays = IntArray(count) { ((u.channels.getOrNull(it)?.delay ?: 0.0) * rate / 1000).roundToInt() }
        val longest = (delays.maxOrNull() ?: 0) + 1
        rings = Array(count) { FloatArray(longest) }
        ringPos = 0
        // Two Butterworth sections: 24 dB per octave, steep enough to keep voices out of the LFE.
        filters = Array(count) { c ->
            val hz = u.channels.getOrNull(c)?.lowpass ?: 0
            if (hz > 0 && hz < rate * 0.45) arrayOf(Biquad.lowpass(hz.toDouble(), rate), Biquad.lowpass(hz.toDouble(), rate)) else null
        }
        gain = 10.0.pow(u.gainDb / 20)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val u = fx.upmix
        if (applied == null || (u !== applied && u.channelCount == count)) setUp(u)
        val frames = inputBuffer.remaining() / 4
        if (frames == 0) return
        val out = replaceOutputBuffer(frames * count * 2)
        val size = rings[0].size
        while (inputBuffer.hasRemaining()) {
            val l = inputBuffer.short / 32768.0
            val r = inputBuffer.short / 32768.0
            for (c in 0 until count) {
                var s = l * gl[c] + r * gr[c]
                val d = delays[c]
                if (d > 0) {
                    val ring = rings[c]
                    ring[ringPos] = s.toFloat()
                    s = ring[(ringPos - d + size) % size].toDouble()
                }
                filters[c]?.let { f -> s = f[1].next(f[0].next(s)) }
                out.putShort((s * gain * 32767).roundToInt().coerceIn(-32768, 32767).toShort())
            }
            ringPos = (ringPos + 1) % size
        }
        out.flip()
    }
}

/**
 * The volume while upmixing ([AudioFx.upmixVolume]), applied to every channel after the matrix.
 * Multichannel PCM usually goes to a direct HDMI output that Android's own volume doesn't touch,
 * so without this the slider would do nothing. Off (passes through) when not upmixing: the
 * system's volume works there. Changes glide over one buffer, so there are no clicks.
 */
@OptIn(UnstableApi::class)
class VolumeProcessor(private val fx: AudioFx) : BaseAudioProcessor() {
    /** The gain the last buffer ended at; < 0: none yet (start at the target). */
    private var current = -1.0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT || !fx.upmixing) return AudioFormat.NOT_SET
        return inputAudioFormat
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        current = -1.0
    }

    override fun onReset() {
        current = -1.0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val bytes = inputBuffer.remaining()
        if (bytes == 0) return
        val channels = inputAudioFormat.channelCount
        val frames = bytes / (2 * channels)
        val target = gainOf(fx.upmixVolume)
        val out = replaceOutputBuffer(frames * channels * 2)
        val start = if (current < 0) target else current
        if (start == 1.0 && target == 1.0) {
            inputBuffer.limit(inputBuffer.position() + frames * channels * 2)
            out.put(inputBuffer)
        } else {
            val step = (target - start) / frames
            var g = start
            repeat(frames) {
                g += step
                repeat(channels) {
                    out.putShort((inputBuffer.short * g).roundToInt().coerceIn(-32768, 32767).toShort())
                }
            }
        }
        inputBuffer.position(inputBuffer.limit())
        current = target
        out.flip()
    }

    companion object {
        /** 100 % leaves the sound as it is; every 2 % less is 1 dB quieter (1 %: −49.5 dB); 0 is silence. */
        fun gainOf(percent: Int): Double = if (percent <= 0) 0.0 else 10.0.pow((percent.coerceAtMost(100) - 100) * 0.5 / 20)
    }
}

/**
 * Tempo and pitch (Sonic), the equalizer, then reverb, then the upmix and its volume: the effects
 * in the order Limusic applies them, with the room heard at the song's new speed and new tone.
 */
@OptIn(UnstableApi::class)
class EffectsChain(fx: AudioFx) : AudioProcessorChain {
    private val sonic = SonicAudioProcessor()
    private val processors = arrayOf<AudioProcessor>(sonic, EqualizerProcessor(fx), ReverbProcessor(fx), UpmixProcessor(fx), VolumeProcessor(fx))

    override fun getAudioProcessors(): Array<AudioProcessor> = processors

    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters): PlaybackParameters {
        sonic.setSpeed(playbackParameters.speed)
        sonic.setPitch(playbackParameters.pitch)
        return playbackParameters
    }

    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean) = false

    override fun getMediaDuration(playoutDuration: Long): Long =
        if (sonic.isActive) sonic.getMediaDuration(playoutDuration) else playoutDuration

    override fun getSkippedOutputFrameCount() = 0L
}
