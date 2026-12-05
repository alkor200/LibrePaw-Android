package org.librepaw.app.screenshots

import android.content.Context
import android.content.Intent
import java.util.Calendar
import okhttp3.HttpUrl
import org.librepaw.app.R
import org.librepaw.app.data.auth.AuthenticationService
import org.librepaw.app.data.auth.StoredSession
import org.librepaw.app.data.pets.AccountPermissions
import org.librepaw.app.data.pets.BatteryCalibration
import org.librepaw.app.data.pets.BatteryCurve
import org.librepaw.app.data.pets.Coordinate
import org.librepaw.app.data.pets.Excursion
import org.librepaw.app.data.pets.HomeGeofence
import org.librepaw.app.data.pets.LifetimeStats
import org.librepaw.app.data.pets.Pet
import org.librepaw.app.data.pets.PetPosition
import org.librepaw.app.data.pets.PetRepository

/**
 * Made-up data for taking store screenshots without showing a real account or a real pet's home,
 * the same data as the iOS app's PreviewSupport.swift (plus a photo): Buddy, a dog living next to Tempelhofer Feld
 * in Berlin, out on a walk right now, with six weeks of walks before it and a battery. Only in
 * debug builds, switched on by launching with `--ez screenshots true`:
 *
 * ```
 * adb shell am start -n org.librepaw.app/.MainActivity --ez screenshots true
 * ```
 */
object ScreenshotMode {
  fun authenticationService(context: Context, intent: Intent): AuthenticationService? =
    if (intent.getBooleanExtra("screenshots", false)) ScreenshotAuthenticationService(context.applicationContext) else null
}

private class ScreenshotAuthenticationService(private val context: Context) : AuthenticationService {
  private val session = StoredSession(serverUrl = "https://traccar.example.com", email = "owner@example.com", password = "screenshots")
  private val repository by lazy { ScreenshotPetRepository(context, ScreenshotData(System.currentTimeMillis())) }

  override fun restoreSession(): StoredSession = session

  override suspend fun logIn(serverUrl: HttpUrl, email: String, password: String): StoredSession = session

  override fun logOut() {}

  override suspend fun revokeSession(session: StoredSession) {}

  override suspend fun renewStoredSession(session: StoredSession) {}

  override fun makePetRepository(session: StoredSession): PetRepository = repository
}

private class ScreenshotPetRepository(private val context: Context, private val data: ScreenshotData) : PetRepository {
  override suspend fun fetchPets(): List<Pet> = listOf(data.pet)

  /** A white boxer, head and paw, cropped from a photo the owner provided for this. */
  override suspend fun fetchPhoto(pet: Pet): ByteArray? = context.resources.openRawResource(R.raw.screenshot_buddy).use { it.readBytes() }

  override suspend fun currentUserPermissions() =
    AccountPermissions(isAdministrator = true, canManageHomes = true, canManageDevice = true, canViewExcursions = true)

  override suspend fun renamePet(petId: Int, name: String) {}

  override suspend fun setPhoto(petId: Int, jpegData: ByteArray) {}

