package org.librepaw.app.ui.excursions

import android.icu.text.DateIntervalFormat
import android.icu.util.DateInterval
import android.icu.util.ULocale
import android.text.format.DateFormat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.GpsOff
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.librepaw.app.R
import org.librepaw.app.data.pets.Excursion
import org.librepaw.app.data.pets.PetRepository
import org.librepaw.app.ui.common.Formatting
import org.librepaw.app.ui.common.asString
import org.librepaw.app.ui.common.rememberFormatting
import org.librepaw.app.ui.home.BottomBarClearance

/**
 * A pet's excursions as a calendar: a month grid, a week of 24-hour bars, and a single day's
 * timeline, switchable at the top, with a summary of what's shown and arrows to move back and
 * forth. Tapping a day in the month or week opens that day as a screen of its own ([openedDay] set,
 * day only), tapping an excursion in a day opens its detail. Same as the iOS app's ExcursionsView.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExcursionsScreen(
  petId: Int,
  petName: String,
  petRepository: PetRepository,
  onBack: () -> Unit,
  onExcursionClick: (Excursion) -> Unit,
  onDayClick: (OpenedDay) -> Unit,
  modifier: Modifier = Modifier,
  openedDay: OpenedDay? = null,
  viewModel: ExcursionsViewModel =
    viewModel(key = "excursions-$petId-${openedDay?.day}") { ExcursionsViewModel(petId, petRepository, openedDay) },
) {
  Scaffold(
    modifier = modifier,
    topBar = {
      CenterAlignedTopAppBar(
        title = { Text(stringResource(R.string.excursions_title)) },
        navigationIcon = {
          IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
        },
        actions = {
          TextButton(onClick = { viewModel.goToToday() }, enabled = !viewModel.isShowingToday()) { Text(stringResource(R.string.excursions_today)) }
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
      val errorMessage = viewModel.errorMessage
      when {
        viewModel.isLoading && viewModel.excursions.isEmpty() -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        errorMessage != null ->
          Message(stringResource(R.string.excursions_couldnt_load), errorMessage.asString()) {
            Button(onClick = viewModel::load, modifier = Modifier.padding(top = 24.dp)) { Text(stringResource(R.string.action_try_again)) }
          }
        viewModel.excursions.isEmpty() && !viewModel.isOpenedDay ->
          Message(stringResource(R.string.excursions_empty_title), stringResource(R.string.excursions_empty_description, petName))
        else -> Calendar(viewModel, petName, onExcursionClick, onDayClick)
      }
    }
  }
}

@Composable
private fun Message(title: String, text: String, action: @Composable () -> Unit = {}) {
  Column(modifier = Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
    Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
    Text(
      text,
      modifier = Modifier.padding(top = 8.dp),
      style = MaterialTheme.typography.bodyMedium,
      textAlign = TextAlign.Center,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    action()
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Calendar(viewModel: ExcursionsViewModel, petName: String, onExcursionClick: (Excursion) -> Unit, onDayClick: (OpenedDay) -> Unit) {
  val scrollState = rememberScrollState()
  // Where the day timeline starts within the scrolling column, for scrolling to an hour.
  var timelineTop by remember { mutableFloatStateOf(0f) }

  PullToRefreshBox(isRefreshing = viewModel.isRefreshing, onRefresh = viewModel::refresh, modifier = Modifier.fillMaxSize()) {
    Column(
      modifier = Modifier.fillMaxSize().verticalScroll(scrollState).padding(16.dp).padding(bottom = BottomBarClearance),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      if (!viewModel.isOpenedDay) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
          ExcursionCalendarMode.entries.forEachIndexed { index, mode ->
            SegmentedButton(
              selected = viewModel.mode == mode,
              onClick = { viewModel.mode = mode },
              shape = SegmentedButtonDefaults.itemShape(index = index, count = ExcursionCalendarMode.entries.size),
              icon = {},
            ) {
              Text(stringResource(mode.label))
            }
          }
        }
      }
      PeriodHeader(viewModel)
      Summary(if (viewModel.mode == ExcursionCalendarMode.DAY) viewModel.totalsOn(viewModel.anchor) else viewModel.shownTotals())
      when (viewModel.mode) {
        ExcursionCalendarMode.MONTH -> MonthGrid(viewModel) { onDayClick(viewModel.openedDay(it)) }
        ExcursionCalendarMode.WEEK -> WeekRows(viewModel) { onDayClick(viewModel.openedDay(it)) }
        ExcursionCalendarMode.DAY ->
          DayTimeline(
            viewModel,
            petName,
            onExcursionClick,
            modifier = Modifier.onGloballyPositioned { timelineTop = it.positionInParent().y },
          )
      }
    }
  }

  // A day mostly has its excursions in a few hours, jump to the first one rather than starting at midnight.
  val hourHeightPx = with(LocalDensity.current) { HOUR_HEIGHT.toPx() }
  LaunchedEffect(viewModel.mode, viewModel.anchor, timelineTop) {
    if (viewModel.mode != ExcursionCalendarMode.DAY || timelineTop == 0f) return@LaunchedEffect
    val hour = viewModel.firstExcursionHour(viewModel.anchor) ?: return@LaunchedEffect
    scrollState.animateScrollTo((timelineTop + hourHeightPx * maxOf(0, hour - 1)).toInt())
  }
}

@Composable
private fun PeriodHeader(viewModel: ExcursionsViewModel) {
  val format = rememberFormatting()
  val interval = viewModel.shownInterval
  val title =
    when (viewModel.mode) {
      ExcursionCalendarMode.MONTH -> pattern(format.locale, "MMMMy", interval.first)
      // "23.–29. Nov. 2026", the system's own compact range format.
      ExcursionCalendarMode.WEEK ->
        DateIntervalFormat.getInstance("yMMMd", ULocale.forLocale(format.locale)).format(DateInterval(interval.first, interval.last))
      ExcursionCalendarMode.DAY -> pattern(format.locale, "EEEEdMMMMy", interval.first)
    }
  Row(verticalAlignment = Alignment.CenterVertically) {
    IconButton(onClick = { viewModel.step(-1) }) {
      Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = stringResource(R.string.excursions_previous), tint = MaterialTheme.colorScheme.primary)
    }
    Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    IconButton(onClick = { viewModel.step(1) }) {
      Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = stringResource(R.string.excursions_next), tint = MaterialTheme.colorScheme.primary)
    }
  }
}

private fun pattern(locale: Locale, skeleton: String, epochMillis: Long): String =
  SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Date(epochMillis))

@Composable
private fun Summary(totals: ExcursionsViewModel.DayTotals) {
  val format = rememberFormatting()
  Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
    Row(modifier = Modifier.fillMaxWidth().height(64.dp).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
      SummaryItem(totals.walkCount.toString(), stringResource(R.string.stats_walks))
      VerticalDivider(color = MaterialTheme.colorScheme.outline)
      SummaryItem(format.distance(totals.distanceMeters), stringResource(R.string.excursion_distance))
      VerticalDivider(color = MaterialTheme.colorScheme.outline)
      SummaryItem(format.duration(totals.durationMillis), stringResource(R.string.excursions_time_away))
    }
  }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.SummaryItem(value: String, title: String) {
  Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
    Text(value, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
  }
}

// MARK: - Month

private val MONTH_CELL_HEIGHT = 58.dp

/** The shown month as a grid of days, each with its distance and a dot per excursion, tinted darker the farther the pet walked that day. */
@Composable
private fun MonthGrid(viewModel: ExcursionsViewModel, onDayClick: (Long) -> Unit) {
  val format = rememberFormatting()
  val maximum = viewModel.maximumDailyDistanceInShownMonth
  val grid = viewModel.monthGrid
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
      // Any week of the grid gives the weekday names in its order.
      grid.first { row -> row.all { it != null } }.forEach { day ->
        Text(
          pattern(format.locale, "EEEEE", day!!),
          modifier = Modifier.weight(1f),
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
      }
    }
    grid.forEach { row ->
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        row.forEach { day ->
          if (day == null) {
            Spacer(Modifier.weight(1f).height(MONTH_CELL_HEIGHT))
          } else {
            MonthDayCell(
              day = day,
              totals = viewModel.totalsOn(day),
              maximum = maximum,
              isToday = viewModel.isToday(day),
              isFuture = day > System.currentTimeMillis(),
              format = format,
              modifier = Modifier.weight(1f).clickable { onDayClick(day) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun MonthDayCell(
  day: Long,
  totals: ExcursionsViewModel.DayTotals,
  maximum: Double,
  isToday: Boolean,
  isFuture: Boolean,
  format: Formatting,
  modifier: Modifier,
) {
  val level = if (maximum > 0) totals.distanceMeters / maximum else 0.0
  val onStrong = level > 0.6
  val primary = MaterialTheme.colorScheme.primary
  val shape = RoundedCornerShape(10.dp)
  val description = "${format.date(day)}: ${totals.walkCount} · ${format.distance(totals.distanceMeters)}"
  Column(
    modifier =
      modifier
        .height(MONTH_CELL_HEIGHT)
        .background(if (totals.walkCount > 0) primary.copy(alpha = (0.15 + 0.8 * level).toFloat()) else MaterialTheme.colorScheme.surfaceVariant, shape)
        .border(2.dp, if (isToday) primary else Color.Transparent, shape)
        .clearAndSetSemantics { contentDescription = description },
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
  ) {
    Text(
      pattern(format.locale, "d", day),
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal),
      color =
        when {
          isFuture -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
          onStrong -> Color.White
          else -> MaterialTheme.colorScheme.onSurface
        },
    )
    if (totals.walkCount > 0) {
      Text(
        format.decimal(totals.distanceMeters / 1_000),
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        color = if (onStrong) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 2.dp)) {
        repeat(minOf(totals.walkCount, 4)) { Spacer(Modifier.size(4.dp).background(if (onStrong) Color.White else primary, CircleShape)) }
      }
    }
  }
}

// MARK: - Week

/** One row per day of the shown week: the date, a 24-hour bar with each excursion as a block where it happened, and that day's totals. */
@Composable
private fun WeekRows(viewModel: ExcursionsViewModel, onDayClick: (Long) -> Unit) {
  val format = rememberFormatting()
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    viewModel.shownDays.forEach { day ->
      val totals = viewModel.totalsOn(day)
      Surface(shape = MaterialTheme.shapes.small, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.clickable { onDayClick(day) }) {
        Row(modifier = Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          Column(modifier = Modifier.width(44.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(pattern(format.locale, "EEE", day), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
              pattern(format.locale, "d", day),
              style = MaterialTheme.typography.titleMedium,
              color = if (viewModel.isToday(day)) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            )
          }
          DayBar(viewModel.excursionsOn(day), { viewModel.dayFractions(it, day) }, Modifier.weight(1f).height(28.dp))
          Column(modifier = Modifier.width(66.dp), horizontalAlignment = Alignment.End) {
            if (totals.walkCount > 0) {
              Text(format.distance(totals.distanceMeters), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
              Text(format.duration(totals.durationMillis), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
              Text("–", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
          }
        }
      }
    }
    // The row's padding plus the date column and spacing on the left, the totals column on the right.
    HourScale(Modifier.padding(start = 60.dp, end = 82.dp))
  }
}

/** A day as a horizontal bar, each excursion a block spanning when it happened. */
@Composable
private fun DayBar(excursions: List<Excursion>, fractions: (Excursion) -> ClosedFloatingPointRange<Double>?, modifier: Modifier) {
  val track = MaterialTheme.colorScheme.onSurfaceVariant
  BoxWithConstraints(modifier = modifier.background(track.copy(alpha = 0.1f), RoundedCornerShape(4.dp))) {
    // Quarter-day ticks, so a block's time of day can be read.
    listOf(0.25f, 0.5f, 0.75f).forEach { tick ->
      Spacer(Modifier.offset(x = maxWidth * tick).width(1.dp).fillMaxHeight().background(track.copy(alpha = 0.2f)))
    }
    val color = ExcursionStyle.colors()
    excursions.forEach { excursion ->
      val range = fractions(excursion) ?: return@forEach
      Spacer(
        Modifier.offset(x = maxWidth * range.start.toFloat())
          .width(maxOf(3.dp, maxWidth * (range.endInclusive - range.start).toFloat()))
          .fillMaxHeight()
          .background(color(excursion), RoundedCornerShape(3.dp))
      )
    }
  }
}

/** "0  6  12  18  24" under the week's day bars. */
@Composable
private fun HourScale(modifier: Modifier) {
  BoxWithConstraints(modifier = modifier.fillMaxWidth().height(16.dp)) {
    listOf(0, 6, 12, 18, 24).forEach { hour ->
      Text(
        hour.toString(),
        modifier = Modifier.offset(x = maxWidth * (hour / 24f) - 6.dp).width(12.dp),
        fontSize = 9.sp,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

// MARK: - Day

private val HOUR_HEIGHT = 54.dp
private val HOUR_LABEL_WIDTH = 44.dp

/** The shown day as a 24-hour timeline, each excursion a block from its start to its end, like a day in a calendar app. */
@Composable
private fun DayTimeline(viewModel: ExcursionsViewModel, petName: String, onExcursionClick: (Excursion) -> Unit, modifier: Modifier = Modifier) {
  val day = viewModel.anchor
  val excursions = viewModel.excursionsOn(day)
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (excursions.isEmpty()) {
      Text(
        stringResource(R.string.excursions_none_this_day, petName),
        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Box(modifier = Modifier.fillMaxWidth().height(HOUR_HEIGHT * 24)) {
      Column {
        repeat(24) { hour ->
          Row(modifier = Modifier.height(HOUR_HEIGHT), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              String.format(Locale.ROOT, "%02d:00", hour),
              modifier = Modifier.width(HOUR_LABEL_WIDTH).offset(y = (-7).dp),
              style = MaterialTheme.typography.labelSmall,
              textAlign = TextAlign.End,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.weight(1f).height(1.dp).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f)))
          }
        }
      }
      excursions.forEach { excursion ->
        val range = viewModel.dayFractions(excursion, day) ?: return@forEach
        val height = maxOf(30.dp, HOUR_HEIGHT * 24 * (range.endInclusive - range.start).toFloat())
        ExcursionBlock(
          excursion,
          routeText(excursion, viewModel::homeName),
          // Under about 50 minutes there's no room for a second line.
          compact = height < 44.dp,
          modifier =
            Modifier.padding(start = HOUR_LABEL_WIDTH + 6.dp)
              .offset(y = HOUR_HEIGHT * 24 * range.start.toFloat())
              .height(height)
              .fillMaxWidth()
              .clickable { onExcursionClick(excursion) },
        )
      }
      if (viewModel.isToday(day)) NowLine()
    }
  }
}

@Composable
private fun NowLine() {
  val calendar = java.util.Calendar.getInstance()
  val fraction = (calendar.get(java.util.Calendar.HOUR_OF_DAY) * 60 + calendar.get(java.util.Calendar.MINUTE)) / (24f * 60)
  Row(modifier = Modifier.padding(start = HOUR_LABEL_WIDTH + 2.dp).offset(y = HOUR_HEIGHT * 24 * fraction - 4.dp), verticalAlignment = Alignment.CenterVertically) {
    Spacer(Modifier.size(8.dp).background(Color.Red, CircleShape))
    Spacer(Modifier.weight(1f).height(1.5.dp).background(Color.Red))
  }
}

/** One excursion on the day timeline: its times, distance and duration, marked when it's still going on, lost the tracker's signal, or was probably a car or train ride. */
@Composable
private fun ExcursionBlock(excursion: Excursion, routeText: String?, compact: Boolean, modifier: Modifier) {
  val format = rememberFormatting()
  val color = ExcursionStyle.colors()(excursion)
  val badge = ExcursionStyle.badge(excursion)
  val endTime = excursion.endTime
  Row(modifier = modifier.background(color.copy(alpha = 0.15f), RoundedCornerShape(8.dp)).padding(horizontal = 6.dp, vertical = 4.dp)) {
    Spacer(Modifier.width(4.dp).fillMaxHeight().background(color, RoundedCornerShape(2.dp)))
    Column(modifier = Modifier.weight(1f).padding(start = 8.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
          if (endTime == null) format.time(excursion.startTime)
          else stringResource(R.string.excursions_time_range, format.time(excursion.startTime), format.time(endTime)),
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        )
        if (badge != null) {
          val badgeColor = if (excursion.isOngoing) color else MaterialTheme.colorScheme.onSurfaceVariant
          Icon(badge.first, contentDescription = null, tint = badgeColor, modifier = Modifier.size(12.dp))
          Text(stringResource(badge.second), style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = badgeColor)
        }
        if (compact) Details(excursion, routeText, format)
      }
      if (!compact) Details(excursion, routeText, format)
    }
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(16.dp))
  }
}

@Composable
private fun Details(excursion: Excursion, routeText: String?, format: Formatting) {
  Text(
    listOfNotNull(excursion.distanceMeters?.let(format::distance), excursion.durationMillis?.let(format::duration), routeText).joinToString("   "),
    style = MaterialTheme.typography.labelSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = 1,
    overflow = TextOverflow.Ellipsis,
  )
}

/** How an excursion is colored and labeled on the calendar, the same meanings the old list's labels had. */
private object ExcursionStyle {
  private val ONGOING = Color(0xFFFF9500)

  @Composable
  fun colors(): (Excursion) -> Color {
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    return { excursion ->
      when {
        excursion.isOngoing -> ONGOING
        excursion.isLikelyVehicleTrip -> secondary
        else -> primary
      }
    }
  }

  fun badge(excursion: Excursion): Pair<ImageVector, Int>? =
    when {
      excursion.isOngoing -> Icons.Filled.Pets to R.string.excursions_away_now
      excursion.endedWithLostSignal -> Icons.Filled.GpsOff to R.string.excursions_signal_lost
      excursion.isLikelyVehicleTrip -> Icons.Filled.DirectionsCar to R.string.excursions_car_ride
      else -> null
    }
}

/** `"Home → Cabin"` when both ends resolve to a known home *and* they differ, an ordinary round trip to the same home says nothing new here. */
private fun routeText(excursion: Excursion, homeName: (Int?) -> String?): String? {
  val start = homeName(excursion.startHomeId) ?: return null
  val end = homeName(excursion.endHomeId) ?: return null
  return if (start == end) null else "$start → $end"
}
