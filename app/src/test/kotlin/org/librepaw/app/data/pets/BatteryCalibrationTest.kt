package org.librepaw.app.data.pets

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Mirrors the iOS app's BatteryCalibrationTests case for case. */
class BatteryCalibrationTest {
  private val start = 1_794_000_000_000L

  /** A 100-hour discharge from [full] to [empty], one report every 30 minutes, voltage falling linearly with time. */
  private fun linearDischarge(fromHours: Double = 0.0, full: Double = 4.1, empty: Double = 3.2) =
    (0..200).map { step ->
      val fraction = step / 200.0
      BatteryCalibration.Sample(start + ((fromHours + fraction * 100) * 3_600_000).toLong(), full - fraction * (full - empty))
    }

  @Test
  fun aLinearDischarge_yieldsALinearCurveFromEmptyToFull() {
    val curve = BatteryCalibration.curve(linearDischarge())!!

    assertEquals(1, curve.cycleCount)
    assertEquals(0.0, curve.percent(3.2), 0.0)
    assertEquals(100.0, curve.percent(4.1), 0.0)
    // Half way in voltage is half way in runtime here.
    assertEquals(50.0, curve.percent(3.65), 2.0)
    assertEquals(100 * 3_600_000L, curve.averageRuntimeMillis)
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
    assertEquals(50.0, curve.percent(3.65), 2.0)
  }

  @Test
  fun aVoltageRecoveringWhileIdle_doesNotCountAsChargeComingBack() {
    val samples = linearDischarge().toMutableList()
    // A brief rebound mid-way, below the charge threshold.
    samples[100] = samples[100].copy(volts = samples[100].volts + 0.2)

    val curve = BatteryCalibration.curve(samples)!!

    assertEquals(1, curve.cycleCount)
    assertEquals(50.0, curve.percent(3.65), 2.0)
  }

  @Test
  fun aReportedPercentageWins_aVoltageAloneIsEstimatedWithTheGivenCurve() {
    val curve = BatteryCalibration.curve(linearDischarge())!!
    fun position(percent: Double?, volts: Double?) =
      PetPosition(1, 1, 0.0, 0.0, 0L, 0.0, address = null, batteryLevelPercent = percent, batteryVoltage = volts)

    assertEquals(BatteryReading(76.0, isEstimate = false), position(76.0, 3.65).battery(curve))
    assertEquals(BatteryReading(0.0, isEstimate = true), position(null, 3.2).battery(curve))
    assertNull(position(null, null).battery(curve))
  }

  @Test
  fun theGenericFallback_clampsOutsideItsRange() {
    assertEquals(100.0, BatteryCurve.GENERIC.percent(4.5), 0.0)
    assertEquals(0.0, BatteryCurve.GENERIC.percent(3.0), 0.0)
  }
}
