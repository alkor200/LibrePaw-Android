package org.librepaw.app.data.pets

import java.util.Calendar
import java.util.TimeZone

/**
 * Everything the Statistics screen shows about a pet's walks, computed from its excursions over a
 * range of days. Same as the iOS app's ExcursionStatistics.
 *
 * Walks are closed excursions that weren't likely vehicle trips (see [Excursion.isLikelyVehicleTrip]),
 * the same ones the lifetime totals count. An excursion still ongoing counts toward its day's and
 * the overall totals with what's known so far, but not toward distributions or records, it isn't
 * finished yet. Every day of the range is present in [days], days without a walk included, so
 * averages and the calendar reflect them.
 *
 * @param from the first day of the range (any moment on it), `null` for "since the first walk on record".
 * @param firstDayOfWeek a [Calendar] weekday constant, where weeks start (Monday in Germany).
 */
class ExcursionStatistics(
  excursions: List<Excursion>,
  from: Long?,
  now: Long = System.currentTimeMillis(),
  private val timeZone: TimeZone = TimeZone.getDefault(),
  firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek,
) {
  data class Day(
    /** Start of the day. */
    val date: Long,
    val distanceMeters: Double,
    val durationMillis: Long,
    val walkCount: Int,
  )

  data class Week(
    /** Start of the week. */
    val date: Long,
    val distanceMeters: Double,
    val durationMillis: Long,
    val walkCount: Int,
    /** How many of its days lie in the range, fewer than 7 for the range's first and current week. */
    val dayCount: Int,
  ) {
    /** Comparable between full and partial weeks, unlike the total. */
    val averageDistancePerDay: Double
      get() = if (dayCount > 0) distanceMeters / dayCount else 0.0
  }

  data class WeekdayAverage(
    /** A [Calendar] weekday constant, [Calendar.SUNDAY] is 1. */
    val weekday: Int,
    /** Averaged over every occurrence of this weekday in the range. */
    val distanceMeters: Double,
    val durationMillis: Long,
    val walksPerDay: Double,
  )

  data class Bucket(
    val lowerBound: Double,
    /** `null` for the open-ended last bucket. */
    val upperBound: Double?,
    val count: Int,
  )

  /** Closed walks in the range, oldest first. */
  val walks: List<Excursion>

  /** The excursion still going on, if any. */
  val ongoing: Excursion?

  /** Every day of the range, oldest first. */
  val days: List<Day>

  /** Every week of the range, oldest first. */
  val weeks: List<Week>

  /** One per weekday, starting with [firstDayOfWeek]. */
  val weekdays: List<WeekdayAverage>

  /** How many walks started in each hour of the day, 24 entries. */
  val startHours: List<Int>

  /** Lower bounds in milliseconds. */
  val durationBuckets: List<Bucket>

  /** Lower bounds in meters. */
  val distanceBuckets: List<Bucket>

  /** Excursions in the range left out as likely vehicle trips. */
  val vehicleTripCount: Int

  /** Walks in the range that ended with the tracker losing its signal, their distance and duration are only what was recorded. */
  val lostSignalCount: Int

  init {
    val rangeStart = from?.let(::startOfDay)
    val inRange = excursions.filter { (rangeStart == null || it.startTime >= rangeStart) && it.startTime <= now }.sortedBy { it.startTime }

    vehicleTripCount = inRange.count { it.endTime != null && it.isLikelyVehicleTrip }
    val counted = inRange.filterNot { it.isLikelyVehicleTrip }
    walks = counted.filter { it.endTime != null }
    ongoing = counted.lastOrNull { it.isOngoing }
    lostSignalCount = walks.count { it.endedWithLostSignal }

    // Days
    val today = startOfDay(now)
    val firstDay = rangeStart ?: counted.firstOrNull()?.let { startOfDay(it.startTime) } ?: today
    val byDay = counted.groupBy { startOfDay(it.startTime) }
    val days = mutableListOf<Day>()
    var day = firstDay
    while (day <= today) {
      val onDay = byDay[day].orEmpty()
      days +=
        Day(
          date = day,
          distanceMeters = onDay.sumOf { it.distanceMeters ?: 0.0 },
          durationMillis = onDay.sumOf { it.durationMillis ?: (now - it.startTime) },
          walkCount = onDay.size,
        )
      day = addDays(day, 1)
    }
    this.days = days

    // Weeks
    weeks =
      days
        .groupBy { startOfWeek(it.date, firstDayOfWeek) }
        .map { (week, inWeek) ->
          Week(week, inWeek.sumOf { it.distanceMeters }, inWeek.sumOf { it.durationMillis }, inWeek.sumOf { it.walkCount }, inWeek.size)
        }

    // Weekdays, starting with the first day of the week
    weekdays =
      (0 until 7).map { offset ->
        val weekday = (firstDayOfWeek - 1 + offset) % 7 + 1
        val matching = days.filter { field(it.date, Calendar.DAY_OF_WEEK) == weekday }
        val count = maxOf(matching.size, 1)
        WeekdayAverage(
          weekday = weekday,
          distanceMeters = matching.sumOf { it.distanceMeters } / count,
          durationMillis = matching.sumOf { it.durationMillis } / count,
          walksPerDay = matching.sumOf { it.walkCount }.toDouble() / count,
        )
      }

    // Distributions
    val hours = MutableList(24) { 0 }
    for (walk in walks) hours[field(walk.startTime, Calendar.HOUR_OF_DAY)]++
    startHours = hours
    durationBuckets = buckets(walks.mapNotNull { it.durationMillis?.toDouble() }, DURATION_BUCKET_BOUNDS_MILLIS)
    distanceBuckets = buckets(walks.mapNotNull { it.distanceMeters }, DISTANCE_BUCKET_BOUNDS_METERS)
  }

  // MARK: - Totals and averages

  val totalDistanceMeters: Double
    get() = days.sumOf { it.distanceMeters }

  val totalDurationMillis: Long
    get() = days.sumOf { it.durationMillis }

  val walkCount: Int
    get() = walks.size

  val dayCount: Int
    get() = days.size

  val averageDistancePerDay: Double
    get() = if (dayCount > 0) totalDistanceMeters / dayCount else 0.0

  val averageDurationPerDayMillis: Long
    get() = if (dayCount > 0) totalDurationMillis / dayCount else 0L

  val averageWalksPerDay: Double
    get() = if (dayCount > 0) days.sumOf { it.walkCount }.toDouble() / dayCount else 0.0

  val averageDistancePerWalk: Double?
    get() = if (walks.isEmpty()) null else walks.sumOf { it.distanceMeters ?: 0.0 } / walks.size

  val averageDurationPerWalkMillis: Long?
    get() = if (walks.isEmpty()) null else walks.sumOf { it.durationMillis ?: 0L } / walks.size

  /** Over every closed walk together, not an average of averages. */
  val averageSpeedKmh: Double?
    get() {
      val distance = walks.sumOf { it.distanceMeters ?: 0.0 }
      val duration = walks.sumOf { it.durationMillis ?: 0L }
      return if (duration > 0) distance / duration * 3_600.0 else null
    }

  // MARK: - Records

  val farthestWalk: Excursion?
    get() = walks.maxByOrNull { it.distanceMeters ?: 0.0 }

  val longestWalk: Excursion?
    get() = walks.maxByOrNull { it.durationMillis ?: 0L }

  /** Walks shorter than [MINIMUM_DURATION_FOR_SPEED_RECORD_MILLIS] are left out, a few minutes of trotting says little about a pet's pace. */
  val fastestWalk: Excursion?
    get() = walks.filter { (it.durationMillis ?: 0L) >= MINIMUM_DURATION_FOR_SPEED_RECORD_MILLIS }.maxByOrNull { it.averageSpeedKmh ?: 0.0 }

  val mostActiveDay: Day?
    get() = days.filter { it.distanceMeters > 0 }.maxByOrNull { it.distanceMeters }

  /** Consecutive days with at least one walk, up to today, or up to yesterday while today has none yet. */
  val currentStreak: Int
    get() {
      val upToToday = if (days.lastOrNull()?.walkCount == 0) days.dropLast(1) else days
      return upToToday.asReversed().takeWhile { it.walkCount > 0 }.size
    }

  val longestStreak: Int
    get() {
      var longest = 0
      var current = 0
      for (day in days) {
        current = if (day.walkCount > 0) current + 1 else 0
        longest = maxOf(longest, current)
      }
      return longest
    }

  /** The walk that started earliest in the day, by time of day, with the day starting at [DAY_BOUNDARY_HOUR]. */
  val earliestStartingWalk: Excursion?
    get() = walks.minByOrNull { minuteOfDay(it.startTime) }

  /** The walk that started latest in the day, see [earliestStartingWalk]: a walk at 1:17 at night is a very late one. */
  val latestStartingWalk: Excursion?
    get() = walks.maxByOrNull { minuteOfDay(it.startTime) }

  private fun minuteOfDay(epochMillis: Long): Int {
    val minute = field(epochMillis, Calendar.HOUR_OF_DAY) * 60 + field(epochMillis, Calendar.MINUTE)
    return (minute - DAY_BOUNDARY_HOUR * 60 + 24 * 60) % (24 * 60)
  }

  private fun calendar(epochMillis: Long): Calendar = Calendar.getInstance(timeZone).apply { timeInMillis = epochMillis }

  private fun field(epochMillis: Long, field: Int): Int = calendar(epochMillis).get(field)

  private fun startOfDay(epochMillis: Long): Long =
    calendar(epochMillis).run {
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
      timeInMillis
    }

  private fun addDays(startOfDay: Long, days: Int): Long = calendar(startOfDay).run {
    add(Calendar.DAY_OF_MONTH, days)
    timeInMillis
  }

  private fun startOfWeek(startOfDay: Long, firstDayOfWeek: Int): Long =
    addDays(startOfDay, -((field(startOfDay, Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7))

  companion object {
    val DURATION_BUCKET_BOUNDS_MILLIS: List<Double> = listOf(0, 15, 30, 45, 60, 90).map { it * 60_000.0 }
    val DISTANCE_BUCKET_BOUNDS_METERS: List<Double> = listOf(0.0, 500.0, 1_000.0, 2_000.0, 3_000.0, 5_000.0)
    const val MINIMUM_DURATION_FOR_SPEED_RECORD_MILLIS = 10 * 60_000L

    /** Where a "day" starts for [earliestStartingWalk] and [latestStartingWalk]. */
    const val DAY_BOUNDARY_HOUR = 4

    private fun buckets(values: List<Double>, bounds: List<Double>): List<Bucket> =
      bounds.mapIndexed { index, lower ->
        val upper = bounds.getOrNull(index + 1)
        Bucket(lower, upper, values.count { it >= lower && (upper == null || it < upper) })
      }
  }
}
