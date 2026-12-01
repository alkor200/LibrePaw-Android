package org.librepaw.app.ui.map

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.librepaw.app.data.pets.Excursion
import org.librepaw.app.data.pets.Pet
import org.librepaw.app.data.pets.PetPosition
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.data.traccar.TraccarError

@OptIn(ExperimentalCoroutinesApi::class)
class PetMapViewModelTest {
  private val dispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun uiState_filtersOutPetsWithoutAPosition() {
    val withPosition = pet(id = 1, hasPosition = true)
    val withoutPosition = pet(id = 2, hasPosition = false)
    val viewModel = PetMapViewModel(FakePetRepository(Result.success(listOf(withPosition, withoutPosition))))
    dispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state is PetMapUiState.Loaded)
    assertEquals(listOf(1), (state as PetMapUiState.Loaded).pets.map { it.id })
  }

  @Test
  fun uiState_onFailure_isFailed() {
    val viewModel = PetMapViewModel(FakePetRepository(Result.failure(TraccarError.Server(500))))
    dispatcher.scheduler.advanceUntilIdle()
    assertTrue(viewModel.uiState.value is PetMapUiState.Failed)
  }

  // MARK: - Active walks, mirroring the iOS app's PetMapViewModelTests

  private val now = 1_795_000_000_000L

  private fun position(id: Long, petId: Int, minutesAgo: Long, latitude: Double) =
    PetPosition(id, petId, latitude, 13.4, now - minutesAgo * 60_000, 4.0, address = null, batteryLevelPercent = null)

  private fun pet(id: Int, name: String, at: PetPosition) =
    Pet(id = id, name = name, species = "dog", status = Pet.Status.ONLINE, lastSeenAt = at.recordedAt, lastPosition = at, photoUrl = null)

  private fun excursion(id: Long, minutesAgo: Long, endedMinutesAgo: Long? = null) =
    Excursion(id, now - minutesAgo * 60_000, endedMinutesAgo?.let { now - it * 60_000 }, null, null, null, null, null)

  private fun walksViewModel(repository: FakePetRepository) =
    PetMapViewModel(repository).also { dispatcher.scheduler.advanceUntilIdle() }

  @Test
  fun onlyPetsOutOnAnExcursionRightNowGetAWalk_eachWithItsOwnRoute() = runTest {
    // 0.001° of latitude is about 111 m.
    val repository =
      FakePetRepository(
        Result.success(emptyList()),
        excursionsByPetId = mapOf(1 to listOf(excursion(1, 30)), 2 to listOf(excursion(2, 120, endedMinutesAgo = 90))),
        trail = listOf(position(10, 1, 30, 52.000), position(11, 1, 10, 52.001)),
      )
    val viewModel = walksViewModel(repository)
    val pets = listOf(pet(1, "Buddy", position(11, 1, 10, 52.001)), pet(2, "Whiskers", position(20, 2, 5, 52.1)))

    viewModel.refreshActiveWalks(pets, now)

    val walk = viewModel.activeWalks.single()
    assertEquals("Buddy", walk.petName)
    assertEquals(111.0, walk.distanceMeters, 2.0)
    assertEquals(30 * 60_000L, walk.durationMillis(now))
  }

  @Test
  fun severalPetsOutAtOnce_eachGetTheirWalk() = runTest {
    val repository = FakePetRepository(Result.success(emptyList()), excursionsByPetId = mapOf(1 to listOf(excursion(1, 30)), 2 to listOf(excursion(2, 15))))
    val viewModel = walksViewModel(repository)

    viewModel.refreshActiveWalks(listOf(pet(1, "Buddy", position(11, 1, 1, 52.0)), pet(2, "Whiskers", position(21, 2, 1, 52.1))), now)

    assertEquals(listOf("Buddy", "Whiskers"), viewModel.activeWalks.map { it.petName })
  }

  @Test
  fun aNewerPositionExtendsTheRoute_anOldOrRepeatedOneDoesNot() = runTest {
    val repository =
      FakePetRepository(
        Result.success(emptyList()),
        excursionsByPetId = mapOf(1 to listOf(excursion(1, 30))),
        trail = listOf(position(10, 1, 30, 52.000), position(11, 1, 10, 52.001)),
      )
    val viewModel = walksViewModel(repository)
    viewModel.refreshActiveWalks(listOf(pet(1, "Buddy", position(11, 1, 10, 52.001))), now)

    viewModel.apply(listOf(pet(1, "Buddy", position(12, 1, 1, 52.002))))
    viewModel.apply(listOf(pet(1, "Buddy", position(12, 1, 1, 52.002))))

    val walk = viewModel.activeWalks.single()
    assertEquals(listOf(10L, 11L, 12L), walk.trail.map { it.id })
    assertEquals(222.0, walk.distanceMeters, 3.0)
  }

  @Test
  fun aWalkThatHasEnded_disappearsWithTheNextRefresh() = runTest {
    val repository = FakePetRepository(Result.success(emptyList()), excursionsByPetId = mapOf(1 to listOf(excursion(1, 30))))
    val viewModel = walksViewModel(repository)
    val pets = listOf(pet(1, "Buddy", position(11, 1, 1, 52.0)))
    viewModel.refreshActiveWalks(pets, now)
    assertEquals(1, viewModel.activeWalks.size)

    repository.excursionsByPetId = mapOf(1 to listOf(excursion(1, 30, endedMinutesAgo = 1)))
    viewModel.refreshActiveWalks(pets, now)

    assertTrue(viewModel.activeWalks.isEmpty())
  }

  @Test
  fun aPetWhoseExcursionsCannotBeLoaded_simplyShowsNoRoute() = runTest {
    val repository = FakePetRepository(Result.success(emptyList()), excursionsByPetId = emptyMap())
    val viewModel = walksViewModel(repository)

    viewModel.refreshActiveWalks(listOf(pet(1, "Buddy", position(11, 1, 1, 52.0))), now)

    assertTrue(viewModel.activeWalks.isEmpty())
  }

  private fun pet(id: Int, hasPosition: Boolean) =
    Pet(
      id = id,
      name = "Pet$id",
      species = null,
      status = Pet.Status.ONLINE,
      lastSeenAt = null,
      lastPosition =
        if (hasPosition) {
          PetPosition(id = id.toLong(), petId = id, latitude = 0.0, longitude = 0.0, recordedAt = 0L, speedKilometersPerHour = 0.0, address = null, batteryLevelPercent = null)
        } else {
          null
        },
      photoUrl = null,
    )
}

