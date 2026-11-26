package org.librepaw.app.ui.excursions

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.librepaw.app.R
import org.librepaw.app.data.pets.Excursion
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.data.traccar.TraccarError
import org.librepaw.app.ui.common.UiText
import org.librepaw.app.ui.common.toUiText

/** How the excursions calendar is zoomed. */
enum class ExcursionCalendarMode(@StringRes val label: Int, val calendarField: Int) {
  MONTH(R.string.excursions_month, Calendar.MONTH),
  WEEK(R.string.excursions_week, Calendar.WEEK_OF_YEAR),
  DAY(R.string.excursions_day, Calendar.DAY_OF_MONTH),
}

/**
 * A day tapped in the month or week, opened as a screen of its own (so back returns to where it was
 * opened from), starting with what the calendar had already loaded rather than loading again.
 */
@Serializable
data class OpenedDay(val day: Long, val excursions: List<Excursion>, val homeNamesById: Map<Int, String>)

/**
 * The excursions as a calendar rather than a list: a month grid, a week of day rows with each
 * excursion on a 24-hour bar, and a single day's timeline. Every excursion on record is loaded at
 * once (served from the excursions cache), so moving between months, weeks and days never waits on
 * the server. Same as the iOS app's ExcursionsViewModel.
 */
class ExcursionsViewModel(
  private val petId: Int,
  private val petRepository: PetRepository,
  /** Non-null for a day opened from the month or week: day view only, nothing to load. */
  openedDay: OpenedDay? = null,
  now: Long = System.currentTimeMillis(),
  private val timeZone: TimeZone = TimeZone.getDefault(),
  private val firstDayOfWeek: Int = Calendar.getInstance().firstDayOfWeek,
) : ViewModel() {
  data class DayTotals(val walkCount: Int, val distanceMeters: Double, val durationMillis: Long)

  val isOpenedDay = openedDay != null

  var mode by mutableStateOf(if (openedDay != null) ExcursionCalendarMode.DAY else ExcursionCalendarMode.MONTH)

  /** The day the calendar is centered on: the shown month or week is the one containing it, the day view shows it. */
  var anchor by mutableLongStateOf(startOfDay(openedDay?.day ?: now))
    private set

  /** Oldest first. */
  var excursions by mutableStateOf(openedDay?.excursions.orEmpty())
    private set

  /** So each excursion can show e.g. "Home → Cabin" when it started and ended at different homes. */
  var homeNamesById by mutableStateOf(openedDay?.homeNamesById.orEmpty())
    private set

  var isLoading by mutableStateOf(openedDay == null)
    private set

  var isRefreshing by mutableStateOf(false)
    private set

  var errorMessage by mutableStateOf<UiText?>(null)
    private set

  init {
    if (openedDay == null) load()
  }

  fun load() {
    viewModelScope.launch {
      isLoading = true
      performLoad()
      isLoading = false
    }
  }

  /** Reloads without swapping the calendar for a spinner, for pull to refresh. */
  fun refresh() {
    viewModelScope.launch {
      isRefreshing = true
      performLoad()
      isRefreshing = false
    }
  }

  private suspend fun performLoad() {
    errorMessage = null
    try {
      coroutineScope {
        val fetched = async { petRepository.fetchExcursions(petId, 0L, System.currentTimeMillis()) }
        val homes = async { petRepository.homeGeofences(petId) }
        excursions = fetched.await().sortedBy { it.startTime }
        homeNamesById = homes.await().associate { it.id to it.name }
      }
    } catch (e: TraccarError) {
      errorMessage = e.toUiText()
    }
  }

  /** What a tapped day's own screen starts with: the excursions touching it and the home names. */
  fun openedDay(day: Long): OpenedDay = OpenedDay(startOfDay(day), excursionsOn(day), homeNamesById)

  fun homeName(homeId: Int?): String? = homeId?.let(homeNamesById::get)

  // MARK: - Navigating

  /** One month, week or day back (`-1`) or forward (`1`), by [mode]. */
  fun step(direction: Int) {
    anchor = calendar(anchor).apply { add(mode.calendarField, direction) }.timeInMillis
  }

  fun goToToday(now: Long = System.currentTimeMillis()) {
    anchor = startOfDay(now)
  }

  /** The month, week or day currently shown, start inclusive, end exclusive. */
  val shownInterval: LongRange
    get() = interval(mode, anchor)

  fun isShowingToday(now: Long = System.currentTimeMillis()): Boolean = now in shownInterval

  // MARK: - Days

  /** Every day of the shown month or week, start of day each. */
  val shownDays: List<Long>
    get() = days(shownInterval)

  /** The month grid: whole weeks covering the shown month, `null` for the slots before its first and after its last day. */
  val monthGrid: List<List<Long?>>
    get() {
      val monthDays = days(interval(ExcursionCalendarMode.MONTH, anchor))
      val first = monthDays.firstOrNull() ?: return emptyList()
      val leading = (calendar(first).get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7
      val slots = MutableList<Long?>(leading) { null } + monthDays
      val padded = slots + List((7 - slots.size % 7) % 7) { null }
      return padded.chunked(7)
    }

  /** Excursions overlapping [day] at all, one that runs past midnight appears on both days. Oldest first. */
  fun excursionsOn(day: Long, now: Long = System.currentTimeMillis()): List<Excursion> {
    val interval = interval(ExcursionCalendarMode.DAY, day)
    return excursions.filter { it.startTime <= interval.last && (it.endTime ?: now) > interval.first }
  }

  /**
   * Totals for excursions that *started* on [day], the same attribution the Statistics screen uses,
   * so a day's numbers match there. Likely vehicle trips aren't counted, same as everywhere else.
   */
  fun totalsOn(day: Long, now: Long = System.currentTimeMillis()): DayTotals {
    val interval = interval(ExcursionCalendarMode.DAY, day)
    return totals(excursions.filter { it.startTime in interval }, now)
  }

  /** Totals for excursions that started within the shown month, week or day. */
  fun shownTotals(now: Long = System.currentTimeMillis()): DayTotals {
    val interval = shownInterval
    return totals(excursions.filter { it.startTime in interval }, now)
  }

  private fun totals(excursions: List<Excursion>, now: Long): DayTotals {
    val walks = excursions.filterNot { it.isLikelyVehicleTrip }
    return DayTotals(walks.size, walks.sumOf { it.distanceMeters ?: 0.0 }, walks.sumOf { it.durationMillis ?: (now - it.startTime) })
  }

  /** The longest distance on any day of the shown month, for scaling the month grid's day colors. */
  val maximumDailyDistanceInShownMonth: Double
    get() = days(interval(ExcursionCalendarMode.MONTH, anchor)).maxOfOrNull { totalsOn(it).distanceMeters } ?: 0.0

  /** The hour the first excursion on [day] starts in (0 for one that began the day before), `null` without any. */
  fun firstExcursionHour(day: Long): Int? {
    val first = excursionsOn(day).firstOrNull() ?: return null
    if (first.startTime < startOfDay(day)) return 0
    return calendar(first.startTime).get(Calendar.HOUR_OF_DAY)
  }

  /**
   * Where [excursion] sits within [day], as fractions of the day from 0 to 1, clipped to the day for
   * one that started the day before or ends the next, and running up to [now] while still ongoing.
   */
  fun dayFractions(excursion: Excursion, day: Long, now: Long = System.currentTimeMillis()): ClosedFloatingPointRange<Double>? {
    val interval = interval(ExcursionCalendarMode.DAY, day)
    val dayEnd = interval.last + 1
    val start = maxOf(excursion.startTime, interval.first)
    val end = minOf(excursion.endTime ?: now, dayEnd)
    if (end <= start) return null
    val length = (dayEnd - interval.first).toDouble()
    return (start - interval.first) / length..(end - interval.first) / length
  }

  fun isToday(day: Long, now: Long = System.currentTimeMillis()): Boolean = startOfDay(day) == startOfDay(now)

  // MARK: - Calendar arithmetic

  private fun calendar(epochMillis: Long): Calendar =
    Calendar.getInstance(timeZone).apply {
      firstDayOfWeek = this@ExcursionsViewModel.firstDayOfWeek
      timeInMillis = epochMillis
    }

  private fun startOfDay(epochMillis: Long): Long =
    calendar(epochMillis).run {
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
      timeInMillis
    }

  /** The month, week or day containing [epochMillis], start inclusive, end exclusive. */
  private fun interval(mode: ExcursionCalendarMode, epochMillis: Long): LongRange {
    val start = calendar(startOfDay(epochMillis))
    when (mode) {
      ExcursionCalendarMode.MONTH -> start.set(Calendar.DAY_OF_MONTH, 1)
      ExcursionCalendarMode.WEEK -> start.add(Calendar.DAY_OF_MONTH, -((start.get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7))
      ExcursionCalendarMode.DAY -> Unit
    }
    val end = (start.clone() as Calendar).apply { add(mode.calendarField, 1) }
    return start.timeInMillis until end.timeInMillis
  }

  private fun days(interval: LongRange): List<Long> {
    val days = mutableListOf<Long>()
    val day = calendar(interval.first)
    while (day.timeInMillis <= interval.last) {
      days += day.timeInMillis
      day.add(Calendar.DAY_OF_MONTH, 1)
    }
    return days
  }
}
