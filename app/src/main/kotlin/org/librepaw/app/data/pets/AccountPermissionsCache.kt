package org.librepaw.app.data.pets

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Remembers the signed-in account's [AccountPermissions] for the rest of the session, so only the
 * first screen to ask has to wait for the server.
 *
 * They come straight from Traccar's user flags and don't change while signed in, but every Pet
 * Detail, Homes and Set Home screen used to load them again on each visit. Pet Detail waits for
 * them before showing anything, and right after the excursion cache rebuilds that request queues up
 * behind Pet Detail's own backfill of the whole excursion history.
 *
 * Concurrent first callers share one request: they wait on the lock, then find the value the first
 * one loaded. A failure isn't remembered, the next caller simply tries again.
 */
class AccountPermissionsCache {
  private val mutex = Mutex()
  @Volatile private var cached: AccountPermissions? = null

  suspend fun value(load: suspend () -> AccountPermissions): AccountPermissions {
    cached?.let { return it }
    return mutex.withLock { cached ?: load().also { cached = it } }
  }
}
