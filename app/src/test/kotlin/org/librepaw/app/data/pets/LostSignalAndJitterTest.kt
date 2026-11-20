package org.librepaw.app.data.pets

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.librepaw.app.data.traccar.TraccarEvent
import org.librepaw.app.data.traccar.TraccarPosition

/**
 * Shaped like Phoebe's 2026-11-15/16 trail (see ADR-0030 on the iOS side): the battery died a few
 * minutes into the evening walk, the tracker was only switched on again the next evening, already
 * out on the next walk. Same made-up home location as SplitIntoExcursionsTest, only times and
 * distances are real. Mirrors the iOS app's LostSignalAndJitterTests case for case.
 */
class LostSignalAndJitterTest {
  private val homeCenter = Coordinate(51.3091, 12.4178)
  private val home = HomeGeofence(id = 24, name = "Home", center = homeCenter, radiusMeters = 40.0)
  private val day = 1_794_729_600_000L // 2026-11-15 00:00 UTC

  private fun time(hour: Int, minute: Int, second: Int = 0, nextDay: Boolean = false): Long =
    day + ((if (nextDay) 86_400L else 0L) + hour * 3_600L + minute * 60L + second) * 1000L

  private fun iso(epochMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSXXX", Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.format(Date(epochMillis))

  /** A position [meters] due north of the home's center. */
  private fun position(id: Long, fixTime: Long, meters: Double) =
    TraccarPosition(
      id = id,
      deviceId = 1,
      fixTime = iso(fixTime),
      latitude = homeCenter.latitude + meters / 111_320.0,
      longitude = homeCenter.longitude,
      speed = 0.0,
    )

  private fun event(id: Long, type: String, eventTime: Long) =
    TraccarEvent(id = id, type = type, eventTime = iso(eventTime), deviceId = 1, geofenceId = 24)

  private val walkUntilBatteryDied =
    listOf(
      position(2473, time(21, 6, 46), 74.0),
      position(2474, time(21, 7, 16), 117.0),
      position(2475, time(21, 7, 46), 129.0),
      position(2480, time(21, 10, 50), 252.0),
      position(2488, time(21, 13, 51), 329.0),
    )

  private val nextEveningsWalk =
    listOf(
      position(2492, time(20, 19, 33, nextDay = true), 149.0),
      position(2512, time(20, 30, 6, nextDay = true), 395.0),
      position(2528, time(20, 38, 39, nextDay = true), 579.0),
      position(2544, time(20, 46, 42, nextDay = true), 156.0),
      position(2548, time(20, 49, 13, nextDay = true), 65.0),
      position(2550, time(20, 50, 13, nextDay = true), 31.0),
    )

  private fun split(exit: TraccarEvent, enter: TraccarEvent?, trail: List<TraccarPosition>, trailEnd: Long) =
    TraccarPetRepository.splitIntoExcursions(exit, enter, trail, listOf(home), trailEnd)

  @Test
  fun batteryDiedMidWalk_endsAtTheLastFix_andTheNextWalkAfterTheSilenceIsItsOwn() {
    val exit = event(390, TraccarEvent.EventType.GEOFENCE_EXIT, time(21, 6, 46))
    val enter = event(403, TraccarEvent.EventType.GEOFENCE_ENTER, time(20, 50, 13, nextDay = true))

    val excursions = split(exit, enter, walkUntilBatteryDied + nextEveningsWalk, time(20, 50, 13, nextDay = true))

    assertEquals(2, excursions.size)
    assertEquals(390L, excursions[0].id)
    assertEquals(time(21, 13, 51), excursions[0].endTime)
    assertTrue(excursions[0].endedWithLostSignal)
    assertNull(excursions[0].endHomeId)

    assertEquals(-2492L, excursions[1].id)
    assertEquals(time(20, 19, 33, nextDay = true), excursions[1].startTime)
    assertEquals(time(20, 50, 13, nextDay = true), excursions[1].endTime)
    assertFalse(excursions[1].endedWithLostSignal)
  }

  @Test
  fun openPair_silentForLongerThanTheLostSignalGap_isClosedAtItsLastFix() {
    val exit = event(390, TraccarEvent.EventType.GEOFENCE_EXIT, time(21, 6, 46))

    val excursions = split(exit, null, walkUntilBatteryDied, time(23, 30))

    assertEquals(listOf(390L), excursions.map { it.id })
    assertEquals(time(21, 13, 51), excursions.first().endTime)
    assertTrue(excursions.first().endedWithLostSignal)
  }

  @Test
  fun openPair_shortlyAfterTheTrackerWentSilentAwayFromHome_isStillOngoing() {
    val exit = event(390, TraccarEvent.EventType.GEOFENCE_EXIT, time(21, 6, 46))

    val excursions = split(exit, null, walkUntilBatteryDied, time(21, 45))

    assertEquals(listOf(390L), excursions.map { it.id })
    assertTrue(excursions.first().isOngoing)
  }

  @Test
  fun ordinaryDeadSpotMidWalk_wellUnderTheLostSignalGap_doesNotCutTheWalkInTwo() {
    val exit = event(1, TraccarEvent.EventType.GEOFENCE_EXIT, time(10, 0))
    val enter = event(2, TraccarEvent.EventType.GEOFENCE_ENTER, time(11, 30))
    val trail =
      listOf(
        position(10, time(10, 0), 60.0),
        position(11, time(10, 2), 200.0),
        position(12, time(10, 15), 900.0),
        // 40 minutes without a fix, far from home.
        position(13, time(10, 55), 1_200.0),
        position(14, time(11, 28), 90.0),
        position(15, time(11, 30), 20.0),
      )

    val excursions = split(exit, enter, trail, time(11, 30))

    assertEquals(listOf(1L), excursions.map { it.id })
    assertEquals(time(11, 30), excursions.first().endTime)
    assertFalse(excursions.first().endedWithLostSignal)
  }

  @Test
  fun exitAndEnterAMinuteApart_thatNeverGotClearlyAway_isFenceJitter_notAWalk() {
    val exit = event(404, TraccarEvent.EventType.GEOFENCE_EXIT, time(20, 54, 17))
    val enter = event(405, TraccarEvent.EventType.GEOFENCE_ENTER, time(20, 55, 17))
    val trail = listOf(position(2553, time(20, 54, 17), 50.0), position(2554, time(20, 55, 17), 33.0))

    val excursions = split(exit, enter, trail, time(20, 55, 17))

    assertTrue(excursions.isEmpty())
  }

  @Test
  fun shortOutingThatStaysNearHome_butLastsLongerThanJitter_isKept() {
    val exit = event(1, TraccarEvent.EventType.GEOFENCE_EXIT, time(12, 0))
    val enter = event(2, TraccarEvent.EventType.GEOFENCE_ENTER, time(12, 9))
    val trail =
      listOf(
        position(10, time(12, 0), 50.0),
        position(11, time(12, 3), 110.0),
        position(12, time(12, 6), 120.0),
        position(13, time(12, 9), 30.0),
      )

    val excursions = split(exit, enter, trail, time(12, 9))

    assertEquals(listOf(1L), excursions.map { it.id })
  }
}
