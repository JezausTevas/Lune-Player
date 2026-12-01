package jezaus.tevas.luneplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/** The equalizer's band filters do what their sliders say (the web UI draws the same curve). */
class EqualizerTest {

    /** |H(e^jw)| of a biquad, in dB. */
    private fun responseDb(c: DoubleArray, hz: Double, rate: Int): Double {
        val w = 2 * PI * hz / rate
        val (b0, b1, b2, a1, a2) = c.toList()
        val nr = b0 + b1 * cos(w) + b2 * cos(2 * w); val ni = -(b1 * sin(w) + b2 * sin(2 * w))
        val dr = 1 + a1 * cos(w) + a2 * cos(2 * w); val di = -(a1 * sin(w) + a2 * sin(2 * w))
        return 20 * log10(sqrt(nr * nr + ni * ni) / sqrt(dr * dr + di * di))
    }

    @Test
    fun bandGainIsExactAtItsCentre() {
        for (rate in listOf(44_100, 48_000)) for (hz in EqConfig.BANDS.filter { it < rate * 0.45 }) {
            for (db in listOf(-12.0, -3.5, 6.0, 12.0)) {
                assertEquals("$hz Hz at $rate", db, responseDb(EqualizerProcessor.peaking(hz, db, rate), hz, rate), 0.01)
            }
        }
    }

    @Test
    fun bandLeavesFarFrequenciesAlone() {
        val c = EqualizerProcessor.peaking(1000.0, 12.0, 48_000)
        assertEquals(0.0, responseDb(c, 31.0, 48_000), 0.3)
        assertEquals(0.0, responseDb(c, 16_000.0, 48_000), 0.5)
        // An octave away it is well down from the peak: neighbours blend, they don't pile up.
        assertEquals(true, responseDb(c, 2000.0, 48_000) < 7.0)
    }
}