  /**
   * An excursion's own route when [fromEpochMillis] is one's start, the battery reports for Pet
   * Detail's and Statistics' voltage windows, and the walk going on right now for anything else.
   */
  override suspend fun fetchTrail(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<PetPosition> {
    data.route(startTime = fromEpochMillis, endTime = toEpochMillis)?.let { return it }
    val window = toEpochMillis - fromEpochMillis
    if (window == BatteryCalibration.SMOOTHING_WINDOW_MILLIS || window >= DAY_MILLIS) return data.batteryReports(fromEpochMillis, toEpochMillis)
    return data.currentWalk
  }

  override suspend fun homeGeofences(petId: Int) = listOf(HomeGeofence(1, "Home", ScreenshotData.HOME, 70.0))

  override suspend fun addHomeGeofence(petId: Int, name: String, center: Coordinate, radiusMeters: Double) {}

  override suspend fun updateHomeGeofence(homeId: Int, petId: Int, name: String, center: Coordinate, radiusMeters: Double) {}

  override suspend fun deleteHomeGeofence(homeId: Int) {}

  override suspend fun fetchExcursions(petId: Int, fromEpochMillis: Long, toEpochMillis: Long): List<Excursion> =
    data.excursions
      .filter { it.startTime < toEpochMillis && (it.endTime ?: data.now) > fromEpochMillis }
      .sortedByDescending { it.startTime }

  override suspend fun resetExcursionsCache(petId: Int) {}

  override suspend fun lifetimeExcursionStats(petId: Int): LifetimeStats {
    val closed = data.excursions.filter { !it.isOngoing }
    return LifetimeStats(
      totalDistanceMeters = closed.sumOf { it.distanceMeters ?: 0.0 },
      totalDurationMillis = closed.sumOf { it.durationMillis ?: 0L },
      firstExcursionStartTime = closed.minOfOrNull { it.startTime },
    )
  }

  override suspend fun resetLifetimeStats(petId: Int) {}

  override suspend fun sharePet(petId: Int, email: String) {}

  override suspend fun batteryCurve(petId: Int): BatteryCurve = ScreenshotData.BATTERY_CURVE
}

/** Everything relative to [now], fixed once at launch so every screen sees the same walks. */
private class ScreenshotData(val now: Long) {
  /** A loop through Tempelhofer Feld, oldest first, a few minutes apart, ending where Buddy is now. */
  val currentWalk: List<PetPosition> by lazy {
    listOf(
      Fix(52.4720, 13.3978, 3.8), Fix(52.4726, 13.3992, 4.6), Fix(52.4732, 13.4008, 5.1), Fix(52.4739, 13.4022, 4.4),
      Fix(52.4745, 13.4035, 3.9), Fix(52.4751, 13.4048, 4.8), Fix(52.4756, 13.4061, 2.1), Fix(52.4760, 13.4072, 4.3),
      Fix(52.4757, 13.4082, 3.6), Fix(52.4750, 13.4088, 0.4), Fix(52.4745, 13.4080, 4.1), Fix(52.4748, 13.4070, 3.3),
      Fix(52.4752, 13.4068, 2.6), Fix(52.4755, 13.4065, 1.8), Fix(52.4756, 13.4063, 1.2),
    ).mapIndexed { index, fix ->
      PetPosition(
        id = index + 1L,
        petId = PET_ID,
        latitude = fix.latitude,
        longitude = fix.longitude,
        recordedAt = now - (42 - 3 * index) * MINUTE_MILLIS,
        speedKilometersPerHour = fix.speedKmh,
        address = ADDRESS,
        batteryLevelPercent = null,
        batteryVoltage = batteryHistory.lastOrNull()?.volts ?: 3.9,
      )
    }
  }

  val pet: Pet by lazy {
    Pet(PET_ID, "Buddy", species = "dog", status = Pet.Status.ONLINE, lastSeenAt = now, lastPosition = currentWalk.last(), photoUrl = null)
  }

  /** The walk going on now and the four before it that have a route of their own. */
  private val recent: List<Excursion> =
    listOf(
      walk(1, start = now - 42 * MINUTE_MILLIS, end = null, meters = 890.0),
      // Exactly 161 fixes of 30 s after its start, see routeB.
      walk(2, start = now - 23 * HOUR_MILLIS, end = now - 23 * HOUR_MILLIS + 161 * 30_000L, meters = 3500.0),
      walk(3, start = now - 32 * HOUR_MILLIS, end = now - (31.6 * HOUR_MILLIS).toLong(), meters = 680.0),
      walk(4, start = now - 56 * HOUR_MILLIS, end = now - (54.97 * HOUR_MILLIS).toLong(), meters = 2100.0),
      walk(5, start = now - 10 * HOUR_MILLIS, end = now - (9.5 * HOUR_MILLIS).toLong(), meters = 1480.0),
    )

