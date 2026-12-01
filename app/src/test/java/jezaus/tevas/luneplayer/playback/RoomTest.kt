package jezaus.tevas.luneplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.random.Random

/**
 * The reverb's partitioned convolution (head, mid and far stages, packed stereo FFTs) must give
 * what plain convolution gives. A sparse impulse response, with taps in every stage and on the
 * stage boundaries, keeps the reference cheap.
 */
class RoomTest {

    private val taps = listOf(
        0 to 0.9f, 1 to -0.3f, 1023 to 0.2f, 1024 to 0.25f, 5000 to -0.4f, 8191 to 0.15f,
        8192 to 0.5f, 20000 to -0.35f, 65535 to 0.3f, 65536 to -0.45f, 70000 to 0.2f, 99999 to 0.1f,
    )

    private fun ir(size: Int, right: Boolean) = FloatArray(size).also { a ->
        for ((i, g) in taps) if (i < size) a[i] = if (right) -g * 0.5f else g
    }

    private fun direct(x: FloatArray, h: FloatArray, n: Int): Float {
        var s = 0f
        for ((i, _) in taps) if (i < h.size && n - i >= 0) s += h[i] * x[n - i]
        return s
    }

    @Test
    fun matchesDirectConvolution() {
        val size = 100_000
        val irL = ir(size, right = false)
        val irR = ir(size, right = true)
        val room = Room(listOf("test"), irL, irR, inline = true)
        val rnd = Random(1)
        val blocks = 200 // 204 800 frames: past the far stage's first results
        val b = Room.HEAD_BLOCK
        val xL = FloatArray(blocks * b) { rnd.nextFloat() * 2 - 1 }
        val xR = FloatArray(blocks * b) { rnd.nextFloat() * 2 - 1 }
        val inL = FloatArray(b); val inR = FloatArray(b)
        val outL = FloatArray(b); val outR = FloatArray(b)
        var worst = 0f
        for (blk in 0 until blocks) {
            System.arraycopy(xL, blk * b, inL, 0, b)
            System.arraycopy(xR, blk * b, inR, 0, b)
            room.process(inL, inR, outL, outR)
            for (i in 0 until b) {
                val n = blk * b + i
                worst = maxOf(worst, abs(outL[i] - direct(xL, irL, n)), abs(outR[i] - direct(xR, irR, n)))
            }
        }
        assertTrue("largest error $worst", worst < 1e-3f)
    }

    @Test
    fun clearSilencesTheTail() {
        val size = 100_000
        val room = Room(listOf("test"), ir(size, false), ir(size, true), inline = true)
        val b = Room.HEAD_BLOCK
        val noise = FloatArray(b) { Random(it).nextFloat() - 0.5f }
        val silence = FloatArray(b)
        val outL = FloatArray(b); val outR = FloatArray(b)
        repeat(100) { room.process(noise, noise, outL, outR) }
        room.clear()
        var peak = 0f
        repeat(150) {
            room.process(silence, silence, outL, outR)
            for (i in 0 until b) peak = maxOf(peak, abs(outL[i]), abs(outR[i]))
        }
        assertEquals(0f, peak, 1e-6f)
    }
}
