package org.librepaw.app.ui.excursions

import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.librepaw.app.data.pets.AccountPermissions
import org.librepaw.app.data.pets.Coordinate
import org.librepaw.app.data.pets.Excursion
import org.librepaw.app.data.pets.HomeGeofence
import org.librepaw.app.data.pets.LifetimeStats
import org.librepaw.app.data.pets.Pet
import org.librepaw.app.data.pets.PetPosition
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.data.traccar.TraccarError

/** Mirrors the iOS app's ExcursionsCalendarTests case for case, plus loading. */
@OptIn(ExperimentalCoroutinesApi::class)
class ExcursionsCalendarTest {
  private val dispatcher = StandardTestDispatcher()
  private val berlin = TimeZone.getTimeZone("Europe/Berlin")

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun date(day: Int, hour: Int = 0, minute: Int = 0, month: Int = Calendar.NOVEMBER): Long =
    Calendar.getInstance(berlin).apply { clear(); set(2026, month, day, hour, minute) }.timeInMillis

  private fun walk(id: Long, start: Long, minutes: Long, meters: Double) =
    Excursion(id, start, start + minutes * 60_000, null, null, meters, null, null)

  private fun makeViewModel(excursions: List<Excursion> = emptyList(), repository: FakePetRepository = FakePetRepository(Result.success(excursions))) =
    ExcursionsViewModel(1, repository, now = date(26, 12), timeZone = berlin, firstDayOfWeek = Calendar.MONDAY).also {
      dispatcher.scheduler.advanceUntilIdle()
    }

  @Test
  fun stepsByMonthWeekOrDay_dependingOnTheMode() {
    val viewModel = makeViewModel()

    viewModel.step(1)
    assertEquals(date(26, month = Calendar.DECEMBER), viewModel.anchor)
    viewModel.mode = ExcursionCalendarMode.WEEK
    viewModel.step(-1)
    assertEquals(date(19, month = Calendar.DECEMBER), viewModel.anchor)
    viewModel.mode = ExcursionCalendarMode.DAY
    viewModel.step(-1)
    assertEquals(date(18, month = Calendar.DECEMBER), viewModel.anchor)
  }

  @Test
  fun theMonthGrid_startsOnTheFirstWeekday_andPadsBothEnds() {
    val grid = makeViewModel().monthGrid

    // November 2026 starts on a Sunday: six empty slots first in a Monday-first week.
    assertTrue(grid.first().take(6).all { it == null })
    assertEquals(date(1), grid.first()[6])
    assertTrue(grid.all { it.size == 7 })
    assertEquals(30, grid.flatten().filterNotNull().size)
  }

  @Test
  fun aWalkPastMidnight_showsOnBothDaysClippedToEach_butCountsOnTheDayItStarted() {
    val late = walk(1, date(20, 23, 30), 60, 2_000.0)
    val viewModel = makeViewModel(listOf(late))

    assertEquals(listOf(1L), viewModel.excursionsOn(date(20)).map { it.id })
    assertEquals(listOf(1L), viewModel.excursionsOn(date(21)).map { it.id })
    val firstDay = assertNotNull(viewModel.dayFractions(late, date(20)))
    assertEquals(23.5 / 24, firstDay.start, 0.0001)
    assertEquals(1.0, firstDay.endInclusive, 0.0)
    val secondDay = assertNotNull(viewModel.dayFractions(late, date(21)))
    assertEquals(0.0, secondDay.start, 0.0)
    assertEquals(0.5 / 24, secondDay.endInclusive, 0.0001)

    assertEquals(1, viewModel.totalsOn(date(20)).walkCount)
    assertEquals(0, viewModel.totalsOn(date(21)).walkCount)
  }