  /**
   * Six weeks of walks before [recent], so the calendar and Statistics have something to show: a
   * morning walk, usually a midday one, an evening one, a long one now and then on a weekend. The
   * same on every run (a fixed seed), so screenshots can be retaken.
   */
  val excursions: List<Excursion> by lazy {
    val random = ScreenshotRandom(seed = 7)
    val today = startOfDay(now)
    val walks = mutableListOf<Excursion>()
    for (daysAgo in 42 downTo 3) {
      val day = Calendar.getInstance().apply { timeInMillis = today; add(Calendar.DAY_OF_MONTH, -daysAgo) }
      val isWeekend = day.get(Calendar.DAY_OF_WEEK).let { it == Calendar.SATURDAY || it == Calendar.SUNDAY }
      // Earliest start hour, latest, shortest km, longest km, chance.
      val slots =
        listOf(
          doubleArrayOf(6.75, 8.25, 1.1, 2.2, 1.0),
          if (isWeekend) doubleArrayOf(10.0, 11.5, 4.0, 6.5, 0.6) else doubleArrayOf(12.0, 13.5, 0.6, 1.6, 0.6),
          doubleArrayOf(19.0, 21.0, 1.4, 3.0, 1.0),
        )
      for ((earliest, latest, shortest, longest, chance) in slots.map { it.toList() }) {
        if (random.next() >= chance) continue
        val start = day.timeInMillis + ((earliest + random.next() * (latest - earliest)) * HOUR_MILLIS).toLong()
        val meters = (shortest + random.next() * (longest - shortest)) * 1_000
        val speed = 2.8 + random.next() * 1.0
        walks += walk(1_000L + walks.size, start, start + (meters / 1_000 / speed * HOUR_MILLIS).toLong(), Math.rint(meters))
      }
    }
    (walks + recent).sortedBy { it.startTime }
  }

  /** The route of the excursion starting at [startTime], `null` for any other time. */
  fun route(startTime: Long, endTime: Long): List<PetPosition>? =
    when (recent.firstOrNull { it.startTime == startTime }?.id) {
      2L -> routeB(endTime)
      3L ->
        route(
          listOf(Fix(52.4720, 13.3978), Fix(52.4728, 13.3990), Fix(52.4735, 13.4000), Fix(52.4730, 13.4012), Fix(52.4722, 13.4005), Fix(52.4718, 13.3992), Fix(52.4720, 13.3978)),
          idOffset = 200, end = endTime, durationMillis = 24 * MINUTE_MILLIS,
        )
      4L ->
        route(
          listOf(
            Fix(52.4720, 13.3978), Fix(52.4735, 13.3995), Fix(52.4750, 13.4015), Fix(52.4762, 13.4040), Fix(52.4768, 13.4065), Fix(52.4760, 13.4085),
            Fix(52.4745, 13.4090), Fix(52.4730, 13.4075), Fix(52.4720, 13.4050), Fix(52.4715, 13.4020), Fix(52.4718, 13.3995), Fix(52.4720, 13.3978),
          ),
          idOffset = 300, end = endTime, durationMillis = (61.8 * MINUTE_MILLIS).toLong(),
        )
      // A denser, meandering half-hour loop.
      5L ->
        route(
          listOf(
            Fix(52.4720, 13.3978), Fix(52.4717, 13.3984), Fix(52.4712, 13.3990), Fix(52.4706, 13.3998), Fix(52.4700, 13.4006), Fix(52.4694, 13.4014),
            Fix(52.4688, 13.4022), Fix(52.4683, 13.4030), Fix(52.4679, 13.4040), Fix(52.4676, 13.4050), Fix(52.4680, 13.4058), Fix(52.4685, 13.4052),
            Fix(52.4680, 13.4046), Fix(52.4675, 13.4055), Fix(52.4678, 13.4064), Fix(52.4684, 13.4060), Fix(52.4690, 13.4052), Fix(52.4696, 13.4044),
            Fix(52.4702, 13.4050), Fix(52.4698, 13.4058), Fix(52.4704, 13.4062), Fix(52.4710, 13.4055), Fix(52.4706, 13.4044), Fix(52.4712, 13.4036),
            Fix(52.4718, 13.4024), Fix(52.4712, 13.4012), Fix(52.4718, 13.4000), Fix(52.4720, 13.3978),
          ),
          idOffset = 400, end = endTime, durationMillis = 30 * MINUTE_MILLIS,
        )
      else -> null
    }

