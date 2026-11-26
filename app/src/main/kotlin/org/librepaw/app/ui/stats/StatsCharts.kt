package org.librepaw.app.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The Statistics screen's charts, drawn directly rather than with a chart library: a handful of
 * bar and line charts doesn't justify a dependency. Values are plotted as plain numbers, every label
 * comes in already formatted (see Formatting), so they match the rest of the app and its language.
 */

/** A titled card every chart and list on the Statistics screen sits in. */
@Composable
fun StatsSection(
  title: String,
  icon: ImageVector,
  modifier: Modifier = Modifier,
  accessory: @Composable () -> Unit = {},
  content: @Composable () -> Unit,
) {
  Surface(modifier = modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant) {
    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
        Text(title, modifier = Modifier.weight(1f).padding(start = 8.dp), style = MaterialTheme.typography.titleSmall)
        accessory()
      }
      content()
    }
  }
}

/** A chart's caption underneath it. */
@Composable
fun ChartCaption(text: String) {
  Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private val axisLabelStyle = TextStyle(fontSize = 10.sp)
private val annotationStyle = TextStyle(fontSize = 9.sp)

/**
 * Vertical bars, one per value.
 *
 * @param xLabels a label under every bar, `null` for none under it (to keep them from crowding).
 * @param annotations a small label on top of each bar, `null` for none.
 * @param average drawn as a dashed line across, if given.
 * @param selectedIndex the bar highlighted, the others drawn faint; `null` for all equal.
 * @param onSelect touching or dragging sideways over the chart selects the bar under the finger,
 *   releasing clears it; `null` makes the chart static.
 */
@Composable
fun BarChart(
  values: List<Double>,
  xLabels: List<String?>,
  modifier: Modifier = Modifier,
  height: Dp = 170.dp,
  annotations: List<String?>? = null,
  average: Double? = null,
  selectedIndex: Int? = null,
  onSelect: ((Int?) -> Unit)? = null,
) {
  val measurer = rememberTextMeasurer()
  val bar = MaterialTheme.colorScheme.primary
  val faint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
  val secondary = MaterialTheme.colorScheme.onSurfaceVariant
  val maximum = maxOf(values.maxOrNull() ?: 0.0, average ?: 0.0).takeIf { it > 0 } ?: 1.0
  // A press or a sideways drag selects, a vertical swipe stays with the screen's scrolling: a
  // handler taking every movement made the page impossible to scroll from on top of a chart.
  val gestures =
    if (onSelect != null && values.isNotEmpty()) {
      Modifier.pointerInput(values.size) {
        fun indexAt(x: Float) = (x / size.width * values.size).toInt().coerceIn(0, values.size - 1)
        detectTapGestures(
          onPress = { offset ->
            onSelect(indexAt(offset.x))
            tryAwaitRelease()
            onSelect(null)
          }
        )
      }
        .pointerInput(values.size) {
          fun indexAt(x: Float) = (x / size.width * values.size).toInt().coerceIn(0, values.size - 1)
          detectHorizontalDragGestures(
            onDragStart = { onSelect(indexAt(it.x)) },
            onDragEnd = { onSelect(null) },
            onDragCancel = { onSelect(null) },
          ) { change, _ ->
            onSelect(indexAt(change.position.x))
            change.consume()
          }
        }
    } else {
      Modifier
    }

  Canvas(modifier = modifier.fillMaxWidth().height(height).then(gestures)) {
    val labelHeight = 16.dp.toPx()
    val topPadding = if (annotations != null) 14.dp.toPx() else 4.dp.toPx()
    val plotHeight = size.height - labelHeight - topPadding
    val slot = size.width / maxOf(values.size, 1)
    val barWidth = (slot * 0.7f).coerceAtMost(28.dp.toPx())
    values.forEachIndexed { index, value ->
      val barHeight = (value / maximum * plotHeight).toFloat()
      val left = index * slot + (slot - barWidth) / 2
      val color = if (selectedIndex == null || selectedIndex == index) bar else faint
      if (barHeight > 0) {
        drawRoundRect(color, Offset(left, topPadding + plotHeight - barHeight), Size(barWidth, barHeight), CornerRadius(minOf(3.dp.toPx(), barWidth / 2)))
      }
      annotations?.getOrNull(index)?.let { text ->
        drawCentered(measurer, text, annotationStyle.copy(color = secondary), index * slot + slot / 2, topPadding + plotHeight - barHeight - 12.dp.toPx())
      }
      xLabels.getOrNull(index)?.let { text ->
        drawCentered(measurer, text, axisLabelStyle.copy(color = secondary), index * slot + slot / 2, size.height - labelHeight + 3.dp.toPx())
      }
    }
    drawLine(secondary.copy(alpha = 0.3f), Offset(0f, topPadding + plotHeight), Offset(size.width, topPadding + plotHeight), 1.dp.toPx())
    if (average != null && average > 0) {
      val y = topPadding + plotHeight - (average / maximum * plotHeight).toFloat()
      drawLine(secondary, Offset(0f, y), Offset(size.width, y), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
    }
  }
}

/**
 * A line over a soft area, with optional points and a label on each, e.g. a weekly trend or the
 * battery level over time.
 *
 * @param xPositions where along the x axis each value sits, 0 to 1.
 * @param maximum the top of the y axis, the largest value when `null`.
 * @param threshold drawn as a dashed line in [thresholdColor], e.g. a low battery level.
 * @param xLabels labels along the x axis, each at its position from 0 to 1.
 */
@Composable
fun LineAreaChart(
  values: List<Double>,
  xPositions: List<Float>,
  xLabels: List<Pair<Float, String>>,
  modifier: Modifier = Modifier,
  height: Dp = 170.dp,
  maximum: Double? = null,
  pointLabels: List<String>? = null,
  showPoints: Boolean = false,
  threshold: Double? = null,
  thresholdColor: Color = Color.Red,
) {
  val measurer = rememberTextMeasurer()
  val line = MaterialTheme.colorScheme.primary
  val area = MaterialTheme.colorScheme.primaryContainer
  val secondary = MaterialTheme.colorScheme.onSurfaceVariant
  val top = (maximum ?: values.maxOrNull() ?: 0.0).takeIf { it > 0 } ?: 1.0

  Canvas(modifier = modifier.fillMaxWidth().height(height)) {
    val labelHeight = 16.dp.toPx()
    val topPadding = if (pointLabels != null) 16.dp.toPx() else 4.dp.toPx()
    // Room at both ends so the first and last point (and their labels) aren't cut off.
    val inset = if (showPoints) 20.dp.toPx() else 0f
    val plotWidth = size.width - 2 * inset
    val plotHeight = size.height - labelHeight - topPadding
    fun x(position: Float) = inset + position * plotWidth
    fun y(value: Double) = topPadding + plotHeight - (value / top * plotHeight).toFloat().coerceIn(0f, plotHeight)

    drawLine(secondary.copy(alpha = 0.3f), Offset(0f, topPadding + plotHeight), Offset(size.width, topPadding + plotHeight), 1.dp.toPx())
    if (values.isNotEmpty()) {
      val points = values.indices.map { Offset(x(xPositions[it]), y(values[it])) }
      val linePath = Path().apply {
        moveTo(points[0].x, points[0].y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
      }
      val areaPath = Path().apply {
        addPath(linePath)
        lineTo(points.last().x, topPadding + plotHeight)
        lineTo(points.first().x, topPadding + plotHeight)
        close()
      }
      drawPath(areaPath, Brush.verticalGradient(listOf(area.copy(alpha = 0.6f), area.copy(alpha = 0.05f)), startY = topPadding, endY = topPadding + plotHeight))
      drawPath(linePath, line, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()))
      if (showPoints) points.forEach { drawCircle(line, 3.5.dp.toPx(), it) }
      pointLabels?.forEachIndexed { index, text ->
        drawCentered(measurer, text, annotationStyle.copy(color = secondary), points[index].x, points[index].y - 15.dp.toPx())
      }
    }
    if (threshold != null) {
      val thresholdY = y(threshold)
      drawLine(thresholdColor.copy(alpha = 0.5f), Offset(0f, thresholdY), Offset(size.width, thresholdY), 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
    }
    xLabels.forEach { (position, text) ->
      drawCentered(measurer, text, axisLabelStyle.copy(color = secondary), x(position), size.height - labelHeight + 3.dp.toPx(), clampToWidth = true)
    }
  }
}

/** [text] centered horizontally on [centerX], its top at [top], kept inside the canvas when [clampToWidth]. */
private fun DrawScope.drawCentered(measurer: TextMeasurer, text: String, style: TextStyle, centerX: Float, top: Float, clampToWidth: Boolean = true) {
  val layout = measurer.measure(text, style)
  var left = centerX - layout.size.width / 2f
  if (clampToWidth) left = left.coerceIn(0f, maxOf(0f, size.width - layout.size.width))
  drawText(layout, topLeft = Offset(left, top))
}
