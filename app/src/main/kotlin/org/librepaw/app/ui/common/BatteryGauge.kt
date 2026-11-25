package org.librepaw.app.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

/**
 * A battery drawn like the one in a phone's status bar: an outline with a terminal nub, filled up
 * to the level, and the percentage itself, "%" included, inside it. Red below 20 %, the same threshold the pet
 * list's badge uses. An estimated level gets a "≈" in front of the number, inside the battery too,
 * which is a little wider for it. Same as the iOS app's BatteryGauge.
 *
 * Purely visual, the caller describes it for accessibility.
 */
@Composable
fun BatteryGauge(percent: Double, modifier: Modifier = Modifier, isEstimate: Boolean = false, height: Dp = 16.dp) {
  val level = (percent / 100).coerceIn(0.0, 1.0).toFloat()
  val isLow = percent < 20
  val width = height * (if (isEstimate) 3.0f else 2.6f)
  val outline = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
  val fill = (if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant).copy(alpha = 0.45f)

  Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(height * 0.1f)) {
    Box(
      modifier = Modifier.size(width, height).border(1.dp, outline, RoundedCornerShape(height * 0.3f)),
      contentAlignment = Alignment.CenterStart,
    ) {
      Box(
        modifier =
          Modifier.padding(2.dp)
            .fillMaxHeight()
            .width(maxOf(height * 0.3f, (width - 4.dp) * level))
            .background(fill, RoundedCornerShape(height * 0.2f))
      )
      Text(
        (if (isEstimate) "≈" else "") + percent.roundToInt() + "%",
        modifier = Modifier.width(width),
        textAlign = TextAlign.Center,
        color = if (isLow) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        // Fixed to the gauge's own size rather than the user's font scale, it has to fit inside.
        fontSize = (height.value * 0.72f).sp / LocalDensity.current.fontScale,
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum", lineHeight = (height.value).sp),
        maxLines = 1,
      )
    }
    Box(modifier = Modifier.size(height * 0.12f, height * 0.4f).background(outline, RoundedCornerShape(1.dp)))
  }
}
