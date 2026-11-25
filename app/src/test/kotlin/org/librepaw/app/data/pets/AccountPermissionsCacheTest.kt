package org.librepaw.app.data.pets

import java.io.IOException
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AccountPermissionsCacheTest {
  private val permissions = AccountPermissions(isAdministrator = false, canManageHomes = true, canManageDevice = true, canViewExcursions = true)

  @Test
  fun loadsOnce_everyLaterAndConcurrentCallerGetsTheRememberedValue() = runTest {
    val cache = AccountPermissionsCache()
    val loads = AtomicInteger()

    val values =
      withContext(Dispatchers.Default) {
        (1..10).map {
          async {
            cache.value {
              loads.incrementAndGet()
              delay(20)
              permissions
            }
          }
        }.awaitAll()
      }
    cache.value { loads.incrementAndGet(); permissions }

    assertTrue(values.all { it == permissions })
    assertEquals(1, loads.get())
  }

  @Test
  fun aFailedLoadIsNotRemembered_theNextCallerTriesAgain() = runTest {
    val cache = AccountPermissionsCache()

    val failure = runCatching { cache.value { throw IOException("offline") } }.exceptionOrNull()
    val value = cache.value { permissions }

    assertTrue(failure is IOException)
    assertEquals(permissions, value)
  }
}
