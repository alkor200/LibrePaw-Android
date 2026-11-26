package org.librepaw.app.data.pets

import android.content.Context
import android.content.SharedPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * A learned [BatteryCurve] and when it was learned, so TraccarPetRepository.batteryCurve only
 * reloads weeks of voltage history once a day rather than on every screen that shows a battery level.
 */
@Serializable
data class CachedBatteryCurve(
  /** `null` when the history had no full discharge yet. */
  val curve: BatteryCurve?,
  val computedAt: Long,
)

/** Each pet's [CachedBatteryCurve], per pet+server, same as [LifetimeStatsStore]. */
class BatteryCurveStore(private val prefs: SharedPreferences) {
  constructor(context: Context) : this(context.applicationContext.getSharedPreferences(PREFS_FILE_NAME, Context.MODE_PRIVATE))

  private val json = Json { ignoreUnknownKeys = true }

  fun load(petId: Int, serverKey: String): CachedBatteryCurve? {
    val raw = prefs.getString(key(petId, serverKey), null) ?: return null
    return try {
      json.decodeFromString<CachedBatteryCurve>(raw)
    } catch (e: SerializationException) {
      null
    } catch (e: IllegalArgumentException) {
      null
    }
  }

  fun save(cached: CachedBatteryCurve, petId: Int, serverKey: String) {
    prefs.edit().putString(key(petId, serverKey), json.encodeToString(cached)).apply()
  }

  /** Every pet's curve, on logout and login, see [ExcursionCacheStore.clearAll]. */
  fun clearAll() {
    prefs.edit().clear().apply()
  }

  // v4: curves cached before they were learned from smoothed voltages over active time rather than
  // time on the clock, relearned once (v3 was the smoothing alone on the iOS side).
  private fun key(petId: Int, serverKey: String) = "v4:$serverKey:$petId"

  companion object {
    /** Must match the exclusion rules in `backup_rules.xml` / `data_extraction_rules.xml`. */
    const val PREFS_FILE_NAME = "librepaw_battery_curve"
  }
}
