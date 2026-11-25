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
  val batteryLevelPercent: Double?,
)
