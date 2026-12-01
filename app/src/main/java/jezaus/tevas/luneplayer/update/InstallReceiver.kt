/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.util.Log

/** Android's installer reporting on an update session started by [Updater]. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        val updater = Updater.current
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val prompt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                } else {
                    @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                }
                if (prompt != null) updater?.confirm(prompt)
            }
            // Normally not heard: replacing the app ends this process first.
            PackageInstaller.STATUS_SUCCESS -> Log.i(TAG, "update installed")
            else -> {
                val message = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                Log.w(TAG, "update not installed: $status $message")
                updater?.failed(
                    if (status == PackageInstaller.STATUS_FAILURE_ABORTED) "The update was cancelled"
                    else "The update wasn't installed${message?.let { ": $it" } ?: ""}"
                )
            }
        }
    }

    private companion object {
        const val TAG = "InstallReceiver"
    }
}