  /**
   * A real route through Berlin's Tiergarten from OpenStreetMap's foot routing, scaled to 3.5 km
   * and moved next to Tempelhofer Feld clear of the A100, one fix every 30 s like a real MT710 (see
   * the iOS app's PreviewSupport.swift for how it was made).
   */
  private fun routeB(end: Long): List<PetPosition> {
    val fixes =
      listOf(
      Fix(52.473690, 13.398810, 2.6), Fix(52.473684, 13.399135, 2.6), Fix(52.473674, 13.399459, 2.6),
      Fix(52.473669, 13.399784, 2.6), Fix(52.473667, 13.400109, 2.6), Fix(52.473669, 13.400434, 2.6),
      Fix(52.473686, 13.400757, 2.6), Fix(52.473707, 13.401080, 2.6), Fix(52.473744, 13.401399, 2.6),
      Fix(52.473780, 13.401719, 2.6), Fix(52.473817, 13.402038, 2.6), Fix(52.473868, 13.402352, 2.6),
      Fix(52.473920, 13.402665, 2.6), Fix(52.473973, 13.402978, 2.6), Fix(52.474040, 13.403283, 2.6),
      Fix(52.474123, 13.403579, 2.6), Fix(52.474224, 13.403857, 2.6), Fix(52.474336, 13.404123, 2.6),
      Fix(52.474472, 13.404361, 2.6), Fix(52.474607, 13.404598, 2.6), Fix(52.474745, 13.404830, 2.6),
      Fix(52.474894, 13.405043, 2.6), Fix(52.475052, 13.405240, 2.6), Fix(52.475203, 13.405448, 2.6),
      Fix(52.475343, 13.405677, 2.6), Fix(52.475462, 13.405937, 2.6), Fix(52.475573, 13.406206, 2.6),
      Fix(52.475676, 13.406483, 2.6), Fix(52.475759, 13.406778, 2.6), Fix(52.475843, 13.407072, 2.6),
      Fix(52.475919, 13.407372, 2.6), Fix(52.475980, 13.407681, 2.6), Fix(52.476040, 13.407990, 2.6),
      Fix(52.476097, 13.408298, 2.6), Fix(52.475994, 13.408575, 2.6), Fix(52.475881, 13.408842, 2.6),
      Fix(52.475768, 13.409108, 2.6), Fix(52.475656, 13.409376, 2.6), Fix(52.475543, 13.409643, 2.6),
      Fix(52.475430, 13.409910, 2.6), Fix(52.475317, 13.410177, 2.6), Fix(52.475204, 13.410444, 2.6),
      Fix(52.475091, 13.410710, 2.6), Fix(52.474979, 13.410977, 2.6), Fix(52.474866, 13.411244, 2.6),
      Fix(52.474753, 13.411511, 2.6), Fix(52.474640, 13.411778, 2.6), Fix(52.474527, 13.412045, 2.6),
      Fix(52.474414, 13.412311, 2.6), Fix(52.474301, 13.412578, 2.6), Fix(52.474188, 13.412845, 2.6),
      Fix(52.474075, 13.413112, 2.0), Fix(52.473938, 13.413195, 2.6), Fix(52.473765, 13.413039, 2.6),
      Fix(52.473578, 13.412932, 2.6), Fix(52.473390, 13.412831, 2.6), Fix(52.473200, 13.412738, 2.6),
      Fix(52.473012, 13.412638, 2.5), Fix(52.472828, 13.412655, 2.5), Fix(52.472645, 13.412720, 2.6),
      Fix(52.472457, 13.412620, 2.6), Fix(52.472268, 13.412521, 2.6), Fix(52.472080, 13.412421, 2.6),
      Fix(52.471892, 13.412321, 2.6), Fix(52.471703, 13.412221, 2.6), Fix(52.471515, 13.412121, 2.6),
      Fix(52.471326, 13.412022, 2.6), Fix(52.471138, 13.411922, 2.6), Fix(52.470950, 13.411823, 2.6),
      Fix(52.470761, 13.411723, 2.6), Fix(52.470573, 13.411624, 2.6), Fix(52.470385, 13.411523, 2.6),
      Fix(52.470196, 13.411424, 2.6), Fix(52.470008, 13.411324, 2.6), Fix(52.469820, 13.411224, 2.6),
      Fix(52.469631, 13.411125, 2.6), Fix(52.469443, 13.411026, 2.6), Fix(52.469254, 13.410926, 2.6),
      Fix(52.469066, 13.410826, 2.6), Fix(52.468878, 13.410726, 2.6), Fix(52.468689, 13.410626, 2.6),
      Fix(52.468501, 13.410527, 2.6), Fix(52.468313, 13.410427, 2.6), Fix(52.468124, 13.410328, 2.3),
      Fix(52.467955, 13.410293, 2.6), Fix(52.467766, 13.410200, 2.3), Fix(52.467675, 13.410443, 1.5),
      Fix(52.467590, 13.410565, 2.6), Fix(52.467619, 13.410244, 2.6), Fix(52.467639, 13.409921, 2.6),
      Fix(52.467646, 13.409596, 2.6), Fix(52.467649, 13.409271, 2.6), Fix(52.467650, 13.408946, 2.6),
      Fix(52.467652, 13.408622, 2.6), Fix(52.467654, 13.408297, 2.6), Fix(52.467650, 13.407972, 2.6),
      Fix(52.467613, 13.407654, 2.6), Fix(52.467546, 13.407350, 2.6), Fix(52.467441, 13.407078, 2.6),
      Fix(52.467307, 13.406838, 2.5), Fix(52.467133, 13.406723, 2.6), Fix(52.466994, 13.406497, 2.6),
      Fix(52.466910, 13.406203, 2.6), Fix(52.466835, 13.405903, 2.6), Fix(52.466759, 13.405603, 2.6),
      Fix(52.466683, 13.405303, 2.6), Fix(52.466608, 13.405002, 2.6), Fix(52.466533, 13.404702, 2.6),
      Fix(52.466460, 13.404400, 2.6), Fix(52.466387, 13.404098, 2.6), Fix(52.466314, 13.403796, 2.6),
      Fix(52.466240, 13.403494, 2.6), Fix(52.466167, 13.403193, 2.6), Fix(52.466094, 13.402891, 2.6),
      Fix(52.466022, 13.402588, 2.6), Fix(52.465952, 13.402284, 2.6), Fix(52.465900, 13.401973, 2.6),
      Fix(52.465877, 13.401650, 2.6), Fix(52.465864, 13.401326, 2.6), Fix(52.465904, 13.401010, 2.5),
      Fix(52.466081, 13.400917, 2.6), Fix(52.466278, 13.400881, 2.6), Fix(52.466475, 13.400845, 2.5),
      Fix(52.466659, 13.400891, 2.4), Fix(52.466842, 13.400911, 2.0), Fix(52.466987, 13.400994, 2.3),
      Fix(52.467161, 13.401014, 2.6), Fix(52.467357, 13.400975, 2.6), Fix(52.467554, 13.400935, 2.6),
      Fix(52.467750, 13.400895, 2.6), Fix(52.467947, 13.400853, 2.6), Fix(52.468143, 13.400811, 2.6),
      Fix(52.468338, 13.400763, 2.6), Fix(52.468534, 13.400716, 2.6), Fix(52.468730, 13.400669, 2.6),
      Fix(52.468926, 13.400622, 2.6), Fix(52.469122, 13.400574, 2.6), Fix(52.469317, 13.400525, 2.6),
      Fix(52.469513, 13.400476, 2.6), Fix(52.469709, 13.400427, 2.6), Fix(52.469904, 13.400378, 2.6),
      Fix(52.470100, 13.400329, 2.6), Fix(52.470296, 13.400280, 2.6), Fix(52.470491, 13.400228, 2.6),
      Fix(52.470686, 13.400175, 2.6), Fix(52.470881, 13.400123, 2.6), Fix(52.471077, 13.400070, 2.6),
      Fix(52.471272, 13.400019, 2.6), Fix(52.471468, 13.399972, 2.6), Fix(52.471664, 13.399924, 2.6),
      Fix(52.471859, 13.399875, 2.6), Fix(52.472055, 13.399827, 2.6), Fix(52.472245, 13.399749, 2.6),
      Fix(52.472437, 13.399675, 2.6), Fix(52.472630, 13.399603, 2.6), Fix(52.472824, 13.399568, 2.6),
      Fix(52.473020, 13.399516, 2.6), Fix(52.473215, 13.399465, 2.6), Fix(52.473411, 13.399413, 2.6),
      Fix(52.473606, 13.399362, 2.1), Fix(52.473684, 13.399136, 2.6), Fix(52.473690, 13.398810, 2.6),
      )
    return fixes.mapIndexed { index, fix -> position(100 + index, fix, end - 30_000L * (fixes.lastIndex - index), batteryLevelPercent = 71.0) }
  }

