package org.librepaw.app.data.pets

import kotlinx.serialization.Serializable

@Serializable
data class CachedLifetimeStats(
  val totalDistanceMeters: Double,
  val totalDurationMillis: Long,
  val cachedThroughEndTime: Long?,
  /** Start of the earliest excursion folded into the totals above, see [LifetimeStats.firstExcursionStartTime]. */
  val firstExcursionStartTime: Long? = null,
)
