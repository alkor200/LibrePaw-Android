package org.librepaw.app.screenshots

import android.content.Context
import android.content.Intent
import org.librepaw.app.data.auth.AuthenticationService

/** Release builds never run on made-up data, see the debug source set's own ScreenshotMode. */
object ScreenshotMode {
  fun authenticationService(context: Context, intent: Intent): AuthenticationService? = null
}
