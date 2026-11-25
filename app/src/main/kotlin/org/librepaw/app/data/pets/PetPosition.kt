package org.librepaw.app.data.pets

import kotlinx.serialization.Serializable

@Serializable
data class PetPosition(
  val id: Long,
  val petId: Int,
  val latitude: Double,
  val longitude: Double,
  /** Epoch milliseconds, parsed from the position's `fixTime`. */
  val recordedAt: Long,
  val speedKilometersPerHour: Double,
  val address: String?,
  /** The tracker's own reported battery percentage, if it reports one. */
  val batteryLevelPercent: Double?,
  /** The tracker's reported battery voltage, if it reports one. */
  val batteryVoltage: Double? = null,
) {
  /**
   * What to show for the battery: the reported percentage when there is one, otherwise one
   * estimated from [batteryVoltage] with [curve] (this tracker's own, see
   * PetRepository.batteryCurve), flagged as such.
   */
  fun battery(curve: BatteryCurve = BatteryCurve.GENERIC): BatteryReading? {
    batteryLevelPercent?.let { return BatteryReading(it, isEstimate = false) }
    return batteryVoltage?.let { BatteryReading(curve.percent(it), isEstimate = true) }
  }
}
