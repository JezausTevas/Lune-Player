/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.update

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.net.toUri
import jezaus.tevas.luneplayer.R
import jezaus.tevas.luneplayer.cec.HdmiCec
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Updates the app from its GitHub releases (https://github.com/JezausTevas/Lune-Player/releases):
 * the latest release (not drafts or pre-releases) whose tag (`v1.2.0`, `1.2`) is a newer version
 * than this build's versionName, with an `.apk` attached.
 *
 * Installing: downloads the APK, checks it is this app signed with this build's key, then
 * - through the shell, without asking, where TV control is set up with debugging or root
 *   (HdmiCec.installApk);
 * - else through Android's installer, which asks on the screen (and the first time, to allow Lune
 *   to install apps).
 * Replacing the app ends this process; BootReceiver starts the player again afterwards.
 *
 * The state ([toJson]) goes out with the player's state, so every page shows it.
 */
class Updater(context: Context, http: OkHttpClient, private val cec: HdmiCec) {

    private val app = context.applicationContext
    private val http = http.newBuilder().readTimeout(60, TimeUnit.SECONDS).build()
    private val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "updater").apply { isDaemon = true } }

    data class Release(
        val version: String,
        val name: String,
        val notes: String,
        val page: String,
        val apkUrl: String?,
        val apkSize: Long,
    )

    /** Fired (any thread) when the state changed. */
    @Volatile var onChanged: (() -> Unit)? = null

    @Volatile var latest: Release? = null; private set
    /** idle, checking, downloading, installing, confirm (waiting for the user on the screen). */
    @Volatile var state = IDLE; private set
    @Volatile var progress = 0; private set
    @Volatile var error: String? = null; private set
    @Volatile var checkedAt = prefs.getLong(KEY_CHECKED_AT, 0L); private set

    /** This build's versionName (fixed while it runs: an update ends the process). */
    val currentVersion: String by lazy { app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "0" }

    /** A newer release with an APK to install. */
    val available: Boolean
        get() = latest?.let { it.apkUrl != null && isNewer(it.version, currentVersion) } == true

    init {
        current = this
    }

    fun toJson(): JSONObject = JSONObject()
        .put("current", currentVersion)
        .put("state", state)
        .put("available", available)
        .put("progress", progress)
        .put("checkedAt", checkedAt)
        .put("releases", RELEASES_PAGE)
        .put("error", error ?: JSONObject.NULL)
        .put("latest", latest?.let {
            JSONObject().put("version", it.version).put("name", it.name).put("notes", it.notes.take(4000))
                .put("page", it.page).put("size", it.apkSize)
        } ?: JSONObject.NULL)

    // --- checking ---------------------------------------------------------------------------

    /** Checks now and waits for the answer (a request thread). */
    fun checkNow(): JSONObject {
        runCatching { worker.submit { check() }.get(45, TimeUnit.SECONDS) }
        return toJson()
    }

    /** Checks in the background (the periodic check). */
    fun checkLater() {
        worker.execute { check() }
    }

    private fun check() {
        if (state != IDLE) return
        set(CHECKING)
        try {
            latest = fetchLatest()
            error = null
            checkedAt = System.currentTimeMillis()
            prefs.edit().putLong(KEY_CHECKED_AT, checkedAt).apply()
            Log.i(TAG, "latest release ${latest?.version}, installed $currentVersion, newer: $available")
        } catch (e: Exception) {
            Log.w(TAG, "update check failed", e)
            error = "Couldn't check for updates: ${e.message ?: e.javaClass.simpleName}"
        }
        set(IDLE)
    }

    private fun fetchLatest(): Release {
        val req = Request.Builder().url(LATEST_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "Lune-Player-updater")
            .build()
        val o = http.newCall(req).execute().use { r ->
            if (r.code == 404) throw IOException("no releases published yet")
            if (!r.isSuccessful) throw IOException("GitHub answered HTTP ${r.code}")
            JSONObject(r.body.string())
        }
        val tag = o.optString("tag_name").ifEmpty { throw IOException("release without a tag") }
        val assets = o.optJSONArray("assets")
        val apk = (0 until (assets?.length() ?: 0)).map { assets!!.getJSONObject(it) }
            .filter { it.optString("name").endsWith(".apk", ignoreCase = true) }
            // A universal or release build over anything else, if several are attached.
            .maxByOrNull { a ->
                val n = a.optString("name").lowercase()
                (if ("release" in n) 2 else 0) + (if ("universal" in n) 1 else 0) - (if ("debug" in n) 4 else 0)
            }
        return Release(
            version = tag.trimStart('v', 'V'),
            name = o.optString("name").ifEmpty { tag },
            notes = o.optString("body"),
            page = o.optString("html_url").ifEmpty { RELEASES_PAGE },
            apkUrl = apk?.optString("browser_download_url")?.ifEmpty { null },
            apkSize = apk?.optLong("size") ?: 0L,
        )
    }

    // --- installing -------------------------------------------------------------------------

    /** Downloads and installs the latest release, in the background. */
    fun installLater() {
        worker.execute { install() }
    }

    private fun install() {
        if (state != IDLE) return
        if (!available) check()
        val release = latest?.takeIf { available }
        if (release == null) {
            error = error ?: "No newer version to install"
            return set(IDLE)
        }
        error = null
        try {
            set(DOWNLOADING)
            val apk = download(release)
            verify(apk)
            set(INSTALLING)
            // Started again by BootReceiver once the new version is in.
            prefs.edit().putBoolean(KEY_RESTART, true).commit()
            val viaShell = try {
                cec.installApk(apk)
            } catch (e: IOException) {
                Log.w(TAG, "shell install failed, asking Android's installer", e)
                false
            }
            if (!viaShell) installWithPackageInstaller(apk)
        } catch (e: Exception) {
            Log.w(TAG, "update failed", e)
            failed(e.message ?: e.javaClass.simpleName)
        }
    }

    private fun download(r: Release): File {
        val dir = File(app.cacheDir, "updates").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() } // earlier downloads
        val file = File(dir, "Lune-Player-${r.version.replace(Regex("[^\\w.-]"), "_")}.apk")
        val req = Request.Builder().url(r.apkUrl!!).header("User-Agent", "Lune-Player-updater").build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("Download failed: HTTP ${resp.code}")
            val body = resp.body
            val total = body.contentLength().takeIf { it > 0 } ?: r.apkSize
            if (total > MAX_APK_BYTES) throw IOException("The download is too large")
            body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var shown = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (done > MAX_APK_BYTES) throw IOException("The download is too large")
                        val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
                        if (pct != shown && pct % 2 == 0) { shown = pct; progress = pct; onChanged?.invoke() }
                    }
                }
            }
        }
        return file
    }

    /** This app, not older, signed with the key this build is signed with. */
    @Suppress("DEPRECATION")
    @SuppressLint("PackageManagerGetSignatures")
    private fun verify(apk: File) {
        val pm = app.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(apk.path, flags) ?: throw IOException("The download isn't an Android app")
        if (archive.packageName != app.packageName) throw IOException("The download is another app (${archive.packageName})")
        val mine = pm.getPackageInfo(app.packageName, flags)
        if (PackageInfoCompat.getLongVersionCode(archive) < PackageInfoCompat.getLongVersionCode(mine)) {
            throw IOException("The release's version code is older than this build's")
        }
        if (signers(archive) != signers(mine)) {
            throw IOException("The release is signed with another key than this build: install it by hand (uninstalling this one first)")
        }
    }

    @Suppress("DEPRECATION")
    private fun signers(p: PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) p.signingInfo?.apkContentsSigners else p.signatures
        return sigs.orEmpty().map { it.toCharsString() }.toSet()
    }

    private fun installWithPackageInstaller(apk: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !app.packageManager.canRequestPackageInstalls()) {
            // Android's "Install unknown apps" for Lune: opened on the screen, if it can be.
            runCatching {
                app.startActivity(
                    Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${app.packageName}".toUri())
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            throw IOException("Allow Lune to install apps (Settings → Apps → Special app access → Install unknown apps), then try again")
        }
        val installer = app.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(app.packageName)
            // Updates of an app we installed ourselves may then go in without asking (Android 12+).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
        }
        val id = installer.createSession(params)
        installer.openSession(id).use { session ->
            session.openWrite("lune.apk", 0, apk.length()).use { out ->
                apk.inputStream().use { it.copyTo(out) }
                session.fsync(out)
            }
            // The installer fills in the result: mutable.
            val mutable = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val result = PendingIntent.getBroadcast(
                app, id, Intent(app, InstallReceiver::class.java).setPackage(app.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or mutable,
            )
            session.commit(result.intentSender)
        }
    }

    // --- installer results (InstallReceiver) -------------------------------------------------

    /** Android wants the user to confirm: on the screen if it can, and as a notification. */
    internal fun confirm(prompt: Intent) {
        set(CONFIRM)
        val open = Intent(prompt).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(open) }.onFailure { Log.w(TAG, "couldn't open the installer", it) }
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Updates", NotificationManager.IMPORTANCE_HIGH))
        }
        val tap = PendingIntent.getActivity(app, 0, open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(app, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_moon)
            .setContentTitle("Lune ${latest?.version ?: ""} is ready to install")
            .setContentText("Tap to install the update")
            .setContentIntent(tap)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID, n) }
    }

    internal fun failed(message: String) {
        prefs.edit().remove(KEY_RESTART).apply()
        app.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID)
        error = message
        set(IDLE)
    }

    private fun set(s: String) {
        state = s
        if (s != DOWNLOADING) progress = 0
        onChanged?.invoke()
    }

    companion object {
        private const val TAG = "Updater"
        private const val PREFS = "update"
        private const val KEY_CHECKED_AT = "checked_at"
        private const val KEY_RESTART = "restart_after_update"
        private const val CHANNEL_ID = "updates"
        private const val NOTIFICATION_ID = 40
        private const val MAX_APK_BYTES = 300L * 1024 * 1024

        const val RELEASES_PAGE = "https://github.com/JezausTevas/Lune-Player/releases"
        private const val LATEST_API = "https://api.github.com/repos/JezausTevas/Lune-Player/releases/latest"

        const val IDLE = "idle"
        const val CHECKING = "checking"
        const val DOWNLOADING = "downloading"
        const val INSTALLING = "installing"
        const val CONFIRM = "confirm"

        /** How often the player looks for a new release while it runs. */
        const val CHECK_EVERY_MS = 12 * 60 * 60 * 1000L

        /** The running updater, for InstallReceiver. */
        @Volatile var current: Updater? = null
            private set

        /**
         * The update just went in (BootReceiver, on MY_PACKAGE_REPLACED): whether the player was
         * running, so it should be started again. Answers once.
         */
        fun takeRestartFlag(context: Context): Boolean {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val restart = p.getBoolean(KEY_RESTART, false)
            if (restart) p.edit().remove(KEY_RESTART).apply()
            return restart
        }

        /** `1.10.0` > `1.9`; non-numeric parts ("-beta") are ignored. */
        fun isNewer(candidate: String, installed: String): Boolean {
            fun parts(v: String) = v.trim().trimStart('v', 'V').split('.', '-', '+', '_')
                .map { p -> p.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            val a = parts(candidate)
            val b = parts(installed)
            for (i in 0 until maxOf(a.size, b.size)) {
                val x = a.getOrElse(i) { 0 }
                val y = b.getOrElse(i) { 0 }
                if (x != y) return x > y
            }
            return false
        }
    }
}
