package org.librepaw.app.data.auth

import java.nio.file.Files
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.librepaw.app.data.pets.BatteryCurve
import org.librepaw.app.data.pets.BatteryCurveStore
import org.librepaw.app.data.pets.CachedBatteryCurve
import org.librepaw.app.data.pets.CachedExcursions
import org.librepaw.app.data.pets.CachedLifetimeStats
import org.librepaw.app.data.pets.ExcursionCacheStore
import org.librepaw.app.data.pets.LifetimeStatsStore
import org.librepaw.app.data.pets.RouteCacheStore
import org.librepaw.app.testing.InMemorySharedPreferences

class LiveAuthenticationServiceTest {
  @Test
  fun logOut_clearsCachedExcursionsLifetimeStatsAndRoutes() {
    val excursionCacheStore = ExcursionCacheStore(InMemorySharedPreferences())
    val lifetimeStatsStore = LifetimeStatsStore(InMemorySharedPreferences())
    excursionCacheStore.save(CachedExcursions(emptyList(), coveredFrom = 0L, cachedThroughEndTime = 1L), petId = 1, serverKey = "a.example")
    excursionCacheStore.save(CachedExcursions(emptyList(), coveredFrom = 0L, cachedThroughEndTime = 1L), petId = 2, serverKey = "b.example")
    lifetimeStatsStore.save(CachedLifetimeStats(10.0, 10L, 1L), petId = 1, serverKey = "a.example")
    val routesDirectory = Files.createTempDirectory("routes").toFile()
    val routeCacheStore = RouteCacheStore(routesDirectory)
    routeCacheStore.save(emptyList(), petId = 1, serverKey = "a.example", fromEpochMillis = 0L, toEpochMillis = 1L)
    val batteryCurveStore = BatteryCurveStore(InMemorySharedPreferences())
    batteryCurveStore.save(CachedBatteryCurve(BatteryCurve.GENERIC, computedAt = 1L), petId = 1, serverKey = "a.example")
    val credentialStore = FakeCredentialStore(StoredSession("https://a.example", "a@example.org", token = "secret"))

    LiveAuthenticationService(credentialStore, excursionCacheStore, lifetimeStatsStore, routeCacheStore, batteryCurveStore).logOut()

    assertNull(excursionCacheStore.load(1, "a.example"))
    assertNull(excursionCacheStore.load(2, "b.example"))
    assertNull(lifetimeStatsStore.load(1, "a.example"))
    assertNull(routeCacheStore.load(1, "a.example", 0L, 1L))
    assertFalse(routesDirectory.exists())
    assertNull(batteryCurveStore.load(1, "a.example"))
    assertNull(credentialStore.loadSession())
  }
}

private class FakeCredentialStore(private var session: StoredSession?) : CredentialStore {
  override fun save(session: StoredSession) {
    this.session = session
  }

  override fun loadSession(): StoredSession? = session

  override fun clear() {
    session = null
  }
}
