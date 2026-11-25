package org.librepaw.app.data.pets

import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.librepaw.app.data.traccar.TraccarClient
import org.librepaw.app.data.traccar.TraccarCredentials
import org.librepaw.app.testing.InMemorySharedPreferences

class TraccarPetRepositoryTrailCacheTest {
  private val server = MockWebServer()
  private lateinit var repository: TraccarPetRepository

  @Before
  fun setUp() {
    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest) =
          MockResponse(
            200,
            body = """[{"id":1,"deviceId":1,"fixTime":"2026-11-20T10:00:00.000+00:00","latitude":51.3,"longitude":12.3,"speed":0.0}]""",
          )
      }
    server.start()
    repository =
      TraccarPetRepository(
        TraccarClient(TraccarCredentials(server.url("/"), "user@example.org", TraccarCredentials.Secret.Token("token"))),
        ExcursionCacheStore(InMemorySharedPreferences()),
        LifetimeStatsStore(InMemorySharedPreferences()),
        RouteCacheStore(Files.createTempDirectory("routes").toFile()),
        BatteryCurveStore(InMemorySharedPreferences()),
      )
  }

  @After
  fun tearDown() {
    server.close()
  }

  @Test
  fun aRangeThatEndedLongEnoughAgo_isFetchedOnlyOnce() = runTest {
    val to = System.currentTimeMillis() - TraccarPetRepository.ROUTE_CACHE_MINIMUM_AGE_MILLIS - 1_000
    val from = to - 3_600_000

    val first = repository.fetchTrail(1, from, to)
    val second = repository.fetchTrail(1, from, to)

    assertEquals(first, second)
    assertEquals(1, server.requestCount)
  }

  @Test
  fun aRangeThatOnlyJustEnded_isFetchedLiveEveryTime() = runTest {
    val to = System.currentTimeMillis() - 60_000
    val from = to - 3_600_000

    repository.fetchTrail(1, from, to)
    repository.fetchTrail(1, from, to)

    assertEquals(2, server.requestCount)
  }
}
