package org.librepaw.app.data.pets

import java.util.Calendar
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Mirrors the iOS app's ExcursionStatisticsTests case for case. */
class ExcursionStatisticsTest {
  private val berlin = TimeZone.getTimeZone("Europe/Berlin")

  private fun date(day: Int, hour: Int, minute: Int = 0): Long =
    Calendar.getInstance(berlin).apply { clear(); set(2026, Calendar.NOVEMBER, day, hour, minute) }.timeInMillis

  private fun walk(id: Long, day: Int, hour: Int, minutes: Long, meters: Double, lostSignal: Boolean = false): Excursion {
    val start = date(day, hour)
    return Excursion(id, start, start + minutes * 60_000, null, null, meters, null, null, endedWithLostSignal = lostSignal)
  }

  // Mon 16 to Sun 22 November 2026, "now" Sunday evening.
  private val week =
    listOf(
      walk(1, day = 16, hour = 8, minutes = 30, meters = 1_500.0),
      walk(2, day = 16, hour = 18, minutes = 60, meters = 3_000.0),
      walk(3, day = 17, hour = 7, minutes = 20, meters = 1_000.0),
      // Wednesday 18: nothing.
      walk(4, day = 19, hour = 21, minutes = 45, meters = 2_500.0, lostSignal = true),
      walk(5, day = 20, hour = 12, minutes = 10, meters = 200.0),
      walk(6, day = 21, hour = 9, minutes = 30, meters = 20_000.0), // 40 km/h, a car ride
      walk(7, day = 22, hour = 10, minutes = 90, meters = 6_000.0),
    )

  private fun statistics(excursions: List<Excursion> = week, from: Long? = date(16, 0), now: Long = date(22, 20)) =
    ExcursionStatistics(excursions, from, now, berlin, Calendar.MONDAY)

  private val stats = statistics()

  @Test
  fun everyDayOfTheRangeIsThere_walklessOnesIncluded_carRidesLeftOut() {
    assertEquals(7, stats.dayCount)
    assertEquals(listOf(2, 1, 0, 1, 1, 0, 1), stats.days.map { it.walkCount })
    assertEquals(4_500.0, stats.days[0].distanceMeters, 0.0)
    assertEquals(1, stats.vehicleTripCount)
    assertEquals(6, stats.walkCount)
    assertEquals(1, stats.lostSignalCount)
  }

  @Test
  fun totalsAndAverages() {
    assertEquals(14_200.0, stats.totalDistanceMeters, 0.0)
    assertEquals(255 * 60_000L, stats.totalDurationMillis)
    assertEquals(14_200.0 / 7, stats.averageDistancePerDay, 0.001)
    assertEquals(14_200.0 / 6, stats.averageDistancePerWalk!!, 0.001)
    assertEquals(14.2 / (255.0 / 60), stats.averageSpeedKmh!!, 0.001)
  }

  @Test
  fun records_ignoringWalksTooShortForASpeedRecord() {
    assertEquals(7L, stats.farthestWalk?.id)
    assertEquals(7L, stats.longestWalk?.id)
    // Walk 5 is 1.2 km/h but only 10 minutes, still counts; walk 2 and 7 are 3 and 4 km/h.
    assertEquals(7L, stats.fastestWalk?.id)
    assertEquals(date(22, 0), stats.mostActiveDay?.date)
    assertEquals(3L, stats.earliestStartingWalk?.id)
    assertEquals(4L, stats.latestStartingWalk?.id)
  }

  @Test
  fun aWalkAfterMidnight_countsAsTheLatestOfTheDay_notTheEarliest() {
    val night = walk(8, day = 18, hour = 1, minutes = 15, meters = 500.0)
    val stats = statistics(week + night)

    assertEquals(3L, stats.earliestStartingWalk?.id)
    assertEquals(8L, stats.latestStartingWalk?.id)
  }

  @Test
  fun weeksKnowHowManyOfTheirDaysAreInTheRange() {
    val stats = statistics(from = date(19, 0), now = date(24, 20))

    assertEquals(listOf(4, 2), stats.weeks.map { it.dayCount })
    assertEquals(0.0, stats.weeks[1].averageDistancePerDay, 0.0)
  }

  @Test
  fun streaksCountConsecutiveDaysWithAWalk() {
    // Thu 19, Fri 20 walked, Sat 21 only a car ride, Sun 22 walked.
    assertEquals(1, stats.currentStreak)
    assertEquals(2, stats.longestStreak)
  }

  @Test
  fun weekdaysFollowTheFirstDayOfTheWeek_startHoursAndBucketsCountEveryWalk() {
    assertEquals(listOf(2, 3, 4, 5, 6, 7, 1), stats.weekdays.map { it.weekday })
    assertEquals(4_500.0, stats.weekdays[0].distanceMeters, 0.0)
    assertEquals(6, stats.startHours.sum())
    assertEquals(1, stats.startHours[8])
    assertEquals(6, stats.durationBuckets.sumOf { it.count })
    assertNull(stats.distanceBuckets.last().upperBound)
    assertEquals(1, stats.distanceBuckets.last().count)
  }

  @Test
  fun anOngoingWalk_countsTowardTodaysTotals_butNotTowardWalksAndRecords() {
    val ongoing = Excursion(9, date(22, 19), null, null, null, 800.0, null, null)
    val stats = statistics(week + ongoing)

    assertEquals(9L, stats.ongoing?.id)
    assertEquals(6, stats.walkCount)
    assertEquals(2, stats.days.last().walkCount)
    assertEquals(150 * 60_000L, stats.days.last().durationMillis)
  }

  @Test
  fun withoutARangeStart_theRangeBeginsWithTheFirstWalk() {
    assertEquals(date(16, 0), statistics(from = null).days.first().date)
  }
}
