/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.app.UiModeManager
import android.content.res.Configuration
import jezaus.tevas.luneplayer.server.Discovery
import jezaus.tevas.luneplayer.playback.RemoteControl
import android.graphics.Bitmap
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Bundle
import androidx.media3.session.CommandButton
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import android.graphics.BitmapFactory
import okhttp3.Request
import android.webkit.CookieManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import jezaus.tevas.luneplayer.playback.AudioFx
import jezaus.tevas.luneplayer.playback.EffectsChain
import jezaus.tevas.luneplayer.playback.KeepAliveAudioOutputProvider
import jezaus.tevas.luneplayer.playback.SessionPlayer
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import jezaus.tevas.luneplayer.playback.SponsorBlock
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaStyleNotificationHelper
import jezaus.tevas.luneplayer.auth.WebLogin
import jezaus.tevas.luneplayer.auth.YouTubeAuth
import jezaus.tevas.luneplayer.cec.HdmiCec
import jezaus.tevas.luneplayer.update.Updater
import jezaus.tevas.luneplayer.innertube.InnerTube
import jezaus.tevas.luneplayer.playback.AnalyzingAudioSink
import jezaus.tevas.luneplayer.playback.ChunkedDataSource
import jezaus.tevas.luneplayer.playback.PlaybackController
import jezaus.tevas.luneplayer.playback.ResolveAwareLoadErrorPolicy
import jezaus.tevas.luneplayer.playback.StreamResolveException
import jezaus.tevas.luneplayer.playback.StreamResolver
import jezaus.tevas.luneplayer.playback.cipher.CipherRuntime
import jezaus.tevas.luneplayer.playback.potoken.PoTokenProvider
import jezaus.tevas.luneplayer.server.Network
import jezaus.tevas.luneplayer.server.WebServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * Long-lived foreground service: owns the player, its MediaSession and the LAN web server, so
 * the TV keeps playing and stays controllable with the app in the background.
 */
