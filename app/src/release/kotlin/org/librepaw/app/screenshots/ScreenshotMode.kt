package org.librepaw.app.screenshots

import android.content.Intent
import org.librepaw.app.data.auth.AuthenticationService

/** Release builds never run on made-up data, see the debug source set's own ScreenshotMode. */
object ScreenshotMode {
  fun authenticationService(intent: Intent): AuthenticationService? = null
}
