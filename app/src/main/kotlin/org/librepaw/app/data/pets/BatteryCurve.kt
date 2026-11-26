package org.librepaw.app.data.pets

import kotlin.math.ceil
import kotlin.math.floor
import kotlinx.serialization.Serializable

/** A battery level to show, see [PetPosition.battery]. */
data class BatteryReading(
  /** 0 to 100. */
  val percent: Double,
  /** `true` when derived from the voltage rather than reported by the tracker, shown as approximate. */
  val isEstimate: Boolean,
)

/**
 * Maps a single-cell lithium battery's voltage to its remaining charge, for trackers that report
 * only the voltage (the Mictrack MT710 over Traccar's `tlt2h` protocol reports `battery` in volts,
 * no percentage).
 *
 * Such a battery's voltage isn't linear in its charge, it sits around 3.7 to 3.8 V for most of the
 * time and only drops steeply near the end, by how much depending on the device and its load. So
 * each tracker gets its own curve, learned from its own voltage history by [BatteryCalibration], and
 * only falls back to [GENERIC] until it has recorded a full discharge.
 */
@Serializable
data class BatteryCurve(
  /** Ascending by voltage, percentages never decreasing. */
  val points: List<Point>,
  /** How many full discharges this curve was learned from, 0 for [GENERIC]. */
  val cycleCount: Int,
  /** How long a full charge lasted on average across those discharges, `null` for [GENERIC]. */
  val averageRuntimeMillis: Long? = null,
) {
  @Serializable data class Point(val volts: Double, val percent: Double)

  /** Interpolated linearly between points, clamped to 0 and 100. */
  fun percent(volts: Double): Double {
    val first = points.firstOrNull() ?: return 0.0
    val last = points.last()
    if (volts <= first.volts) return first.percent
    if (volts >= last.volts) return last.percent
    for ((lower, upper) in points.zipWithNext()) {
      if (volts > upper.volts || upper.volts <= lower.volts) continue
      val fraction = (volts - lower.volts) / (upper.volts - lower.volts)
      return (lower.percent + fraction * (upper.percent - lower.percent)).coerceIn(0.0, 100.0)
    }
    return last.percent
  }

  companion object {
    /** A typical single-cell Li-ion discharge, for a tracker without a full discharge on record yet. */
    val GENERIC =
      BatteryCurve(
        listOf(
          Point(3.30, 0.0),
          Point(3.50, 5.0),
          Point(3.60, 15.0),
          Point(3.70, 30.0),
          Point(3.80, 50.0),
          Point(3.90, 65.0),
          Point(4.00, 80.0),
          Point(4.10, 90.0),
          Point(4.20, 100.0),
        ),
        cycleCount = 0,
      )
  }
}

/**
 * Learns a tracker's [BatteryCurve] from its own voltage history.
 *
 * Splits the history into discharges at every charge (the voltage jumping up by more than
 * [CHARGE_JUMP] between two reports) and keeps only full ones: starting at least [FULL_VOLTAGE] and
 * running down to [EMPTY_VOLTAGE] or below, i.e. until the tracker switched itself off. For each,
 * every voltage on a fixed grid is mapped to the share of that discharge's runtime still left once
 * the voltage first fell to it, the running minimum, since the voltage recovers a little whenever
 * the tracker idles. Several discharges are averaged, the lowest voltages reached become 0 % and the
 * starting voltages 100 %.
 *
 * Measured on time rather than energy, so the result reads as "how much of a charge's runtime is
 * left", which is what a pet owner wants to know. Same algorithm and thresholds as the iOS app.
 */
object BatteryCalibration {
  data class Sample(val timeMillis: Long, val volts: Double)

  private const val CHARGE_JUMP = 0.3
  private const val FULL_VOLTAGE = 4.0
  private const val EMPTY_VOLTAGE = 3.35

  /** Shorter discharges are noise, not a real charge running out. */
  private const val MINIMUM_RUNTIME_MILLIS = 6 * 60 * 60 * 1000L
  private const val GRID_STEP = 0.05

  /** `null` without a single full discharge in [samples]. */
  fun curve(samples: List<Sample>): BatteryCurve? {
    val discharges = mutableListOf<List<Sample>>()
    var current = mutableListOf<Sample>()
    for (sample in samples.sortedBy { it.timeMillis }) {
      val previous = current.lastOrNull()
      if (previous != null && sample.volts - previous.volts > CHARGE_JUMP) {
        discharges += current
        current = mutableListOf()
      }
      current += sample
    }
    discharges += current

    val fractionsByGridIndex = sortedMapOf<Int, MutableList<Double>>()
    val fullVoltages = mutableListOf<Double>()
    val emptyVoltages = mutableListOf<Double>()
    val runtimes = mutableListOf<Long>()
    for (discharge in discharges) {
      val start = discharge.firstOrNull() ?: continue
      val end = discharge.minByOrNull { it.volts } ?: continue
      if (start.volts < FULL_VOLTAGE || end.volts > EMPTY_VOLTAGE) continue
      val runtime = end.timeMillis - start.timeMillis
      if (runtime < MINIMUM_RUNTIME_MILLIS) continue
      fullVoltages += start.volts
      runtimes += runtime
      emptyVoltages += end.volts

      var runningMin = Double.POSITIVE_INFINITY
      val firstTimeAtOrBelow = mutableMapOf<Int, Long>()
      for (sample in discharge) {
        if (sample.timeMillis > end.timeMillis) break
        runningMin = minOf(runningMin, sample.volts)
        for (index in gridIndices(runningMin, start.volts)) firstTimeAtOrBelow.putIfAbsent(index, sample.timeMillis)
      }
      for ((index, time) in firstTimeAtOrBelow) {
        fractionsByGridIndex.getOrPut(index) { mutableListOf() } += (end.timeMillis - time).toDouble() / runtime
      }
    }
    if (emptyVoltages.isEmpty()) return null

    val empty = emptyVoltages.average()
    val full = fullVoltages.average()
    val points = mutableListOf(BatteryCurve.Point(empty, 0.0))
    for ((index, fractions) in fractionsByGridIndex) {
      val volts = index * GRID_STEP
      if (volts <= empty || volts >= full) continue
      // Never below a lower voltage's percentage, averaging several discharges could otherwise make
      // the curve dip.
      points += BatteryCurve.Point(volts, maxOf(100 * fractions.average(), points.last().percent))
    }
    points += BatteryCurve.Point(full, 100.0)
    return BatteryCurve(points, cycleCount = emptyVoltages.size, averageRuntimeMillis = runtimes.sum() / runtimes.size)
  }

  /** Grid voltages (as multiples of [GRID_STEP]) a running minimum of [volts] has reached, below the discharge's starting voltage. */
  private fun gridIndices(volts: Double, start: Double): IntRange = ceil(volts / GRID_STEP).toInt()..floor(start / GRID_STEP).toInt()
}