  @Test
  fun totalsLeaveCarRidesOut_weekTotalsCoverTheShownWeekOnly() {
    val viewModel =
      makeViewModel(
        listOf(
          walk(1, date(23, 8), 30, 1_500.0),
          walk(2, date(24, 9), 30, 20_000.0), // 40 km/h
          walk(3, date(16, 8), 30, 1_000.0), // the week before
        )
      )
    viewModel.mode = ExcursionCalendarMode.WEEK

    val totals = viewModel.shownTotals(now = date(26, 12))
    assertEquals(1, totals.walkCount)
    assertEquals(1_500.0, totals.distanceMeters, 0.0)
    assertEquals(date(23), viewModel.shownDays.first())
    assertEquals(7, viewModel.shownDays.size)
  }

  @Test
  fun aTappedDay_opensAsItsOwnDayScreen_withTheExcursionsAlreadyLoaded() {
    val repository = FakePetRepository(Result.success(listOf(walk(1, date(3, 8), 30, 1_500.0))))
    val viewModel = makeViewModel(repository = repository)
    val opened = viewModel.openedDay(date(3, 15))

    val day = ExcursionsViewModel(1, repository, opened, now = date(26, 12), timeZone = berlin, firstDayOfWeek = Calendar.MONDAY)
    dispatcher.scheduler.advanceUntilIdle()

    assertTrue(day.isOpenedDay)
    assertEquals(ExcursionCalendarMode.DAY, day.mode)
    assertEquals(date(3), day.anchor)
    assertFalse(day.isLoading)
    assertEquals(listOf(1L), day.excursionsOn(date(3)).map { it.id })
    assertEquals(1, repository.fetchCount)
    assertEquals(ExcursionCalendarMode.MONTH, viewModel.mode)
  }

  @Test
  fun loadsEveryExcursionOldestFirst_andAFailureIsShown() {
    val viewModel = makeViewModel(listOf(walk(2, date(20, 8), 30, 1_000.0), walk(1, date(10, 8), 30, 1_000.0)))
    assertEquals(listOf(1L, 2L), viewModel.excursions.map { it.id })

    val failing = makeViewModel(repository = FakePetRepository(Result.failure(TraccarError.Server(500))))
    assertNotNull(failing.errorMessage)
    assertFalse(failing.isLoading)
  }

  private fun <T> assertNotNull(value: T?): T {
    org.junit.Assert.assertNotNull(value)
    return value!!
  }
}

private class FakePetRepository(private val excursions: Result<List<Excursion>>) : PetRepository {
  var fetchCount = 0
    private set

  override suspend fun fetchExcursions(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<Excursion> {
    fetchCount++
    return excursions.getOrThrow()
  }

  override suspend fun homeGeofences(petId: Int): List<HomeGeofence> = emptyList()

  override suspend fun fetchPets(): List<Pet> = throw UnsupportedOperationException("not used by this test")

  override suspend fun fetchPhoto(pet: Pet): ByteArray? = throw UnsupportedOperationException("not used by this test")

  override suspend fun currentUserPermissions(): AccountPermissions = throw UnsupportedOperationException("not used by this test")

  override suspend fun renamePet(petId: Int, name: String) = throw UnsupportedOperationException("not used by this test")

  override suspend fun setPhoto(petId: Int, jpegData: ByteArray) = throw UnsupportedOperationException("not used by this test")

  override suspend fun fetchTrail(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<PetPosition> =
    throw UnsupportedOperationException("not used by this test")

  override suspend fun addHomeGeofence(petId: Int, name: String, center: Coordinate, radiusMeters: Double) =
    throw UnsupportedOperationException("not used by this test")

  override suspend fun updateHomeGeofence(homeId: Int, petId: Int, name: String, center: Coordinate, radiusMeters: Double) =
    throw UnsupportedOperationException("not used by this test")

  override suspend fun deleteHomeGeofence(homeId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun resetExcursionsCache(petId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun lifetimeExcursionStats(petId: Int): LifetimeStats = throw UnsupportedOperationException("not used by this test")

  override suspend fun resetLifetimeStats(petId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun sharePet(petId: Int, email: String) = throw UnsupportedOperationException("not used by this test")
}