  private fun route(points: List<Fix>, idOffset: Int, end: Long, durationMillis: Long): List<PetPosition> =
    points.mapIndexed { index, point ->
      val beforeEnd = durationMillis * (points.lastIndex - index) / maxOf(points.lastIndex, 1)
      position(idOffset + index, point.copy(speedKmh = 3.6), end - beforeEnd, batteryLevelPercent = 71.0)
    }

  /**
   * A made-up battery reporting only its voltage like an MT710: every half hour at home, every five
   * minutes on a walk, over the last three weeks. It drains while out (about ten hours of walks per
   * charge), hardly at all at home, and is charged overnight once it's down to about a fifth.
   */
  private val batteryHistory: List<BatteryCalibration.Sample> by lazy {
    var percent = 55.0
    val samples = mutableListOf<BatteryCalibration.Sample>()
    var time = now - 21 * DAY_MILLIS
    val hour = Calendar.getInstance()
    while (time <= now) {
      val walking = excursions.any { it.startTime <= time && time < (it.endTime ?: now) }
      val step = if (walking) 5 * MINUTE_MILLIS else 30 * MINUTE_MILLIS
      samples += BatteryCalibration.Sample(time, volts(percent))
      percent -= if (walking) 100.0 * step / (10 * HOUR_MILLIS) else 0.02
      hour.timeInMillis = time
      if (percent < 20 && !walking && hour.get(Calendar.HOUR_OF_DAY) == 22) percent = 100.0
      time += step
    }
    samples
  }

