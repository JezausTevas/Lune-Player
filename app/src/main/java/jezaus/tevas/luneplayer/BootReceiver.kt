/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * "Start when the TV turns on" (Settings): brings the player and its web server up at boot, so
 * phones can control music without anyone opening the app on the TV first.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in BOOT_ACTIONS) return
        if (!AppSettings(context).autostart) return
        Log.i("BootReceiver", "starting the player at boot")
        try {
            PlayerService.start(context, fromBoot = true)
        } catch (e: RuntimeException) {
            // e.g. a platform that refuses a foreground service from boot: the app still opens by hand.
            Log.w("BootReceiver", "couldn't start at boot: $e")
        }
    }

    companion object {
        private val BOOT_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            "android.intent.action.QUICKBOOT_POWERON", // some set-top boxes' fast boot
            "com.htc.intent.action.QUICKBOOT_POWERON",
        )
    }
}
