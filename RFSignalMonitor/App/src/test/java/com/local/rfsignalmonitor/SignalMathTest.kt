package com.local.rfsignalmonitor

import com.local.rfsignalmonitor.domain.PingMethod
import com.local.rfsignalmonitor.domain.PingSample
import com.local.rfsignalmonitor.domain.SignalGrade
import com.local.rfsignalmonitor.domain.SignalMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SignalMathTest {

    @Test
    fun lteBandsFromEarfcn() {
        assertEquals(3, SignalMath.lteBandFromEarfcn(1650))   // Jio/Airtel B3
        assertEquals(40, SignalMath.lteBandFromEarfcn(38950)) // B40 TDD
        assertEquals(5, SignalMath.lteBandFromEarfcn(2560))   // B5
        assertEquals(28, SignalMath.lteBandFromEarfcn(9435))  // B28
        assertNull(SignalMath.lteBandFromEarfcn(99_999))
    }

    @Test
    fun nrArfcnToFrequencyAndBand() {
        assertEquals(3600.0, SignalMath.nrArfcnToMhz(640_000), 0.001)
        assertEquals(78, SignalMath.nrBandFromArfcn(640_000))  // n78 3.6 GHz
        assertEquals(28, SignalMath.nrBandFromArfcn(156_510))  // 782.55 MHz → n28
        assertEquals("n78", SignalMath.nrBandLabel(null, 636_666))
        assertEquals("n41", SignalMath.nrBandLabel(intArrayOf(41), 636_666)) // API-reported band wins
    }

    @Test
    fun timingAdvanceDistance() {
        assertEquals(781, SignalMath.lteTimingAdvanceToMeters(10))
        assertNull(SignalMath.lteTimingAdvanceToMeters(5000))
        assertEquals(1499, SignalMath.nrTimingAdvanceMicrosToMeters(10))
    }

    @Test
    fun gradeThresholds() {
        assertEquals(SignalGrade.GOOD, SignalMath.gradeRsrp(-85))
        assertEquals(SignalGrade.FAIR, SignalMath.gradeRsrp(-100))
        assertEquals(SignalGrade.POOR, SignalMath.gradeRsrp(-115))
        assertEquals(SignalGrade.GOOD, SignalMath.gradeSinr(20))
        assertEquals(SignalGrade.FAIR, SignalMath.gradeSinr(5))
        assertEquals(SignalGrade.POOR, SignalMath.gradeSinr(-3))
        assertEquals(SignalGrade.UNKNOWN, SignalMath.gradeSinr(null))
    }

    @Test
    fun pingStatsJitterAndLoss() {
        val samples = listOf(20.0, 30.0, null, 25.0).mapIndexed { i, ms -> PingSample(i * 1000L, ms, PingMethod.ICMP) }
        val stats = SignalMath.pingStats(samples)
        assertEquals(25.0, stats.averageMs!!, 0.001)
        assertEquals(7.5, stats.jitterMs!!, 0.001) // |30-20| and |25-30|
        assertEquals(25.0, stats.lossPercent, 0.001)
        assertEquals(20.0, stats.minMs!!, 0.0)
    }
}
