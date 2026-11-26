package org.librepaw.app.ui.stats

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.Calendar
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.librepaw.app.R
import org.librepaw.app.data.pets.BatteryCalibration
import org.librepaw.app.data.pets.BatteryCurve
import org.librepaw.app.data.pets.Excursion
import org.librepaw.app.data.pets.ExcursionStatistics
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.data.traccar.TraccarError
import org.librepaw.app.ui.common.UiText
import org.librepaw.app.ui.common.toUiText

/** Which days the Statistics screen covers. */
enum class StatsRange(@StringRes val label: Int, private val days: Int?) {
  WEEK(R.string.trail_window_seven_days, 7),
  MONTH(R.string.trail_window_thirty_days, 30),
  QUARTER(R.string.stats_range_ninety_days, 90),
  ALL(R.string.trail_window_all_time_short, null);

  /** The first day included (any moment on it), `null` for "since the first walk". */
  fun firstDay(now: Long = System.currentTimeMillis()): Long? =
    days?.let { Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_MONTH, -(it - 1)) }.timeInMillis }
}

/**
 * Loads everything the Statistics screen needs: every excursion on record (served from the
 * excursions cache) for the walk statistics, and the last two weeks of battery readings for the
 * battery chart. Same as the iOS app's StatsViewModel.
 */
class StatsViewModel(private val petId: Int, private val petRepository: PetRepository) : ViewModel() {
  /** One battery level on the chart, at most one per hour. */
  data class BatteryPoint(val time: Long, val percent: Double)

  var range by mutableStateOf(StatsRange.ALL)
    private set

  var statistics by mutableStateOf<ExcursionStatistics?>(null)
    private set

  var batteryCurve by mutableStateOf(BatteryCurve.GENERIC)
    private set

  var batteryHistory by mutableStateOf<List<BatteryPoint>>(emptyList())
    private set

  /** Whether the levels on the battery chart are estimated from the voltage rather than reported by the tracker. */
  var batteryIsEstimated by mutableStateOf(false)
    private set

  var isLoading by mutableStateOf(true)
    private set

  var errorMessage by mutableStateOf<UiText?>(null)
    private set

  var isRecalculating by mutableStateOf(false)
    private set

  /** Why the last [recalculate] failed. Unlike the loads, recalculating is something the user asked for, so a failure says so. */
  var recalculateErrorMessage by mutableStateOf<UiText?>(null)

  private var excursions: List<Excursion> = emptyList()

  init {
    load()
    viewModelScope.launch { loadBattery() }
  }

  fun selectRange(newRange: StatsRange) {
    range = newRange
    recompute()
  }

  fun load() {
    viewModelScope.launch {
      isLoading = true
      errorMessage = null
      try {
        excursions = petRepository.fetchExcursions(petId, 0L, System.currentTimeMillis())
        recompute()
      } catch (e: TraccarError) {
        errorMessage = e.toUiText()
      } finally {
        isLoading = false
      }
    }
  }

  /**
   * Recomputes the excursions cache and every statistic from scratch, for recovering from bad
   * cached data, e.g. an excursion a since-fixed bug had closed wrong. Clears the excursions cache
   * before the lifetime stats one: the latter is built from fetchExcursions, clearing it first would
   * just re-read the still-bad cached excursions right back in.
   */
  fun recalculate() {
    viewModelScope.launch {
      isRecalculating = true
      try {
        petRepository.resetExcursionsCache(petId)
        petRepository.resetLifetimeStats(petId)
        excursions = petRepository.fetchExcursions(petId, 0L, System.currentTimeMillis())
        recompute()
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        recalculateErrorMessage = e.toUiText()
      } finally {
        isRecalculating = false
      }
    }
  }

  private fun recompute() {
    statistics = ExcursionStatistics(excursions, range.firstDay())
  }

  /** Best-effort, the battery chart simply stays empty without it. */
  private suspend fun loadBattery() {
    val curve = petRepository.batteryCurve(petId)
    batteryCurve = curve
    val now = System.currentTimeMillis()
    val positions =
      try {
        petRepository.fetchTrail(petId, now - BATTERY_HISTORY_DAYS * 86_400_000L, now)
      } catch (e: TraccarError) {
        return
      }
    // A reported percentage as is, a voltage smoothed first (see BatteryCalibration.smoothed), a
    // single report's voltage sags whenever the tracker is busy.
    val voltages =
      positions.mapNotNull { position ->
        if (position.batteryLevelPercent != null) null else position.batteryVoltage?.let { BatteryCalibration.Sample(position.recordedAt, it) }
      }
    val smoothedVolts = BatteryCalibration.smoothed(voltages).associate { it.timeMillis to it.volts }
    val latestPerHour = sortedMapOf<Long, BatteryPoint>()
    var isEstimated = false
    for (position in positions) {
      val reported = position.batteryLevelPercent
      val percent = reported ?: smoothedVolts[position.recordedAt]?.let(curve::percent) ?: continue
      val hour = position.recordedAt - Math.floorMod(position.recordedAt, 3_600_000L)
      latestPerHour[hour] = BatteryPoint(hour, percent)
      isEstimated = reported == null
    }
    batteryHistory = latestPerHour.values.toList()
    batteryIsEstimated = isEstimated
  }

  companion object {
    /**
     * How far back the battery chart reaches. Unlike excursions, raw positions of a range still
     * running aren't cached, so this stays a couple of weeks rather than everything.
     */
    const val BATTERY_HISTORY_DAYS = 14
  }
}