@OptIn(UnstableApi::class)
class PlayerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val settings by lazy { AppSettings(this).also { it.defaultDeviceName = ::deviceName } }
    private val audioFx by lazy { AudioFx(this) }
    private val cec by lazy { HdmiCec(this) }
    private lateinit var updater: Updater

    /** Settings → "Check for updates automatically": a look at the GitHub releases now and then. */
    private val updateCheck = object : Runnable {
        override fun run() {
            if (settings.updateCheck) updater.checkLater()
            mainHandler.postDelayed(this, Updater.CHECK_EVERY_MS)
        }
    }
    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private lateinit var sessionPlayer: SessionPlayer
    private var server: WebServer? = null
    private var wifiLock: WifiManager.WifiLock? = null

    lateinit var controller: PlaybackController
        private set

    /** The web server's port once it is listening (the TV screen loads the UI from 127.0.0.1). */
    val serverPort: Int? get() = server?.takeIf { it.isAlive }?.listeningPort

    /** e.g. `http://192.168.1.20:8080`, or null if the server could not start. */
    var serverUrl: String? = null
        private set

    override fun onCreate() {
        super.onCreate()
        createChannel()
        // Android 15 no longer lets boot start a media-playback service; started at boot there, this
        // one runs as what it also is, the host of the LAN web server ("special use").
        val type = when {
            Build.VERSION.SDK_INT < Build.VERSION_CODES.Q -> 0
            launchedFromBoot && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ->
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            else -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        }
        launchedFromBoot = false
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)

        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        artHttp = http
        updater = Updater(this, http, cec)
        val innerTube = InnerTube(http)
        val auth = YouTubeAuth(this, http, scope)
        innerTube.webSession = auth.webSession()
        innerTube.onWebSessionUpdated = auth::saveWebSession
        innerTube.onWebSessionRejected = auth::sessionExpired
        auth.accountLoader = {
            innerTube.accountMenu()?.let { (name, email, photo) -> YouTubeAuth.Account(name, email, photo) }
        }
        val resolver = StreamResolver(
            innerTube, http, CipherRuntime(this, http),
            poTokens = if (WEBVIEW_POTOKENS) PoTokenProvider(this, http) { innerTube.visitorData() } else null,
        )

        // ytm://<videoId> → resolved googlevideo URL (lazily, on the loader thread, so the next
        // track resolves while this one plays) → fetched in bounded chunks.
        val httpFactory = OkHttpDataSource.Factory(http)
        val chunked = DataSource.Factory { ChunkedDataSource(httpFactory.createDataSource()) }
        val resolving = ResolvingDataSource.Factory(chunked) { spec ->
            if (spec.uri.scheme != PlaybackController.SCHEME) return@Factory spec
            val videoId = spec.uri.host ?: throw IOException("no videoId in ${spec.uri}")
            // Anything thrown here that isn't an IOException escapes ExoPlayer's error handling
            // and kills the loader thread (and the app); report it as a load error instead.
            val stream = try {
                resolver.resolve(videoId)
            } catch (e: IOException) {
                throw e
            } catch (e: VirtualMachineError) {
                throw e
            } catch (e: Throwable) {
                throw StreamResolveException("Couldn't resolve $videoId: $e")
            }
            spec.buildUpon()
                .setUri(stream.url.toUri())
                .setHttpRequestHeaders(spec.httpRequestHeaders + stream.headers)
                .build()
        }

        // The sound effects (tempo, pitch, reverb, upmix) run in the sink's processing chain, and
        // the sink is wrapped so the web UI's visualiser can see what is playing (Spectrum).
        val renderers = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
                AnalyzingAudioSink(
                    DefaultAudioSink.Builder(context)
                        // An upmix's output stays open across a seek (no HDMI drop-out, see there).
                        .setAudioOutputProvider(KeepAliveAudioOutputProvider(AudioTrackAudioOutputProvider.Builder(context).build()))
                        .setAudioProcessorChain(EffectsChain(audioFx))
                        .setEnableFloatOutput(false) // the effects work on 16-bit PCM
                        .setEnableAudioOutputPlaybackParameters(false) // tempo and pitch are Sonic's
                        .build()
                )
        }
        player = ExoPlayer.Builder(this, renderers)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(resolving as DataSource.Factory)
                    .setLoadErrorHandlingPolicy(ResolveAwareLoadErrorPolicy())
            )
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        // "Exit" as a session command too: Android 13+ draws its media controls from the session,
        // not from this service's notification actions.
        val exitCommand = SessionCommand(CUSTOM_EXIT, Bundle.EMPTY)
        // Upmixed, the session takes the volume buttons for the upmix volume (see SessionPlayer).
        sessionPlayer = SessionPlayer(
            player,
            upmixing = { audioFx.upmixing },
            volume = { audioFx.upmixVolume },
            setVolume = { controller.setVolume(it) },
        )
        session = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(activityIntent())
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(
                            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon().add(exitCommand).build()
                        )
                        .build()

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction == CUSTOM_EXIT) {
                        mainHandler.post { exitApp() }
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                    return super.onCustomCommand(session, controller, customCommand, args)
                }
            })
            .setMediaButtonPreferences(listOf(
                // Media3 has no "close" icon constant: Android's own ✕.
                CommandButton.Builder(CommandButton.ICON_UNDEFINED)
                    .setCustomIconResId(R.drawable.ic_close)
                    .setDisplayName(getString(R.string.action_exit))
                    .setSessionCommand(exitCommand)
                    .build()
            ))
            .build()

        controller = PlaybackController(this, player, innerTube, resolver, scope)
        // Pages left open from an older install reload themselves (StateHub.build).
        controller.hub.build = runCatching { packageManager.getPackageInfo(packageName, 0).lastUpdateTime }.getOrDefault(0L)
        controller.onChanged = {
            sessionPlayer.refresh()
            updateNotification()
        }
        // Settings → Skipping: SponsorBlock's segments, skipped as the song plays.
        controller.sponsorBlock = SponsorBlock(http)
        controller.skipCategories = { settings.skipCategories() }
        controller.account = { auth.toJson().put("webLogin", WebLogin.toJson()) }
        controller.settings = { settings.toJson() }
        controller.audio = { audioFx.toJson().put("output", audioFx.outputInfo()) }
        controller.audioFx = audioFx
        controller.update = { updater.toJson() }
        updater.onChanged = { mainHandler.post { controller.publish() } }
        // Not right at start: the box may still be connecting to the network.
        mainHandler.postDelayed(updateCheck, UPDATE_FIRST_CHECK_MS)
        player.playbackParameters = PlaybackParameters(audioFx.speed.toFloat(), audioFx.pitch)
        // AudioFx is changed on the player's thread (WebServer's "audio"), so these run there.
        audioFx.onPlaybackParams = { speed: Float, pitch: Float -> player.playbackParameters = PlaybackParameters(speed, pitch) }
        audioFx.onLayoutChanged = { controller.reconfigureAudio() }
        audioFx.onChanged = { controller.publish() }
        // Surround → Output: the device picked, when it's connected; else Android's choice.
        player.setPreferredAudioDevice(audioFx.preferredDevice())
        audioFx.onOutputDeviceChanged = { player.setPreferredAudioDevice(audioFx.preferredDevice()) }
        getSystemService(AudioManager::class.java)?.registerAudioDeviceCallback(outputDevices, mainHandler)
        settings.onChanged = {
            mainHandler.post {
                controller.skipSettingsChanged()
                controller.publish()
            }
        }
        // Listen somewhere else: after a moment, so the request that changed it gets its answer.
        settings.onNetworkChanged = { mainHandler.postDelayed({ restartServer?.invoke() }, 500) }
        // Renamed in Settings: the other players see the new name (announced again under it).
        settings.onDeviceNameChanged = { name -> mainHandler.post { discovery.rename(name) } }
        controller.publish() // the first state went out before `account` was wired
        // Auth progresses on background threads; the web UI hears about it through the state feed.
        var lastAuthStatus = auth.isSignedIn
        auth.onChanged = {
            innerTube.webSession = auth.webSession()
            if (auth.isSignedIn != lastAuthStatus) {
                lastAuthStatus = auth.isSignedIn
                // Signed out: the sign-in browser's cookie jar goes too.
                if (!auth.isSignedIn) mainHandler.post { CookieManager.getInstance().removeAllCookies(null) }
            }
            mainHandler.post { controller.publish() }
        }
        // Browser sign-in, typed on a phone into the TV's sign-in page (see WebLogin).
        WebLogin.onChanged = { mainHandler.post { controller.publish() } }
        WebLogin.onSession = { session ->
            auth.setWebSession(session)
            scope.launch(Dispatchers.IO) { auth.loadAccount() }
        }
        WebLogin.bringToFront = {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        }
        if (auth.isSignedIn) scope.launch(Dispatchers.IO) { auth.loadAccount() }

        startServer(innerTube, http, auth)

        @Suppress("DEPRECATION") // WIFI_MODE_FULL_HIGH_PERF is what keeps a TV box reachable
        wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "Lune:server")
            ?.apply { setReferenceCounted(false); acquire() }

        discovery.start()
        instance = this
        updateNotification()
    }

    private var restartServer: (() -> Unit)? = null

    private var remote: RemoteControl? = null

    /**
     * The app shows the page of the player at [url] (`http://host:port/`), or ours again (null):
     * the volume buttons follow, also when minimized or locked (see RemoteControl). Main thread.
     */
    fun controlling(url: String?) {
        if (url == null) return run { remote?.stop() }
        val client = artHttp ?: return
        val r = remote ?: RemoteControl(this, client, scope).also {
            remote = it
            // Its track and controls get a notification of their own (see updateNotification).
            it.onChanged = { updateNotification() }
        }
        r.start(url, discovery.peers().firstOrNull { it.url == url }?.name)
    }

    /** Other Lune players on the LAN, and our own announcement (see Discovery). */
    val discovery by lazy { Discovery(this, settings.deviceName, isTv()) }

    /** What this device calls itself (its default name in other players' lists; Settings can rename it). */
    private fun deviceName(): String =
        runCatching { android.provider.Settings.Global.getString(contentResolver, "device_name") }.getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: listOf(Build.MANUFACTURER.replaceFirstChar { it.uppercase() }, Build.MODEL).distinct().joinToString(" ")

    private fun isTv(): Boolean =
        (getSystemService(UiModeManager::class.java)?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) ||
            packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)

    /**
     * The web server: on every interface (0.0.0.0) when other devices may connect (Settings), else
     * on 127.0.0.1 only, where just this device's own screen reaches it. [preferPort] first, so a
     * restart keeps the address pages already use.
     */
    private fun startServer(innerTube: InnerTube, http: OkHttpClient, auth: YouTubeAuth, preferPort: Int? = null) {
        restartServer = {
            val port = server?.listeningPort
            server?.stop()
            server = null
            startServer(innerTube, http, auth, port)
            updateNotification()
        }
        val host = if (settings.allowNetwork) null else LOCALHOST
        val ports = listOfNotNull(preferPort) + (WebServer.DEFAULT_PORT until WebServer.DEFAULT_PORT + 10)
        for (port in ports.distinct()) {
            try {
                val s = WebServer(applicationContext, host, port, controller, innerTube, http, auth, settings, discovery, audioFx, cec, updater)
                s.start(SOCKET_TIMEOUT_MS, false)
                server = s
                // Announced only while other devices can actually connect.
                discovery.announce(if (host == null) port else null)
                serverUrl = if (host == null) "http://${Network.lanAddress() ?: "localhost"}:$port" else null
                Log.i(TAG, "web UI on ${host ?: "0.0.0.0"}:$port${serverUrl?.let { " ($it)" } ?: " (this device only)"}")
                return
            } catch (e: IOException) {
                Log.w(TAG, "port $port unavailable: $e")
            }
        }
        Log.e(TAG, "could not start the web server")
    }

    /** Refresh the address shown to users (the TV may have changed networks). */
    fun refreshServerUrl() {
        val port = server?.listeningPort ?: return
        if (settings.allowNetwork) serverUrl = "http://${Network.lanAddress() ?: "localhost"}:$port"
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // The notification's buttons.
        if (::controller.isInitialized) when (intent?.action) {
            ACTION_TOGGLE -> controller.toggle()
            ACTION_NEXT -> controller.next()
            ACTION_PREVIOUS -> controller.previous()
            ACTION_EXIT -> exitApp()
            ACTION_REMOTE_TOGGLE -> remote?.toggle()
            ACTION_REMOTE_NEXT -> remote?.next()
            ACTION_REMOTE_PREVIOUS -> remote?.previous()
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    /** The notification's ✕ was pressed: nothing may post a notification again (updateNotification). */
    private var exiting = false

    /**
     * The notification's ✕: everything goes. Pause (which saves where we are, for the next start),
     * close the app's screen, take the notifications down and stop. onDestroy shuts the server down,
     * releases the player and the media session, and then ends the process; opening the app again
     * starts everything afresh.
     *
     * The pause's player events arrive a moment later and used to post the notification again (as a
     * plain one, the service no longer in the foreground): nothing listens for them now.
     */
    private fun exitApp() {
        Log.i(TAG, "exit from the notification")
        exiting = true
        exitedByUser = true
        if (::controller.isInitialized) {
            controller.onChanged = null
            controller.pause()
        }
        remote?.onChanged = null
        MainActivity.closeIfOpen()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        cancelNotifications()
        stopSelf()
    }

    private fun cancelNotifications() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.cancel(NOTIFICATION_ID)
        nm.cancel(REMOTE_NOTIFICATION_ID)
    }

    /**
     * An output plugged in or out: the one picked in Surround may have come (route to it) or gone
     * (Android's choice until it's back), and the page's list changes.
     */
    private val outputDevices = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>) = outputsChanged()
        override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>) = outputsChanged()

        private fun outputsChanged() {
            if (exiting) return
            player.setPreferredAudioDevice(audioFx.preferredDevice())
            controller.publish()
        }
    }

    override fun onDestroy() {
        instance = null
        exiting = true // nothing may post a notification for a service that is gone
        mainHandler.removeCallbacks(updateCheck)
        remote?.stop()
        discovery.stop()
        server?.stop()
        getSystemService(AudioManager::class.java)?.unregisterAudioDeviceCallback(outputDevices)
        controller.release()
        session.release()
        player.release()
        wifiLock?.release()
        scope.cancel()
        cancelNotifications()
        super.onDestroy()
        // ✕: the app ends, not just its service. Pending settings writes are already flushed (Android
        // waits for them when a service stops); a moment for the closing screen to finish first.
        if (exitedByUser) mainHandler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 300)
    }

    /** Set by exitApp (the ✕), unlike a stop by the system: only then does the whole app end. */
    private var exitedByUser = false

    // --- notification -------------------------------------------------------------------------

    private fun createChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, getString(R.string.channel_playback), NotificationManager.IMPORTANCE_LOW)
        )
    }

    private fun activityIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun buildNotification(): Notification {
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_moon)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(activityIntent())
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
        val song = if (::controller.isInitialized) controller.currentSong() else null
        if (song != null) {
            b.setContentTitle(song.title).setContentText(song.artists)
            artwork(song.thumbnail)?.let { b.setLargeIcon(it) }
            // A remote in the shade (and on the lock screen): previous, play/pause, next. Android 13+
            // draws its media controls from the MediaSession instead; older versions use these.
            // The app's own plain icons: Android's ic_media_* come framed on many devices.
            val playing = controller.player.playWhenReady
            b.addAction(R.drawable.ic_skip_previous, getString(R.string.action_previous), serviceAction(ACTION_PREVIOUS))
            b.addAction(
                if (playing) R.drawable.ic_pause else R.drawable.ic_play,
                getString(if (playing) R.string.action_pause else R.string.action_play),
                serviceAction(ACTION_TOGGLE),
            )
            b.addAction(R.drawable.ic_skip_next, getString(R.string.action_next), serviceAction(ACTION_NEXT))
        }
        // ✕: stop playing, close the app and stop this service.
        b.addAction(R.drawable.ic_close, getString(R.string.action_exit), serviceAction(ACTION_EXIT))
        if (song == null) {
            b.setContentTitle(getString(R.string.app_name))
                .setContentText(
                    serverUrl?.let { getString(R.string.open_on_phone, it) }
                        ?: getString(if (server != null) R.string.local_only else R.string.starting)
                )
        }
        if (::session.isInitialized) {
            val style = MediaStyleNotificationHelper.MediaStyle(session)
            // Collapsed: previous / play-pause / next, or just ✕ when nothing is loaded.
            if (song != null) style.setShowActionsInCompactView(0, 1, 2) else style.setShowActionsInCompactView(0)
            b.setStyle(style)
        }
        return b.build()
    }

    /** A notification button: comes back to this (running) service as [action]. */
    private fun serviceAction(action: String): PendingIntent = PendingIntent.getService(
        this, action.hashCode(), Intent(this, PlayerService::class.java).setAction(action),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    // Covers for the notifications (this device's and another player's), fetched once per track off
    // the main thread. A few kept: two notifications showing two covers mustn't evict each other.
    private var artHttp: OkHttpClient? = null
    private val artCache = object : LinkedHashMap<String, Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>) = size > 4
    }
    private val artLoading = HashSet<String>()

    /** The cover if it's loaded; otherwise starts loading it (the notifications update when done). Main thread. */
    private fun artwork(thumbnail: String?): Bitmap? {
        if (thumbnail == null) return null
        val url = PlaybackController.thumb(thumbnail, 256)
        artCache[url]?.let { return it }
        if (!artLoading.add(url)) return null
        val client = artHttp ?: return null
        scope.launch(Dispatchers.IO) {
            val bmp = runCatching {
                client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                    if (!r.isSuccessful) return@use null
                    // decodeByteArray: decodeStream returns null on some older devices' builds.
                    val bytes = r.body.bytes()
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            }.getOrNull()
            mainHandler.post {
                artLoading.remove(url)
                if (bmp != null) {
                    artCache[url] = bmp
                    updateNotification()
                }
            }
        }
        return null
    }

    /**
     * The service's notification shows this device's music. While the app controls another player
     * (RemoteControl), that player gets one too: its own second notification while this device plays,
     * otherwise the service's notification itself shows it (one notification, not an idle one beside).
     */
    private fun updateNotification() {
        if (exiting) return
        // POST_NOTIFICATIONS denied: the service stays foreground, the shade just stays empty.
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val other = remote?.takeIf { it.now != null }
        val playingHere = ::controller.isInitialized && controller.player.isPlaying
        when {
            other == null -> {
                nm.cancel(REMOTE_NOTIFICATION_ID)
                nm.notify(NOTIFICATION_ID, buildNotification())
            }
            playingHere -> {
                nm.notify(NOTIFICATION_ID, buildNotification())
                nm.notify(REMOTE_NOTIFICATION_ID, buildRemoteNotification(other, withExit = false))
            }
            else -> {
                nm.cancel(REMOTE_NOTIFICATION_ID)
                nm.notify(NOTIFICATION_ID, buildRemoteNotification(other, withExit = true))
            }
        }
    }

    /** The other player's track and its previous / play-pause / next, which act on it. */
    private fun buildRemoteNotification(r: RemoteControl, withExit: Boolean): Notification {
        val now = r.now!!
        val b = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_moon)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(activityIntent())
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setContentTitle(now.title ?: getString(R.string.nothing_playing))
            .setContentText(now.artist)
            // Which player: shown in the notification's header, beside the app's name.
            .setSubText(getString(R.string.remote_on, now.deviceName))
        artwork(now.thumbnail)?.let { b.setLargeIcon(it) }
        b.addAction(R.drawable.ic_skip_previous, getString(R.string.action_previous), serviceAction(ACTION_REMOTE_PREVIOUS))
        b.addAction(
            if (now.playing) R.drawable.ic_pause else R.drawable.ic_play,
            getString(if (now.playing) R.string.action_pause else R.string.action_play),
            serviceAction(ACTION_REMOTE_TOGGLE),
        )
        b.addAction(R.drawable.ic_skip_next, getString(R.string.action_next), serviceAction(ACTION_REMOTE_NEXT))
        if (withExit) b.addAction(R.drawable.ic_close, getString(R.string.action_exit), serviceAction(ACTION_EXIT))
        r.session?.let { s ->
            b.setStyle(MediaStyleNotificationHelper.MediaStyle(s).setShowActionsInCompactView(0, 1, 2))
        }
        return b.build()
    }

    companion object {
        private const val TAG = "PlayerService"
        private const val CHANNEL_ID = "playback"
        private const val NOTIFICATION_ID = 1
        private const val SOCKET_TIMEOUT_MS = 60_000
        /** Where the server listens in local-only mode: reachable from this device alone. */
        private const val LOCALHOST = "127.0.0.1"
        private const val ACTION_TOGGLE = "jezaus.tevas.luneplayer.TOGGLE"
        private const val ACTION_NEXT = "jezaus.tevas.luneplayer.NEXT"
        private const val ACTION_PREVIOUS = "jezaus.tevas.luneplayer.PREVIOUS"
        private const val ACTION_EXIT = "jezaus.tevas.luneplayer.EXIT"
        private const val ACTION_REMOTE_TOGGLE = "jezaus.tevas.luneplayer.REMOTE_TOGGLE"
        private const val ACTION_REMOTE_NEXT = "jezaus.tevas.luneplayer.REMOTE_NEXT"
        private const val ACTION_REMOTE_PREVIOUS = "jezaus.tevas.luneplayer.REMOTE_PREVIOUS"
        /** The other player's notification, while this device plays music of its own. */
        private const val REMOTE_NOTIFICATION_ID = 2
        private const val UPDATE_FIRST_CHECK_MS = 30_000L
        private const val CUSTOM_EXIT = "jezaus.tevas.luneplayer.session.EXIT"

        /**
         * WebView-minted BotGuard PoTokens (NewPipe's method). Off: measured on a TVZone TX12
         * (WebView 112) on 2026-11-30, googlevideo still capped web-client streams with them, even
         * with a short-class (63-byte) integrity token, matching Limusic's finding that tokens
         * minted by a real browser engine aren't honoured. Costs ~2s per BotGuard bootstrap.
         */
        private const val WEBVIEW_POTOKENS = false

        @Volatile
        var instance: PlayerService? = null
            private set

        /** Set by [BootReceiver] for the service it starts (read once in onCreate). */
        @Volatile private var launchedFromBoot = false

        fun start(context: Context, fromBoot: Boolean = false) {
            if (fromBoot) launchedFromBoot = true
            ContextCompat.startForegroundService(context, Intent(context, PlayerService::class.java))
        }
    }
}