private class FakePetRepository(
  private val result: Result<List<Pet>>,
  /** A pet missing here fails to load its excursions, like one without a home set. */
  var excursionsByPetId: Map<Int, List<Excursion>> = emptyMap(),
  private val trail: List<PetPosition> = emptyList(),
) : PetRepository {
  override suspend fun fetchPets(): List<Pet> = result.getOrThrow()

  override suspend fun fetchPhoto(pet: Pet): ByteArray? = null

  override suspend fun currentUserPermissions() = throw UnsupportedOperationException("not used by this test")

  override suspend fun renamePet(petId: Int, name: String) = throw UnsupportedOperationException("not used by this test")

  override suspend fun setPhoto(petId: Int, jpegData: ByteArray) = throw UnsupportedOperationException("not used by this test")

  override suspend fun fetchTrail(petId: Int, fromEpochMillis: Long, toEpochMillis: Long) = trail

  override suspend fun homeGeofences(petId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun addHomeGeofence(petId: Int, name: String, center: org.librepaw.app.data.pets.Coordinate, radiusMeters: Double) =
    throw UnsupportedOperationException("not used by this test")

  override suspend fun updateHomeGeofence(
    homeId: Int,
    petId: Int,
    name: String,
    center: org.librepaw.app.data.pets.Coordinate,
    radiusMeters: Double,
  ) = throw UnsupportedOperationException("not used by this test")

  override suspend fun deleteHomeGeofence(homeId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun fetchExcursions(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<Excursion> =
    excursionsByPetId[petId] ?: throw TraccarError.Server(404)

  override suspend fun resetExcursionsCache(petId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun lifetimeExcursionStats(petId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun resetLifetimeStats(petId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun sharePet(petId: Int, email: String) = throw UnsupportedOperationException("not used by this test")
}
