package org.librepaw.app.ui.petdetail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.librepaw.app.data.pets.AccountPermissions
import org.librepaw.app.data.pets.BatteryCurve
import org.librepaw.app.data.pets.Coordinate
import org.librepaw.app.data.pets.Excursion
import org.librepaw.app.data.pets.HomeGeofence
import org.librepaw.app.data.pets.LifetimeStats
import org.librepaw.app.data.pets.Pet
import org.librepaw.app.data.pets.PetPosition
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.data.traccar.TraccarError

@OptIn(ExperimentalCoroutinesApi::class)
class PetDetailViewModelTest {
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
  fun uiState_findsMatchingPetById() {
    val pets = listOf(pet(id = 1), pet(id = 2))
    val viewModel = PetDetailViewModel(petId = 2, petRepository = FakePetRepository(Result.success(pets)))
    dispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state is PetDetailUiState.Loaded)
    assertEquals(2, (state as PetDetailUiState.Loaded).pet.id)
  }

  @Test
  fun uiState_whenPetIsMissing_isFailed() {
    val viewModel = PetDetailViewModel(petId = 99, petRepository = FakePetRepository(Result.success(listOf(pet(id = 1)))))
    dispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value is PetDetailUiState.Failed)
  }

  @Test
  fun uiState_onRepositoryFailure_isFailed() {
    val viewModel = PetDetailViewModel(petId = 1, petRepository = FakePetRepository(Result.failure(TraccarError.Server(500))))
    dispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value is PetDetailUiState.Failed)
  }

  @Test
  fun uiState_whenPermissionsFail_loadsPetWithNullPermissions() {
    val viewModel =
      PetDetailViewModel(
        petId = 1,
        petRepository = FakePetRepository(Result.success(listOf(pet(id = 1))), permissionsFail = true),
      )
    dispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state is PetDetailUiState.Loaded)
    assertNull((state as PetDetailUiState.Loaded).permissions)
  }

  @Test
  fun uiState_whenPermissionsSucceed_loadsPetWithThem() {
    val viewModel = PetDetailViewModel(petId = 1, petRepository = FakePetRepository(Result.success(listOf(pet(id = 1)))))
    dispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertTrue(state is PetDetailUiState.Loaded)
    assertTrue((state as PetDetailUiState.Loaded).permissions?.canManageDevice == true)
  }

  @Test
  fun battery_isReadFromTheRecentReportsMedian_notASingleSag() {
    val now = System.currentTimeMillis()
    fun position(minutesAgo: Long, volts: Double) =
      PetPosition(minutesAgo, 1, 0.0, 0.0, now - minutesAgo * 60_000, 0.0, address = null, batteryLevelPercent = null, batteryVoltage = volts)
    // The latest report sagged while the tracker was sending.
    val sagging = pet(id = 1).copy(lastPosition = position(0, 3.4))
    val repository = FakePetRepository(Result.success(listOf(sagging)), trail = listOf(position(120, 3.8), position(60, 3.8)))
    val viewModel = PetDetailViewModel(petId = 1, petRepository = repository)
    dispatcher.scheduler.advanceUntilIdle()

    val battery = viewModel.battery(sagging)!!
    assertTrue(battery.isEstimate)
    assertEquals(BatteryCurve.GENERIC.percent(3.8), battery.percent, 0.0)
  }

  private fun pet(id: Int) =
    Pet(id = id, name = "Pet$id", species = null, status = Pet.Status.ONLINE, lastSeenAt = null, lastPosition = null, photoUrl = null)
}

private class FakePetRepository(
  private val result: Result<List<Pet>>,
  private val permissionsFail: Boolean = false,
  private val trail: List<PetPosition> = emptyList(),
) : PetRepository {
  override suspend fun fetchPets(): List<Pet> = result.getOrThrow()

  override suspend fun fetchPhoto(pet: Pet): ByteArray? = null

  override suspend fun currentUserPermissions(): AccountPermissions {
    if (permissionsFail) throw TraccarError.Server(500)
    return AccountPermissions(isAdministrator = true, canManageHomes = true, canManageDevice = true, canViewExcursions = true)
  }

  override suspend fun renamePet(petId: Int, name: String) = throw UnsupportedOperationException("not used by this test")

  override suspend fun setPhoto(petId: Int, jpegData: ByteArray) = throw UnsupportedOperationException("not used by this test")

  override suspend fun fetchTrail(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<PetPosition> = trail

  override suspend fun homeGeofences(petId: Int): List<HomeGeofence> = emptyList()

  override suspend fun addHomeGeofence(petId: Int, name: String, center: Coordinate, radiusMeters: Double) =
    throw UnsupportedOperationException("not used by this test")

  override suspend fun updateHomeGeofence(homeId: Int, petId: Int, name: String, center: Coordinate, radiusMeters: Double) =
    throw UnsupportedOperationException("not used by this test")

  override suspend fun deleteHomeGeofence(homeId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun fetchExcursions(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<Excursion> = emptyList()

  override suspend fun resetExcursionsCache(petId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun lifetimeExcursionStats(petId: Int): LifetimeStats = throw UnsupportedOperationException("not used by this test")

  override suspend fun resetLifetimeStats(petId: Int) = throw UnsupportedOperationException("not used by this test")

  override suspend fun sharePet(petId: Int, email: String) = throw UnsupportedOperationException("not used by this test")
}
