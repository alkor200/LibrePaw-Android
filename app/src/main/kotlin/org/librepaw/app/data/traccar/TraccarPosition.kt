package org.librepaw.app.data.traccar

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull

/** A position fix as returned by Traccar's `/api/positions` endpoint. */
@Serializable
data class TraccarPosition(
  val id: Long,
  val deviceId: Int,
  val fixTime: String,
  val latitude: Double,
  val longitude: Double,
  /** Knots, not km/h; Traccar reports speed in knots regardless of locale. */
  val speed: Double,
  val address: String? = null,
  val attributes: Map<String, JsonElement> = emptyMap(),
) {
  /**
   * Battery voltage, for trackers that report only that and no percentage, e.g. the Mictrack MT710
   * over Traccar's `tlt2h` protocol. Traccar's own convention is the `battery` attribute, in volts.
   */
  val batteryVoltage: Double?
    get() = (attributes["battery"] as? JsonPrimitive)?.doubleOrNull
}
