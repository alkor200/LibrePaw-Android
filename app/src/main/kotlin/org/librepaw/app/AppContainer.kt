package org.librepaw.app

import android.content.Context
import org.librepaw.app.data.auth.AuthenticationService
import org.librepaw.app.data.auth.CredentialStore
import org.librepaw.app.data.auth.KeystoreCredentialStore
import org.librepaw.app.data.auth.LegacyEncryptedSession
import org.librepaw.app.data.auth.LiveAuthenticationService
import org.librepaw.app.data.pets.BatteryCurveStore
import org.librepaw.app.data.pets.ExcursionCacheStore
import org.librepaw.app.data.pets.LifetimeStatsStore
import org.librepaw.app.data.pets.RouteCacheStore
import org.librepaw.app.data.settings.AppearancePreferences

/**
 * Manually wires the app's dependencies, passed down explicitly from
 * [MainActivity] rather than through a DI framework, mirroring the iOS
 * app's own deliberate choice (ADR-0009).
 */
class AppContainer(context: Context) {
  private val legacySession = LegacyEncryptedSession(context)
  val credentialStore: CredentialStore = KeystoreCredentialStore(context, legacySession::read, legacySession::clear)
  val excursionCacheStore: ExcursionCacheStore = ExcursionCacheStore(context)
  val lifetimeStatsStore: LifetimeStatsStore = LifetimeStatsStore(context)
  val routeCacheStore: RouteCacheStore = RouteCacheStore(context)
  val batteryCurveStore: BatteryCurveStore = BatteryCurveStore(context)
  val authenticationService: AuthenticationService =
    LiveAuthenticationService(credentialStore, excursionCacheStore, lifetimeStatsStore, routeCacheStore, batteryCurveStore)
  val appearancePreferences: AppearancePreferences = AppearancePreferences(context)
}
