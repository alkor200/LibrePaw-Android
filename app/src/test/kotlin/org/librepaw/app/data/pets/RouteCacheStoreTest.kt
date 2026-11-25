package org.librepaw.app.data.pets

import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class RouteCacheStoreTest {
  private val store = RouteCacheStore(Files.createTempDirectory("routes").toFile())
  private val from = 1_794_000_000_123L
  private val to = 1_794_003_600_456L

  private fun position(id: Long) =
    PetPosition(
      id = id,
      petId = 1,
      latitude = 52.52,
      longitude = 13.405,
      recordedAt = 1_794_000_000_000L + id,
      speedKilometersPerHour = 3.5,
      address = null,
      batteryLevelPercent = 80.0,
    )

  @Test
  fun roundTripsARoute_keyedByPetServerAndExactRange() {
    val route = listOf(position(1), position(2))

    store.save(route, petId = 1, serverKey = "traccar.example.com:443", fromEpochMillis = from, toEpochMillis = to)

    assertEquals(route, store.load(1, "traccar.example.com:443", from, to))
    assertNull(store.load(2, "traccar.example.com:443", from, to))
    assertNull(store.load(1, "traccar.example.com:8082", from, to))
    assertNull(store.load(1, "traccar.example.com:443", from, to + 1))
  }

  @Test
  fun clearingOnePetsRoutes_leavesOtherPetsAlone() {
    store.save(listOf(position(1)), petId = 1, serverKey = "traccar.example.com:443", fromEpochMillis = from, toEpochMillis = to)
    store.save(listOf(position(2)), petId = 2, serverKey = "traccar.example.com:443", fromEpochMillis = from, toEpochMillis = to)

    store.clear(1, "traccar.example.com:443")

    assertNull(store.load(1, "traccar.example.com:443", from, to))
    assertNotNull(store.load(2, "traccar.example.com:443", from, to))
  }
}
