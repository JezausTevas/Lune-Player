package jezaus.tevas.luneplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

/** The equalizer's curve: through every band's setting, and smooth (no sag) between bands. */
class EqualizerCurveTest {

    private val rate = 48000
    private val bands = EqConfig.BANDS

    private fun response(target: DoubleArray, hz: Double): Double {
        val g = EqualizerProcessor.filterGains(target, rate)
        return bands.indices.sumOf { EqualizerProcessor.bandDb(bands[it], g[it], hz, rate) }
    }

    private fun gains(vararg g: Double) = g

    @Test
    fun flatStaysFlat() {
        val g = EqualizerProcessor.filterGains(DoubleArray(bands.size), rate)
        assertTrue(g.all { it == 0.0 })
    }

    @Test
    fun passesThroughEverySetting() {
        val curves = listOf(
            gains(6.0, 5.0, 4.0, 2.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0),        // bass boost
            gains(5.0, 4.0, 3.0, 1.0, -1.0, -1.0, 1.0, 3.0, 4.0, 5.0),      // rock
            gains(-6.0, -3.0, 2.0, 3.0, 1.0, 0.0, 1.0, 2.0, 1.0, 0.0),      // small speakers
            gains(0.0, 0.0, 0.0, 0.0, 12.0, 0.0, 0.0, 0.0, 0.0, 0.0),       // one band alone
            gains(12.0, 12.0, 12.0, 12.0, 12.0, 12.0, 12.0, 12.0, 12.0, 12.0),
        )
        for (c in curves) for (i in bands.indices) {
            assertEquals("${c.toList()} at ${bands[i]} Hz", c[i], response(c, bands[i]), 0.5)
        }
    }

    @Test
    fun noSagBetweenBoostedNeighbours() {
        // Every band at +6: the curve between centres stays at +6, not dipping towards 0.
        val all = DoubleArray(bands.size) { 6.0 }
        for (i in 0 until bands.size - 1) {
            val mid = sqrt(bands[i] * bands[i + 1])
            assertEquals("between ${bands[i]} and ${bands[i + 1]} Hz", 6.0, response(all, mid), 1.0)
        }
        // Two neighbours at +6, the rest at 0: still close to +6 halfway between them.
        val two = DoubleArray(bands.size).also { it[4] = 6.0; it[5] = 6.0 }
        val between = response(two, sqrt(bands[4] * bands[5]))
        assertTrue("halfway between two +6 dB bands: $between dB", between > 5.0 && between < 7.5)
    }

    @Test
    fun staysSmoothBetweenDifferentSettings() {
        // From +6 to −6 on neighbouring bands: halfway is near 0, not over- or undershooting.
        val step = DoubleArray(bands.size).also { it[4] = 6.0; it[5] = -6.0 }
        val mid = response(step, sqrt(bands[4] * bands[5]))
        assertTrue("halfway between +6 and −6 dB: $mid dB", abs(mid) < 2.0)
    }
}
