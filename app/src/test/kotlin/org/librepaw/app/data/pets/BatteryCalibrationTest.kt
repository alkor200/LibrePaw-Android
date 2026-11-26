package org.librepaw.app.data.pets

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Mirrors the iOS app's BatteryCalibrationTests case for case. */
class BatteryCalibrationTest {
  private val start = 1_794_000_000_000L
  private val hour = 3_600_000L

  /** A 100-hour discharge from [full] to [empty], one report every 30 minutes, voltage falling linearly with time. */
  private fun linearDischarge(fromHours: Double = 0.0, full: Double = 4.1, empty: Double = 3.2) =
    (0..200).map { step ->
      val fraction = step / 200.0
      // Whole milliseconds, a rounding error would make some of the 30-minute gaps a millisecond too long to count as active.
      BatteryCalibration.Sample(start + (fromHours * hour).toLong() + step * 30 * 60_000L, full - fraction * (full - empty))
    }

  /** The level shown over [samples] with [curve], read from the smoothed voltage like the app does, against how much of the runtime is left. */
  private fun worstDeviationFromStraightLine(samples: List<BatteryCalibration.Sample>, curve: BatteryCurve): Double {
    val smoothed = BatteryCalibration.smoothed(samples)
    val first = smoothed.first()
    val runtime = (smoothed.last().timeMillis - first.timeMillis).toDouble()
    return smoothed.maxOf { abs(curve.percent(it.volts) - 100 * (1 - (it.timeMillis - first.timeMillis) / runtime)) }
  }

  @Test
  fun aLinearDischarge_yieldsACurveTheLevelFallsEvenlyWith() {
    val samples = linearDischarge()
    val curve = BatteryCalibration.curve(samples)!!

    assertEquals(1, curve.cycleCount)
    assertEquals(100 * hour.toDouble(), curve.averageActiveRuntimeMillis!!.toDouble(), 1_000.0)
    assertEquals(0.0, curve.percent(3.0), 0.0)
    assertEquals(100.0, curve.percent(4.1), 0.0)
    assertTrue(worstDeviationFromStraightLine(samples, curve) < 3)
  }

  @Test
  fun withoutAFullDischargeOnRecord_thereIsNothingToLearn() {
    // Charged again at 3.6 V, never ran down.
    val partial = linearDischarge(full = 4.1, empty = 3.6)
    // Charged again, but only part way (below the full voltage), then run down to empty.
    val halfStart = linearDischarge(fromHours = 200.0, full = 3.95, empty = 3.2)

    assertNull(BatteryCalibration.curve(partial + halfStart))
  }

  @Test
  fun eachChargeSplitsTheHistory_severalFullDischargesAreAveraged() {
    val curve = BatteryCalibration.curve(linearDischarge() + linearDischarge(fromHours = 150.0))!!

    assertEquals(2, curve.cycleCount)
    assertTrue(worstDeviationFromStraightLine(linearDischarge(), curve) < 3)
  }

  @Test
  fun aSagUnderLoadThatRecovers_isNeitherAChargeNorTheBatteryRunningLow() {
    // Like a real MT710: the voltage drops by 0.4 V for an hour while the modem is busy, then comes
    // back. Twice, once early, once late.
    val samples = linearDischarge().toMutableList()
    for (index in listOf(60, 61, 150, 151)) samples[index] = samples[index].copy(volts = samples[index].volts - 0.4)

    val curve = BatteryCalibration.curve(samples)!!

    assertEquals(1, curve.cycleCount)
    assertEquals(100 * hour.toDouble(), curve.averageActiveRuntimeMillis!!.toDouble(), 1_000.0)
    assertTrue(worstDeviationFromStraightLine(samples, curve) < 3)
    assertEquals(1, BatteryCalibration.discharges(samples).size)
  }

  @Test
  fun aChargeIsMeasuredInActiveTime_hoursOnStandbyAtHomeDoNotCount() {
    // Ten walks of one hour each, a report every 5 minutes, the voltage falling only then, with 11
    // hours of silence (standby at home) after each.
    val samples = mutableListOf<BatteryCalibration.Sample>()
    var time = start
    var volts = 4.1
    repeat(10) {
      repeat(13) {
        samples += BatteryCalibration.Sample(time, volts)
        time += 5 * 60_000L
        volts -= 0.9 / 130
      }
      time += 11 * hour
    }

    val curve = BatteryCalibration.curve(samples)!!

    assertEquals(10 * hour.toDouble(), curve.averageActiveRuntimeMillis!!.toDouble(), hour.toDouble())
    // Half way down in voltage, half of the walking time is left, not half of the five and a half
    // days on the clock.
    assertEquals(5 * hour.toDouble(), curve.activeTimeLeftMillis(curve.percent(3.65))!!.toDouble(), 1.5 * hour)
    assertNull(BatteryCurve.GENERIC.activeTimeLeftMillis(BatteryCurve.GENERIC.percent(3.8)))
  }

  @Test
  fun smoothingNeverReachesBackAcrossACharge() {
    val samples = linearDischarge() + linearDischarge(fromHours = 150.0)
    val smoothed = BatteryCalibration.smoothed(samples)

    assertEquals(samples.size, smoothed.size)
    // The first report after charging reads full, not a median with the empty battery before.
    assertEquals(4.1, smoothed[201].volts, 0.0)
  }

  @Test
  fun aReportedPercentageWins_aVoltageAloneIsEstimatedWithTheGivenCurve() {
    val curve = BatteryCalibration.curve(linearDischarge())!!
    fun position(percent: Double?, volts: Double?) =
      PetPosition(1, 1, 0.0, 0.0, 0L, 0.0, address = null, batteryLevelPercent = percent, batteryVoltage = volts)

    assertEquals(BatteryReading(76.0, isEstimate = false), position(76.0, 3.65).battery(curve))
    assertEquals(BatteryReading(0.0, isEstimate = true), position(null, 3.0).battery(curve))
    assertNull(position(null, null).battery(curve))
  }

  @Test
  fun theGenericFallback_clampsOutsideItsRange() {
    assertEquals(100.0, BatteryCurve.GENERIC.percent(4.5), 0.0)
    assertEquals(0.0, BatteryCurve.GENERIC.percent(3.0), 0.0)
  }
}
