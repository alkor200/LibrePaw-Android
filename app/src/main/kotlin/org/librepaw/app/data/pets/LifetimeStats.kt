package org.librepaw.app.data.pets

import java.util.Calendar
import java.util.TimeZone
import kotlin.math.roundToLong

data class LifetimeStats(
  val totalDistanceMeters: Double,
  val totalDurationMillis: Long,
  /** When the earliest excursion counted in the totals started, `null` while there is none. What [dailyAverages] counts days from. */
  val firstExcursionStartTime: Long? = null,
) {
  data class DailyAverages(val distanceMeters: Double, val durationMillis: Long)

  /**
   * The totals spread over every calendar day from the first excursion's day through [nowMillis]'s,
   * both included, so days without a walk pull the average down the way they should. `null`
   * without any excursion yet.
   */
  fun dailyAverages(nowMillis: Long = System.currentTimeMillis(), timeZone: TimeZone = TimeZone.getDefault()): DailyAverages? {
    val first = firstExcursionStartTime ?: return null
    // Rounded rather than divided exactly: a day across a DST switch is 23 or 25 hours long.
    val days = ((startOfDay(nowMillis, timeZone) - startOfDay(first, timeZone)) / DAY_MILLIS.toDouble()).roundToLong() + 1
    if (days <= 0) return null
    return DailyAverages(totalDistanceMeters / days, totalDurationMillis / days)
  }

  private fun startOfDay(epochMillis: Long, timeZone: TimeZone): Long =
    Calendar.getInstance(timeZone).run {
      timeInMillis = epochMillis
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
      timeInMillis
    }

  private companion object {
    const val DAY_MILLIS = 24 * 60 * 60 * 1000L
  }
}
