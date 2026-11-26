package org.librepaw.app.ui.petdetail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.librepaw.app.R
import org.librepaw.app.data.pets.AccountPermissions
import org.librepaw.app.data.pets.BatteryCurve
import org.librepaw.app.data.pets.Pet
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.data.traccar.TraccarError
import org.librepaw.app.ui.common.UiText
import org.librepaw.app.ui.common.toUiText

sealed interface PetDetailUiState {
  object Loading : PetDetailUiState

  data class Loaded(val pet: Pet, val permissions: AccountPermissions?) : PetDetailUiState

  data class Failed(val message: UiText) : PetDetailUiState
}

class PetDetailViewModel(private val petId: Int, private val petRepository: PetRepository) : ViewModel() {
  private val _uiState = MutableStateFlow<PetDetailUiState>(PetDetailUiState.Loading)
  val uiState: StateFlow<PetDetailUiState> = _uiState.asStateFlow()

  /** This pet's tracker's own voltage-to-charge curve, for a tracker that reports only its battery voltage (see PetRepository.batteryCurve). */
  var batteryCurve by mutableStateOf(BatteryCurve.GENERIC)
    private set

  init {
    refresh()
    viewModelScope.launch { batteryCurve = petRepository.batteryCurve(petId) }
  }

  fun refresh() {
    _uiState.value = PetDetailUiState.Loading
    viewModelScope.launch {
      _uiState.value =
        try {
          val pet = petRepository.fetchPets().firstOrNull { it.id == petId }
          if (pet == null) {
            PetDetailUiState.Failed(UiText(R.string.pet_not_found))
          } else {
            // Best-effort and fail-closed: if permissions can't be determined, the edit
            // affordance that depends on them simply stays hidden, same as iOS.
            val permissions = try { petRepository.currentUserPermissions() } catch (e: TraccarError) { null }
            PetDetailUiState.Loaded(pet, permissions)
          }
        } catch (e: TraccarError) {
          PetDetailUiState.Failed(e.toUiText())
        }
    }
  }
}

/**
 * Runs [block], falling back to [fallback] on any failure, cancellation excepted so cooperative
 * coroutine cancellation still propagates. For secondary data where surfacing an error isn't
 * worth it, same reasoning as iOS's `try?`.
 */
internal suspend fun <T> bestEffort(fallback: T, block: suspend () -> T): T =
  try {
    block()
  } catch (e: CancellationException) {
    throw e
  } catch (e: Exception) {
    fallback
  }