  fun batteryReports(from: Long, to: Long): List<PetPosition> =
    batteryHistory.withIndex()
      .filter { (_, sample) -> sample.timeMillis in from..to }
      .map { (index, sample) ->
        PetPosition(10_000L + index, PET_ID, HOME.latitude, HOME.longitude, sample.timeMillis, 0.0, address = null, batteryLevelPercent = null, batteryVoltage = sample.volts)
      }

  /** The inverse of [BATTERY_CURVE]. */
  private fun volts(percent: Double): Double {
    val points = BATTERY_CURVE.points
    for ((lower, upper) in points.zipWithNext()) {
      if (percent > upper.percent) continue
      val fraction = (percent - lower.percent) / maxOf(upper.percent - lower.percent, 0.001)
      return lower.volts + maxOf(0.0, fraction) * (upper.volts - lower.volts)
    }
    return points.last().volts
  }

  private fun walk(id: Long, start: Long, end: Long?, meters: Double) =
    Excursion(id, start, end, startCoordinate = HOME, endCoordinate = end?.let { HOME }, distanceMeters = meters, startHomeId = 1, endHomeId = end?.let { 1 })

  private fun position(id: Int, fix: Fix, time: Long, batteryLevelPercent: Double?) =
    PetPosition(id.toLong(), PET_ID, fix.latitude, fix.longitude, time, fix.speedKmh, ADDRESS, batteryLevelPercent)

  private fun startOfDay(millis: Long): Long =
    Calendar.getInstance().run {
      timeInMillis = millis
      set(Calendar.HOUR_OF_DAY, 0)
      set(Calendar.MINUTE, 0)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
      timeInMillis
    }

  private data class Fix(val latitude: Double, val longitude: Double, val speedKmh: Double = 0.0)

  companion object {
    val HOME = Coordinate(52.4720, 13.3978)
    val BATTERY_CURVE =
      BatteryCurve(
        points =
          listOf(3.55 to 0.0, 3.60 to 3.0, 3.65 to 12.0, 3.70 to 25.0, 3.75 to 40.0, 3.80 to 52.0, 3.85 to 62.0, 3.90 to 70.0, 3.95 to 77.0, 4.00 to 84.0, 4.05 to 91.0, 4.10 to 97.0, 4.15 to 100.0)
            .map { (volts, percent) -> BatteryCurve.Point(volts, percent) },
        cycleCount = 4,
        averageActiveRuntimeMillis = 10 * HOUR_MILLIS,
      )
    const val PET_ID = 1
    const val ADDRESS = "Tempelhofer Feld, Berlin"
  }
}

/** A small deterministic random number generator, the same sequence as the iOS app's PreviewRandom. */
private class ScreenshotRandom(seed: Long) {
  private var state = seed

  /** 0 up to, not including, 1. */
  fun next(): Double {
    state = state * 6_364_136_223_846_793_005L + 1_442_695_040_888_963_407L
    return (state ushr 11).toDouble() / (1L shl 53)
  }
}

private const val MINUTE_MILLIS = 60_000L
private const val HOUR_MILLIS = 60 * MINUTE_MILLIS
private const val DAY_MILLIS = 24 * HOUR_MILLIS
