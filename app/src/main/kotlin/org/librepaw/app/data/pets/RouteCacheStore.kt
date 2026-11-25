package org.librepaw.app.data.pets

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Keeps the position history of time ranges that are over, so the Trail screen doesn't fetch every
 * excursion's route from the server again on each visit: one `/api/positions` request per
 * excursion, which over a 30-day window took several seconds (see TraccarPetRepository.fetchTrail).
 *
 * One JSON file per pet and exact range in the app's cache directory, not SharedPreferences like the
 * excursions cache: a single route can hold hundreds of positions, and the system may delete cache
 * files under storage pressure, which only costs a refetch. The cache directory is never part of a
 * backup either.
 */
class RouteCacheStore(private val directory: File) {
  constructor(context: Context) : this(File(context.applicationContext.cacheDir, DIRECTORY_NAME))

  private val json = Json { ignoreUnknownKeys = true }

  fun load(petId: Int, serverKey: String, fromEpochMillis: Long, toEpochMillis: Long): List<PetPosition>? =
    try {
      val file = file(petId, serverKey, fromEpochMillis, toEpochMillis)
      if (file.exists()) json.decodeFromString<List<PetPosition>>(file.readText()) else null
    } catch (e: IOException) {
      null
    } catch (e: SerializationException) {
      null
    }

  /** Best-effort, a route that couldn't be written is simply fetched again next time. */
  fun save(positions: List<PetPosition>, petId: Int, serverKey: String, fromEpochMillis: Long, toEpochMillis: Long) {
    val file = file(petId, serverKey, fromEpochMillis, toEpochMillis)
    try {
      file.parentFile?.mkdirs()
      // Written next to it and renamed, so a concurrent load never reads half a file.
      val temporary = File(file.parentFile, "${file.name}.${Thread.currentThread().id}.tmp")
      temporary.writeText(json.encodeToString(positions))
      if (!temporary.renameTo(file)) temporary.delete()
    } catch (e: IOException) {
      // Ignored, see above.
    }
  }

  /** Every route cached for this pet, e.g. once its excursions are recomputed with other ranges. */
  fun clear(petId: Int, serverKey: String) {
    petDirectory(petId, serverKey).deleteRecursively()
  }

  /** Every pet's routes, on logout and login, same reasoning as [ExcursionCacheStore.clearAll]. */
  fun clearAll() {
    directory.deleteRecursively()
  }

  private fun petDirectory(petId: Int, serverKey: String) = File(File(directory, serverKey.replace(':', '_')), petId.toString())

  /** Millisecond timestamps, the precision Traccar's times come with, so the same excursion always maps to the same file. */
  private fun file(petId: Int, serverKey: String, fromEpochMillis: Long, toEpochMillis: Long) =
    File(petDirectory(petId, serverKey), "$fromEpochMillis-$toEpochMillis.json")

  companion object {
    const val DIRECTORY_NAME = "routes"
  }
}
