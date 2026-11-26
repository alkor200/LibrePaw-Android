package org.librepaw.app.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.EventRepeat
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SignalCellularConnectedNoInternet0Bar
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material.icons.filled.ViewWeek
import androidx.compose.material.icons.filled.WbTwilight
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Leaderboard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlin.math.ceil
import org.librepaw.app.R
import org.librepaw.app.data.pets.BatteryCurve
import org.librepaw.app.data.pets.ExcursionStatistics
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.ui.common.Formatting
import org.librepaw.app.ui.common.StatTile
import org.librepaw.app.ui.common.asString
import org.librepaw.app.ui.common.rememberFormatting
import org.librepaw.app.ui.home.BottomBarClearance

/**
 * Everything there is to see about a pet's walks: totals and averages, day-by-day and week-by-week
 * charts, an activity calendar, when and how long the pet usually walks, records, and the battery.
 * Reached from Pet Detail, which keeps only the tracker's live values itself. Same as the iOS app's
 * StatsView.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(
  petId: Int,
  petName: String,
  petRepository: PetRepository,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  viewModel: StatsViewModel = viewModel(key = "stats-$petId") { StatsViewModel(petId, petRepository) },
) {
  var showMenu by remember { mutableStateOf(false) }

  Scaffold(
    modifier = modifier,
    topBar = {
      CenterAlignedTopAppBar(
        title = { Text(stringResource(R.string.stats_title)) },
        navigationIcon = {
          IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
        },
        actions = {
          Box {
            IconButton(onClick = { showMenu = true }) {
              if (viewModel.isRecalculating) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
              } else {
                Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.pet_detail_recalculate))
              }
            }
            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
              DropdownMenuItem(
                text = { Text(stringResource(R.string.pet_detail_recalculate)) },
                leadingIcon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                enabled = !viewModel.isRecalculating,
                onClick = {
                  showMenu = false
                  viewModel.recalculate()
                },
              )
            }
          }
        },
        colors =
          TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
          ),
      )
    },
  ) { innerPadding ->
    Box(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
      val statistics = viewModel.statistics
      val errorMessage = viewModel.errorMessage
      when {
        viewModel.isLoading && statistics == null -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        errorMessage != null ->
          Column(modifier = Modifier.align(Alignment.Center).padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.stats_couldnt_load), style = MaterialTheme.typography.titleMedium)
            Text(
              errorMessage.asString(),
              modifier = Modifier.padding(top = 8.dp),
              textAlign = TextAlign.Center,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = viewModel::load, modifier = Modifier.padding(top = 16.dp)) { Text(stringResource(R.string.action_try_again)) }
          }
        else ->
          Column(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp).padding(bottom = BottomBarClearance),
            verticalArrangement = Arrangement.spacedBy(16.dp),
          ) {
            RangePicker(viewModel.range, viewModel::selectRange)
            if (statistics != null && statistics.days.isNotEmpty() && (statistics.walkCount > 0 || statistics.ongoing != null)) {
              Content(statistics)
            } else {
              Column(modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Outlined.Leaderboard, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                Text(stringResource(R.string.stats_empty_title), modifier = Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleMedium)
                Text(
                  stringResource(R.string.stats_empty_description, petName),
                  modifier = Modifier.padding(top = 4.dp),
                  textAlign = TextAlign.Center,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            if (viewModel.batteryHistory.isNotEmpty()) {
              BatterySection(viewModel.batteryHistory, viewModel.batteryCurve, viewModel.batteryIsEstimated)
            }
          }
      }
    }
  }

  viewModel.recalculateErrorMessage?.let { message ->
    AlertDialog(
      onDismissRequest = { viewModel.recalculateErrorMessage = null },
      confirmButton = { TextButton(onClick = { viewModel.recalculateErrorMessage = null }) { Text(stringResource(R.string.action_ok)) } },
      title = { Text(stringResource(R.string.stats_couldnt_recalculate)) },
      text = { Text(message.asString()) },
    )
  }
}

@Composable
private fun RangePicker(selected: StatsRange, onSelect: (StatsRange) -> Unit) {
  SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
    StatsRange.entries.forEachIndexed { index, range ->
      SegmentedButton(
        selected = selected == range,
        onClick = { onSelect(range) },
        shape = SegmentedButtonDefaults.itemShape(index = index, count = StatsRange.entries.size),
        icon = {},
      ) {
        Text(stringResource(range.label), maxLines = 1)
      }
    }
  }
}

@Composable
private fun Content(statistics: ExcursionStatistics) {
  val format = rememberFormatting()
  OverviewGrid(statistics, format)
  DailyChartSection(
    title = stringResource(R.string.stats_distance_per_day),
    days = statistics.days,
    value = { it.distanceMeters },
    average = statistics.averageDistancePerDay,
    format = format::distance,
  )
  DailyChartSection(
    title = stringResource(R.string.stats_time_away_per_day),
    days = statistics.days,
    value = { it.durationMillis.toDouble() },
    average = statistics.averageDurationPerDayMillis.toDouble(),
    format = { format.duration(it.toLong()) },
  )
  if (statistics.weeks.size > 1) WeeklyTrendSection(statistics.weeks, format)
  StatsSection(stringResource(R.string.stats_activity_calendar), Icons.Outlined.CalendarMonth) { ActivityCalendar(statistics.days) }
  WeekdaySection(statistics.weekdays, format)
  StartHourSection(statistics.startHours)
  if (statistics.walkCount > 0) {
    DistributionSection(statistics, format)
    RecordsSection(statistics, format)
  }
  if (statistics.vehicleTripCount > 0 || statistics.lostSignalCount > 0) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
      if (statistics.vehicleTripCount > 0) Footnote(Icons.Filled.DirectionsCar, stringResource(R.string.stats_vehicle_trips, statistics.vehicleTripCount))
      if (statistics.lostSignalCount > 0) {
        Footnote(Icons.Filled.SignalCellularConnectedNoInternet0Bar, stringResource(R.string.stats_lost_signal_walks, statistics.lostSignalCount))
      }
    }
  }
}

// MARK: - Overview

@Composable
private fun OverviewGrid(statistics: ExcursionStatistics, format: Formatting) {
  val tiles = mutableListOf<Triple<ImageVector, String, String>>()
  tiles += Triple(Icons.Filled.Map, stringResource(R.string.pet_detail_total_distance), format.distance(statistics.totalDistanceMeters))
  tiles += Triple(Icons.Filled.Pets, stringResource(R.string.pet_detail_total_time_away), format.duration(statistics.totalDurationMillis))
  tiles += Triple(Icons.AutoMirrored.Filled.DirectionsWalk, stringResource(R.string.stats_walks), statistics.walkCount.toString())
  tiles += Triple(Icons.Filled.EventRepeat, stringResource(R.string.stats_walks_per_day), format.decimal(statistics.averageWalksPerDay))
  tiles += Triple(Icons.Filled.BarChart, stringResource(R.string.pet_detail_average_distance), format.distance(statistics.averageDistancePerDay))
  tiles += Triple(Icons.Filled.CalendarMonth, stringResource(R.string.pet_detail_average_time_away), format.duration(statistics.averageDurationPerDayMillis))
  val perWalkDistance = statistics.averageDistancePerWalk
  val perWalkDuration = statistics.averageDurationPerWalkMillis
  if (perWalkDistance != null && perWalkDuration != null) {
    tiles += Triple(Icons.Filled.Straighten, stringResource(R.string.stats_average_distance_per_walk), format.distance(perWalkDistance))
    tiles += Triple(Icons.Filled.Timer, stringResource(R.string.stats_average_walk_duration), format.duration(perWalkDuration))
  }
  statistics.averageSpeedKmh?.let {
    tiles += Triple(Icons.Filled.Speed, stringResource(R.string.stats_average_pace), format.speed(it))
    tiles += Triple(Icons.Filled.LocalFireDepartment, stringResource(R.string.stats_current_streak), format.days(statistics.currentStreak))
  }
  Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    tiles.chunked(2).forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        row.forEach { (icon, label, value) -> StatTile(icon, label, value, Modifier.weight(1f)) }
        if (row.size == 1) Box(Modifier.weight(1f))
      }
    }
  }
}

// MARK: - Charts

/** Roughly [count] evenly spaced labels out of [size] slots, `null` for the rest. */
private fun <T> sparseLabels(size: Int, count: Int = 5, label: (Int) -> T): List<T?> {
  val step = maxOf(1, ceil(size / count.toDouble()).toInt())
  return List(size) { if (it % step == 0) label(it) else null }
}

