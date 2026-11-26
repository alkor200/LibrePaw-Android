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
  /**
   * Ascending by voltage, percentages never decreasing. A percentage is the share of a charge's
   * *active* time still left, see [BatteryCalibration].
   */
  val points: List<Point>,
  /** How many full discharges this curve was learned from, 0 for [GENERIC]. */
  val cycleCount: Int,
  /**
   * How much active time (the tracker awake and reporting, i.e. mostly the pet being out, see
   * [BatteryCalibration.ACTIVE_GAP_MILLIS]) a full charge lasted on average across those
   * discharges, `null` for [GENERIC].
   */
  val averageActiveRuntimeMillis: Long? = null,
) {
  @Serializable data class Point(val volts: Double, val percent: Double)

  /** Roughly how much more active time the battery has at [percent], `null` for [GENERIC], which knows nothing about this tracker's runtime. */
  fun activeTimeLeftMillis(percent: Double): Long? = averageActiveRuntimeMillis?.let { (it * percent / 100).toLong() }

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
 * Learns a tracker's [BatteryCurve] from its own voltage history. Same algorithm and thresholds as
 * the iOS app.
 *
 * The voltage a tracker reports is noisy: it sags by up to 0.4 V for a while whenever the modem or
 * GPS draws current and recovers after, confirmed on a real MT710 (3.80, 3.37, then 3.76 V within an
 * hour). So the history is first split into discharges at every charge, counting only a jump of more
 * than [CHARGE_JUMP] that *holds* (the median of the next [CHARGE_CONFIRMATION_WINDOW_MILLIS] stays
 * that far above the median of the one before, a sag recovering doesn't), and each discharge is
 * smoothed with a running median over [SMOOTHING_WINDOW_MILLIS] (see [smoothed]).
 *
 * Only full discharges are learned from: starting at least [FULL_VOLTAGE] and running down to
 * [EMPTY_VOLTAGE] or below (raw), i.e. until the tracker switched itself off, the last report that
 * low being its end. For each, every voltage on a fixed grid is mapped to the share of that
 * discharge's *active* time still left once the smoothed voltage first fell to it. Several
 * discharges are averaged, the lowest smoothed voltages reached become 0 % and the starting voltages
 * 100 %.
 *
 * Active time, not time on the clock: a tracker like the MT710 goes to standby at home and reports
 * every few seconds while out, and nearly all of a charge goes to the latter. On a real MT710 two
 * full charges lasted 118 and 137 hours on the clock but 9.8 and 9.9 hours of active time, and at the
 * same voltage both had about the same active time left. So the level stays put while the pet is
 * home and falls while it's out, and what's left reads as "enough for about so many hours out".
 */
object BatteryCalibration {
  data class Sample(val timeMillis: Long, val volts: Double)

  /** A gap between two reports up to this long counts as active time, longer ones as standby. */
  const val ACTIVE_GAP_MILLIS = 30 * 60 * 1000L
  private const val CHARGE_JUMP = 0.3
  private const val CHARGE_CONFIRMATION_WINDOW_MILLIS = 3 * 60 * 60 * 1000L

  /**
   * Picked against two real MT710 discharges: shorter windows let single sags through (the level
   * hopping up by up to 8 points), longer ones don't track a straight line any better and lag more.
   */
  const val SMOOTHING_WINDOW_MILLIS = 9 * 60 * 60 * 1000L
  private const val FULL_VOLTAGE = 4.0
  private const val EMPTY_VOLTAGE = 3.35

  /** Shorter discharges are noise, not a real charge running out. */
  private const val MINIMUM_RUNTIME_MILLIS = 6 * 60 * 60 * 1000L
  private const val MINIMUM_ACTIVE_RUNTIME_MILLIS = 60 * 60 * 1000L
  private const val GRID_STEP = 0.05

  /** `null` without a single full discharge in [samples]. */
  fun curve(samples: List<Sample>): BatteryCurve? {
    val fractionsByGridIndex = sortedMapOf<Int, MutableList<Double>>()
    val fullVoltages = mutableListOf<Double>()
    val emptyVoltages = mutableListOf<Double>()
    val runtimes = mutableListOf<Long>()
    for (discharge in discharges(samples)) {
      val start = discharge.first()
      if (start.volts < FULL_VOLTAGE) continue
      // The last report at or below empty, not the lowest one, a sag shortly before can dip lower
      // than where the tracker switched itself off.
      val endIndex = discharge.indexOfLast { it.volts <= EMPTY_VOLTAGE }
      if (endIndex < 0 || discharge[endIndex].timeMillis - start.timeMillis < MINIMUM_RUNTIME_MILLIS) continue
      val activeClock = activeTime(discharge)
      val runtime = activeClock[endIndex]
      if (runtime < MINIMUM_ACTIVE_RUNTIME_MILLIS) continue

      var runningMin = Double.POSITIVE_INFINITY
      val firstActiveTimeAtOrBelow = mutableMapOf<Int, Long>()
      for ((index, sample) in smoothedDischarge(discharge).withIndex()) {
        if (index > endIndex) break
        runningMin = minOf(runningMin, sample.volts)
        for (gridIndex in gridIndices(runningMin, start.volts)) firstActiveTimeAtOrBelow.putIfAbsent(gridIndex, activeClock[index])
      }
      fullVoltages += start.volts
      emptyVoltages += runningMin
      runtimes += runtime
      for ((gridIndex, activeTime) in firstActiveTimeAtOrBelow) {
        fractionsByGridIndex.getOrPut(gridIndex) { mutableListOf() } += (runtime - activeTime).toDouble() / runtime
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
    return BatteryCurve(points, cycleCount = emptyVoltages.size, averageActiveRuntimeMillis = runtimes.sum() / runtimes.size)
  }

  /**
   * [samples] with each voltage replaced by the median of the samples in the
   * [SMOOTHING_WINDOW_MILLIS] up to it, never reaching back across a charge. What a level should be
   * read from, a single report's voltage says more about what the tracker was doing at that moment
   * than about its charge.
   */
  fun smoothed(samples: List<Sample>): List<Sample> = discharges(samples).flatMap(::smoothedDischarge)

  /** Split at every charge, oldest first. */
  internal fun discharges(samples: List<Sample>): List<List<Sample>> {
    val sorted = samples.sortedBy { it.timeMillis }
    val discharges = mutableListOf<List<Sample>>()
    var current = mutableListOf<Sample>()
    for ((index, sample) in sorted.withIndex()) {
      val previous = current.lastOrNull()
      if (previous != null && sample.volts - previous.volts > CHARGE_JUMP && isCharge(index, sorted)) {
        discharges += current
        current = mutableListOf()
      }
      current += sample
    }
    if (current.isNotEmpty()) discharges += current
    return discharges
  }

  /** The active time elapsed at each sample since the discharge's first, gaps up to [ACTIVE_GAP_MILLIS] counted, longer ones (standby) not. */
  private fun activeTime(discharge: List<Sample>): List<Long> {
    var elapsed = 0L
    val clock = mutableListOf(0L)
    for ((previous, sample) in discharge.zipWithNext()) {
      val gap = sample.timeMillis - previous.timeMillis
      if (gap <= ACTIVE_GAP_MILLIS) elapsed += gap
      clock += elapsed
    }
    return clock
  }

  /** Whether the jump up to `sorted[index]` holds rather than being a sag recovering. */
  private fun isCharge(index: Int, sorted: List<Sample>): Boolean {
    val time = sorted[index].timeMillis
    // At least the report right before, a tracker usually charges after it ran empty and stayed off
    // for a while.
    val before =
      sorted.subList(0, index).asReversed().takeWhile { time - it.timeMillis <= CHARGE_CONFIRMATION_WINDOW_MILLIS }.map { it.volts }
        .ifEmpty { listOf(sorted[index - 1].volts) }
    val after = sorted.subList(index, sorted.size).takeWhile { it.timeMillis - time <= CHARGE_CONFIRMATION_WINDOW_MILLIS }.map { it.volts }
    val medianBefore = median(before) ?: return false
    val medianAfter = median(after) ?: return false
    return medianAfter - medianBefore > CHARGE_JUMP
  }

  private fun smoothedDischarge(discharge: List<Sample>): List<Sample> {
    var windowStart = 0
    return discharge.mapIndexed { index, sample ->
      while (sample.timeMillis - discharge[windowStart].timeMillis > SMOOTHING_WINDOW_MILLIS) windowStart++
      Sample(sample.timeMillis, median(discharge.subList(windowStart, index + 1).map { it.volts }) ?: sample.volts)
    }
  }

  private fun median(values: List<Double>): Double? {
    if (values.isEmpty()) return null
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 0) (sorted[middle - 1] + sorted[middle]) / 2 else sorted[middle]
  }

  /** Grid voltages (as multiples of [GRID_STEP]) a running minimum of [volts] has reached, below the discharge's starting voltage. */
  private fun gridIndices(volts: Double, start: Double): IntRange = ceil(volts / GRID_STEP).toInt()..floor(start / GRID_STEP).toInt()
}
