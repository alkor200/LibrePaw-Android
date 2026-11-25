package org.librepaw.app.ui.trail

import androidx.annotation.StringRes
import org.librepaw.app.R

/**
 * How far back [TrailScreen] looks for excursions to show, user-adjustable, default every excursion
 * ever ([ALL_TIME]), or any range of whole days the user picks ([CUSTOM], see
 * [TrailViewModel.customRange]). The default used to be 24 hours, from before routes were cached,
 * when a long window still took a while to load.
 *
 * [segmentLabel] is shorter than [label] where it has to be: with five segments plus the custom
 * range button, "24 Hours" got cut off.
 */
enum class TrailWindow(@StringRes val label: Int, @StringRes val segmentLabel: Int, val millis: Long?) {
  ALL_TIME(R.string.trail_window_all_time, R.string.trail_window_all_time_short, null),
  ONE_DAY(R.string.trail_window_one_day, R.string.trail_window_one_day_short, 86_400_000L),
  THREE_DAYS(R.string.trail_window_three_days, R.string.trail_window_three_days, 3 * 86_400_000L),
  SEVEN_DAYS(R.string.trail_window_seven_days, R.string.trail_window_seven_days, 7 * 86_400_000L),
  THIRTY_DAYS(R.string.trail_window_thirty_days, R.string.trail_window_thirty_days, 30 * 86_400_000L),
  CUSTOM(R.string.trail_custom_range, R.string.trail_custom_range, null);

  companion object {
    /** The ones offered as segments, [CUSTOM] has its own button. */
    val presets = listOf(ALL_TIME, ONE_DAY, THREE_DAYS, SEVEN_DAYS, THIRTY_DAYS)
  }
}

/**
 * The first and last day of a custom Trail range, both included. Each is any moment on that day in
 * epoch millis, only its local calendar day counts.
 */
data class DayRange(val firstDay: Long, val lastDay: Long)