/** Bars per day with a dashed average line. Touching or dragging over the chart shows that day's own value in the header instead of the average. */
@Composable
private fun DailyChartSection(
  title: String,
  days: List<ExcursionStatistics.Day>,
  value: (ExcursionStatistics.Day) -> Double,
  average: Double,
  format: (Double) -> String,
) {
  val formatting = rememberFormatting()
  var selected by remember(days) { mutableStateOf<Int?>(null) }
  val selectedDay = selected?.let(days::getOrNull)
  StatsSection(
    title = title,
    icon = Icons.Filled.BarChart,
    accessory = {
      if (selectedDay != null) {
        Column(horizontalAlignment = Alignment.End) {
          Text(format(value(selectedDay)), style = MaterialTheme.typography.labelLarge)
          Text(formatting.date(selectedDay.date), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      } else {
        Text(stringResource(R.string.stats_average_value, format(average)), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    },
  ) {
    BarChart(
      values = days.map(value),
      xLabels = sparseLabels(days.size) { formatting.shortDate(days[it].date) },
      height = 180.dp,
      average = average,
      selectedIndex = selected,
      onSelect = { selected = it },
    )
  }
}

/**
 * The average distance per day, week by week, rather than each week's total: the range's first
 * and current week usually aren't complete, and their totals would read like a slump that never happened.
 */
@Composable
private fun WeeklyTrendSection(weeks: List<ExcursionStatistics.Week>, format: Formatting) {
  StatsSection(stringResource(R.string.stats_weekly_trend), Icons.Filled.TrendingUp) {
    val positions = weeks.indices.map { it / (weeks.size - 1).toFloat() }
    LineAreaChart(
      values = weeks.map { it.averageDistancePerDay },
      xPositions = positions,
      xLabels = sparseLabels(weeks.size) { positions[it] to format.shortDate(weeks[it].date) }.filterNotNull(),
      height = 180.dp,
      // Only while they don't crowd each other.
      pointLabels = if (weeks.size <= 8) weeks.map { format.distance(it.averageDistancePerDay) } else null,
      showPoints = true,
    )
    ChartCaption(stringResource(R.string.stats_weekly_trend_caption))
  }
}

@Composable
private fun WeekdaySection(weekdays: List<ExcursionStatistics.WeekdayAverage>, format: Formatting) {
  // Any week will do for the names, only the weekday matters.
  val calendar = java.util.Calendar.getInstance(format.locale)
  val names =
    weekdays.map { weekday ->
      calendar.set(java.util.Calendar.DAY_OF_WEEK, weekday.weekday)
      format.shortWeekday(calendar.timeInMillis)
    }
  StatsSection(stringResource(R.string.stats_weekdays), Icons.Filled.ViewWeek) {
    BarChart(
      values = weekdays.map { it.distanceMeters },
      xLabels = names,
      annotations = weekdays.map { format.distance(it.distanceMeters) },
    )
    ChartCaption(stringResource(R.string.stats_weekdays_caption))
  }
}

@Composable
private fun StartHourSection(startHours: List<Int>) {
  StatsSection(stringResource(R.string.stats_time_of_day), Icons.Filled.AccessTime) {
    BarChart(
      values = startHours.map { it.toDouble() },
      xLabels = List(24) { hour -> if (hour % 6 == 0 || hour == 23) "$hour:00" else null },
      height = 150.dp,
    )
    ChartCaption(stringResource(R.string.stats_time_of_day_caption))
  }
}

@Composable
private fun DistributionSection(statistics: ExcursionStatistics, format: Formatting) {
  StatsSection(stringResource(R.string.stats_how_long_how_far), Icons.Filled.HourglassBottom) {
    Text(stringResource(R.string.stats_walks_by_duration), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    BucketChart(statistics.durationBuckets) { format.durationBucket(it.lowerBound, it.upperBound) }
    Text(stringResource(R.string.stats_walks_by_distance), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    BucketChart(statistics.distanceBuckets) { format.distanceBucket(it.lowerBound, it.upperBound) }
  }
}

@Composable
private fun BucketChart(buckets: List<ExcursionStatistics.Bucket>, label: (ExcursionStatistics.Bucket) -> String) {
  BarChart(
    values = buckets.map { it.count.toDouble() },
    xLabels = buckets.map(label),
    height = 130.dp,
    annotations = buckets.map { if (it.count > 0) it.count.toString() else null },
  )
}

// MARK: - Records

@Composable
private fun RecordsSection(statistics: ExcursionStatistics, format: Formatting) {
  StatsSection(stringResource(R.string.stats_records), Icons.Filled.EmojiEvents) {
    Column {
      statistics.farthestWalk?.let { walk ->
        walk.distanceMeters?.let { RecordRow(Icons.Filled.Straighten, stringResource(R.string.stats_farthest_walk), format.distance(it), format.dateTime(walk.startTime)) }
      }
      statistics.longestWalk?.let { walk ->
        walk.durationMillis?.let { RecordRow(Icons.Filled.HourglassBottom, stringResource(R.string.stats_longest_walk), format.duration(it), format.dateTime(walk.startTime)) }
      }
      statistics.fastestWalk?.let { walk ->
        walk.averageSpeedKmh?.let { RecordRow(Icons.Filled.Speed, stringResource(R.string.stats_fastest_walk), format.speed(it), format.dateTime(walk.startTime)) }
      }
      statistics.mostActiveDay?.let { day ->
        RecordRow(Icons.Filled.Star, stringResource(R.string.stats_most_active_day), format.distance(day.distanceMeters), format.date(day.date))
      }
      RecordRow(Icons.Filled.LocalFireDepartment, stringResource(R.string.stats_longest_streak), format.days(statistics.longestStreak), null)
      statistics.earliestStartingWalk?.let { walk ->
        RecordRow(Icons.Filled.WbTwilight, stringResource(R.string.stats_earliest_start), format.time(walk.startTime), format.date(walk.startTime))
      }
      statistics.latestStartingWalk?.let { walk ->
        RecordRow(Icons.Filled.Bedtime, stringResource(R.string.stats_latest_start), format.time(walk.startTime), format.date(walk.startTime))
      }
    }
  }
}

@Composable
private fun RecordRow(icon: ImageVector, title: String, value: String, date: String?) {
  Row(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.width(28.dp))
    Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      date?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
    Text(value, style = MaterialTheme.typography.titleSmall)
  }
}

@Composable
private fun Footnote(icon: ImageVector, text: String) {
  Row(verticalAlignment = Alignment.Top) {
    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
    Text(text, modifier = Modifier.padding(start = 6.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

// MARK: - Battery

@Composable
private fun BatterySection(history: List<StatsViewModel.BatteryPoint>, curve: BatteryCurve, isEstimated: Boolean) {
  val format = rememberFormatting()
  StatsSection(stringResource(R.string.stats_battery), Icons.Filled.BatteryStd) {
    val start = history.first().time
    val span = maxOf(history.last().time - start, 1L).toFloat()
    val positions = history.map { (it.time - start) / span }
    // A label at each local midnight would crowd, about four along the axis.
    val labels = (0..3).map { index -> index / 3f to format.shortDate(start + (span * index / 3f).toLong()) }
    LineAreaChart(
      values = history.map { it.percent },
      xPositions = positions,
      xLabels = labels,
      maximum = 100.0,
      threshold = 20.0,
      thresholdColor = MaterialTheme.colorScheme.error,
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      curve.averageRuntimeMillis?.let { Footnote(Icons.Filled.Bolt, stringResource(R.string.stats_full_charge_lasts, format.duration(it))) }
      if (isEstimated) {
        ChartCaption(
          if (curve.cycleCount > 0) {
            pluralStringResource(R.plurals.stats_battery_learned, curve.cycleCount, curve.cycleCount)
          } else {
            stringResource(R.string.stats_battery_generic)
          }
        )
      }
    }
  }
}
