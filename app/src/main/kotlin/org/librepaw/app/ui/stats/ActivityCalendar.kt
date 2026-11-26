package org.librepaw.app.ui.stats

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.DateFormatSymbols
import java.util.Calendar
import org.librepaw.app.R
import org.librepaw.app.data.pets.ExcursionStatistics
import org.librepaw.app.ui.common.rememberFormatting

/**
 * A calendar heatmap of the range, one square per day, one column per week, darker the more the
 * pet walked that day, the way GitHub shows contributions. With few weeks the squares grow (up to a
 * cap) and the calendar is centered, with many they keep a minimum size and the calendar scrolls,
 * starting at the most recent week. Same as the iOS app's ActivityCalendarView.
 */
@Composable
fun ActivityCalendar(days: List<ExcursionStatistics.Day>) {
  val format = rememberFormatting()
  val calendar = Calendar.getInstance(format.locale)
  val firstDayOfWeek = calendar.firstDayOfWeek
  // Weeks as columns, each with 7 slots in the week's own order, null for slots outside the range.
  val columns = mutableListOf<Array<ExcursionStatistics.Day?>>()
  var current = arrayOfNulls<ExcursionStatistics.Day>(7)
  for (day in days) {
    calendar.timeInMillis = day.date
    val slot = (calendar.get(Calendar.DAY_OF_WEEK) - firstDayOfWeek + 7) % 7
    if (slot == 0 && current.any { it != null }) {
      columns += current
      current = arrayOfNulls(7)
    }
    current[slot] = day
  }
  if (current.any { it != null }) columns += current
  val maximum = days.maxOfOrNull { it.distanceMeters } ?: 0.0
  val empty = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.12f)
  val strong = MaterialTheme.colorScheme.primary
  fun color(day: ExcursionStatistics.Day?): Color =
    when {
      day == null -> Color.Transparent
      day.distanceMeters <= 0 || maximum <= 0 -> empty
      else -> strong.copy(alpha = (0.25 + 0.75 * day.distanceMeters / maximum).toFloat())
    }
  // Every other row, like most calendar heatmaps, so the labels fit.
  val weekdayNames = DateFormatSymbols.getInstance(format.locale).shortWeekdays
  val labels = (0 until 7).map { slot -> if (slot % 2 == 0) weekdayNames[(firstDayOfWeek - 1 + slot) % 7 + 1].take(2) else "" }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      val spacing = 4.dp
      val labelWidth = 18.dp
      val weeks = maxOf(columns.size, 1)
      val fitting = (maxWidth - labelWidth - spacing - spacing * (weeks - 1)) / weeks
      val cell = fitting.coerceIn(16.dp, 28.dp)
      val fits = labelWidth + spacing + cell * weeks + spacing * (weeks - 1) <= maxWidth
      val scrollState = rememberScrollState()
      LaunchedEffect(columns.size) { scrollState.scrollTo(scrollState.maxValue) }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = if (fits) Arrangement.Center else Arrangement.Start) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
          labels.forEach { label ->
            Text(
              label,
              modifier = Modifier.width(labelWidth).size(labelWidth, cell),
              fontSize = 9.sp,
              textAlign = TextAlign.End,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
        Spacer(Modifier.width(spacing))
        Row(
          modifier = if (fits) Modifier else Modifier.horizontalScroll(scrollState),
          horizontalArrangement = Arrangement.spacedBy(spacing),
        ) {
          columns.forEach { column ->
            Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
              column.forEach { day ->
                val description = day?.let { "${format.date(it.date)}: ${format.distance(it.distanceMeters)}" }
                Spacer(
                  Modifier.size(cell)
                    .background(color(day), RoundedCornerShape(3.dp))
                    .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
                )
              }
            }
          }
        }
      }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(stringResource(R.string.stats_less), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      listOf(0.0, 0.25, 0.5, 0.75, 1.0).forEach { level ->
        Spacer(
          Modifier.size(10.dp).background(if (level == 0.0) empty else strong.copy(alpha = (0.25 + 0.75 * level).toFloat()), RoundedCornerShape(2.dp))
        )
      }
      Text(stringResource(R.string.stats_more), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
