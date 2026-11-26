package org.librepaw.app.ui.stats

import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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

/** Mirrors the iOS app's StatsViewModelTests. */
@OptIn(ExperimentalCoroutinesApi::class)
class StatsViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun walk(id: Long, daysAgo: Int, minutes: Long, meters: Double): Excursion {
    val start =
      Calendar.getInstance().apply {
        add(Calendar.DAY_OF_MONTH, -daysAgo)
        set(Calendar.HOUR_OF_DAY, 9)
        set(Calendar.MINUTE, 0)
      }.timeInMillis
    return Excursion(id, start, start + minutes * 60_000, null, null, meters, null, null)
  }

  @Test
  fun loadsEveryExcursion_andNarrowsTheStatisticsToTheChosenRange() {
    val repository = FakePetRepository(listOf(walk(1, 40, 30, 2_000.0), walk(2, 3, 45, 3_000.0), walk(3, 1, 20, 1_000.0)))
    val viewModel = StatsViewModel(petId = 1, petRepository = repository)
    dispatcher.scheduler.advanceUntilIdle()

    assertEquals(3, viewModel.statistics?.walkCount)
    assertEquals(0L, repository.lastFetchFrom)

    viewModel.selectRange(StatsRange.WEEK)
    assertEquals(2, viewModel.statistics?.walkCount)
    assertEquals(7, viewModel.statistics?.dayCount)
  }

  @Test
  fun recalculate_resetsBothCachesInOrder_thenReloads() {
    val repository = FakePetRepository(emptyList())
    val viewModel = StatsViewModel(petId = 1, petRepository = repository)
    dispatcher.scheduler.advanceUntilIdle()

    repository.excursions = listOf(walk(1, 1, 30, 1_500.0))
    viewModel.recalculate()
    dispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("excursions", "lifetime"), repository.resets)
    assertEquals(1, viewModel.statistics?.walkCount)
  }

  @Test
  fun aFailedRecalculation_isReportedInsteadOfSwallowed() {
    val repository = FakePetRepository(emptyList())
    val viewModel = StatsViewModel(petId = 1, petRepository = repository)
    dispatcher.scheduler.advanceUntilIdle()

    repository.failWith = TraccarError.Server(500)
    viewModel.recalculate()
    dispatcher.scheduler.advanceUntilIdle()

    assertNotNull(viewModel.recalculateErrorMessage)
    assertTrue(!viewModel.isRecalculating)
  }
}

private class FakePetRepository(var excursions: List<Excursion>) : PetRepository {
  var failWith: TraccarError? = null
  var lastFetchFrom: Long? = null
  val resets = mutableListOf<String>()

  override suspend fun fetchExcursions(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<Excursion> {
    failWith?.let { throw it }
    lastFetchFrom = fromEpochMillis
    return excursions
  }

  override suspend fun resetExcursionsCache(petId: Int) {
    resets += "excursions"
  }

  override suspend fun resetLifetimeStats(petId: Int) {
    resets += "lifetime"
  }

  override suspend fun fetchTrail(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<PetPosition> = emptyList()

  override suspend fun fetchPets(): List<Pet> = throw UnsupportedOperationException("not used by this test")

  override suspend fun fetchPhoto(pet: Pet): ByteArray? = throw UnsupportedOperationException("not used by this test")

  override suspend fun currentUserPermissions(): AccountPermissions = throw UnsupportedOperationException("not used by this test")

  override suspend fun renamePet(petId: Int, name: String) = throw UnsupportedOperationException("not used by this test")

  override suspend fun setPhoto(petId: Int, jpegData: ByteArray) = throw UnsupportedOperationException("not used by this test")

  override suspend fun homeGeofences(petId: Int): List<HomeGeofence> = throw UnsupportedOperationException("not used by this test")

  override suspend fun addHomeGeofence(petId: Int, name: String, center: Coordinate, radiusMeters: Double) =
    throw UnsupportedOperationException("not used by this test")

  override suspend fun updateHomeGeofence(homeId: Int, petId: Int, name: String, center: Coordinate, radiusMeters: Double) =
    throw UnsupportedOperationException("not used by this test")

  override suspend fun deleteHomeGeofence(homeId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun lifetimeExcursionStats(petId: Int): LifetimeStats = throw UnsupportedOperationException("not used by this test")

  override suspend fun sharePet(petId: Int, email: String) = throw UnsupportedOperationException("not used by this test")
}
