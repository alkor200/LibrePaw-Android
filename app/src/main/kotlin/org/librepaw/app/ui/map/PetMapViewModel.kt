package org.librepaw.app.ui.map

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.librepaw.app.data.pets.Coordinate
import org.librepaw.app.data.pets.Pet
import org.librepaw.app.data.pets.PetPosition
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.data.traccar.TraccarError
import org.librepaw.app.ui.common.UiText
import org.librepaw.app.ui.common.toUiText

sealed interface PetMapUiState {
  object Loading : PetMapUiState

  data class Loaded(val pets: List<Pet>) : PetMapUiState

  data class Failed(val message: UiText) : PetMapUiState
}

class PetMapViewModel(private val petRepository: PetRepository) : ViewModel() {
  /** A pet out on an excursion right now, as the map shows it: its route so far as a line, and how far and how long in a card above. */
  data class ActiveWalk(
    val petId: Int,
    val petName: String,
    val startTime: Long,
    /** Oldest first, from the excursion's start up to the latest position. */
    val trail: List<PetPosition>,
  ) {
    /** Along the route, the same way an excursion's own distance is measured (see TraccarPetRepository). */
    val distanceMeters: Double
      get() = trail.zipWithNext().sumOf { (a, b) -> Coordinate(a.latitude, a.longitude).distanceMeters(Coordinate(b.latitude, b.longitude)) }

    fun durationMillis(now: Long = System.currentTimeMillis()): Long = maxOf(0L, now - startTime)
  }

  private val _uiState = MutableStateFlow<PetMapUiState>(PetMapUiState.Loading)
  val uiState: StateFlow<PetMapUiState> = _uiState.asStateFlow()

  /** Every pet currently out on an excursion, with its route so far, ordered like the pets. */
  var activeWalks by mutableStateOf<List<ActiveWalk>>(emptyList())
    private set

  /**
   * Each pet's latest position as of the last [keepActiveWalksCurrent] round, newer than what
   * [uiState] loaded. Kept apart from it so the map can move its pins without rebuilding its style.
   */
  var latestPositions by mutableStateOf<Map<Int, PetPosition>>(emptyMap())
    private set

  init {
    refresh()
  }

  fun refresh() {
    _uiState.value = PetMapUiState.Loading
    viewModelScope.launch {
      _uiState.value =
        try {
          PetMapUiState.Loaded(petRepository.fetchPets().filter { it.lastPosition != null }).also { apply(it.pets) }
        } catch (e: TraccarError) {
          PetMapUiState.Failed(e.toUiText())
        }
    }
  }

  /** Takes updated pets: each one's latest position onto its walk's route, if it's out and the position is new. */
  fun apply(pets: List<Pet>) {
    activeWalks =
      activeWalks.map { walk ->
        val position = pets.firstOrNull { it.id == walk.petId }?.lastPosition
        if (position != null && position.recordedAt > (walk.trail.lastOrNull()?.recordedAt ?: walk.startTime)) {
          walk.copy(trail = walk.trail + position)
        } else {
          walk
        }
      }
  }

  /**
   * Keeps [activeWalks] and [latestPositions] current for as long as it's collected, meant to run
   * only while the map is on screen. Every [ACTIVE_WALKS_REFRESH_MILLIS] it fetches the pets again
   * and asks which are out, reloading each route so the line grows: unlike the iOS app's live feed,
   * nothing else brings new positions here.
   */
  suspend fun keepActiveWalksCurrent() {
    var isFirstRound = true
    while (true) {
      val loaded = (uiState.value as? PetMapUiState.Loaded)?.pets
      if (loaded != null) {
        // The first round goes with what was just loaded, later ones fetch anew. Best-effort, a
        // failed fetch just keeps the positions there are.
        val pets =
          if (isFirstRound) {
            loaded
          } else {
            try {
              petRepository.fetchPets().filter { it.lastPosition != null }
            } catch (e: TraccarError) {
              loaded
            }
          }
        isFirstRound = false
        latestPositions = pets.mapNotNull { pet -> pet.lastPosition?.let { pet.id to it } }.toMap()
        apply(pets)
        refreshActiveWalks(pets)
      }
      // The pets arrive with the first load, until then there's nothing to ask about, look again shortly.
      delay(if (loaded == null) 2_000L else ACTIVE_WALKS_REFRESH_MILLIS)
    }
  }

  /**
   * Asks which of [pets] are out on an excursion right now and loads each one's route so far.
   * Best-effort, a pet whose excursions can't be loaded (no home set, an account not allowed to see
   * them) simply shows no route.
   */
  suspend fun refreshActiveWalks(pets: List<Pet>, now: Long = System.currentTimeMillis()) {
    val walks = mutableListOf<ActiveWalk>()
    for (pet in pets.filter { it.lastPosition != null }) {
      try {
        val excursion = petRepository.fetchExcursions(pet.id, now - ACTIVE_WALKS_LOOKBACK_MILLIS, now).lastOrNull { it.isOngoing } ?: continue
        val trail = petRepository.fetchTrail(pet.id, excursion.startTime, now).sortedBy { it.recordedAt }
        walks += ActiveWalk(pet.id, pet.name, excursion.startTime, trail)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        continue
      }
    }
    activeWalks = walks
  }

  companion object {
    /** How often the map asks again which pets are out and reloads their routes. */
    const val ACTIVE_WALKS_REFRESH_MILLIS = 60_000L

    /** How far back an excursion still going on is looked for. */
    private const val ACTIVE_WALKS_LOOKBACK_MILLIS = 24 * 60 * 60 * 1000L
  }
}
