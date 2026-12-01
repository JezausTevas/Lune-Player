/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingSimpleBasePlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * The player as the media session shows it. While upmixing, it declares *remote* playback with its
 * own volume (the upmix volume, in 5 % steps), as [RemoteControl] does for another player: Android
 * then sends the device's volume buttons to the app, also in the background, instead of to a
 * system volume that a multichannel output ignores. Otherwise it is the player itself.
 */
@OptIn(UnstableApi::class)
class SessionPlayer(
    player: Player,
    private val upmixing: () -> Boolean,
    private val volume: () -> Int,
    private val setVolume: (Int) -> Unit,
) : ForwardingSimpleBasePlayer(player) {

    private var shown: Pair<Boolean, Int>? = null

    /** The upmix or its volume may have changed: told to Android if so. Application thread. */
    fun refresh() {
        val now = upmixing() to volume()
        if (now != shown) {
            shown = now
            invalidateState()
        }
    }

    override fun getState(): State {
        val state = super.getState()
        if (!upmixing()) return state
        return state.buildUpon()
            .setAvailableCommands(
                state.availableCommands.buildUpon().addAll(
                    Player.COMMAND_GET_DEVICE_VOLUME,
                    Player.COMMAND_SET_DEVICE_VOLUME_WITH_FLAGS,
                    Player.COMMAND_ADJUST_DEVICE_VOLUME_WITH_FLAGS,
                ).build()
            )
            .setDeviceInfo(DeviceInfo.Builder(DeviceInfo.PLAYBACK_TYPE_REMOTE).setMaxVolume(STEPS).build())
            .setDeviceVolume(((volume() + STEP_PERCENT / 2) / STEP_PERCENT).coerceIn(0, STEPS))
            .setIsDeviceMuted(false)
            .build()
    }

    private fun upmixVolume(percent: Int): ListenableFuture<*> {
        setVolume(percent.coerceIn(0, 100))
        refresh()
        return Futures.immediateVoidFuture()
    }

    override fun handleSetDeviceVolume(deviceVolume: Int, flags: Int): ListenableFuture<*> =
        if (upmixing()) upmixVolume(deviceVolume * STEP_PERCENT) else super.handleSetDeviceVolume(deviceVolume, flags)

    override fun handleIncreaseDeviceVolume(flags: Int): ListenableFuture<*> =
        if (upmixing()) upmixVolume(volume() + STEP_PERCENT) else super.handleIncreaseDeviceVolume(flags)

    override fun handleDecreaseDeviceVolume(flags: Int): ListenableFuture<*> =
        if (upmixing()) upmixVolume(volume() - STEP_PERCENT) else super.handleDecreaseDeviceVolume(flags)

    override fun handleSetDeviceMuted(muted: Boolean, flags: Int): ListenableFuture<*> =
        if (upmixing()) Futures.immediateVoidFuture() else super.handleSetDeviceMuted(muted, flags)

    private companion object {
        const val STEP_PERCENT = 5
        const val STEPS = 100 / STEP_PERCENT
    }
}
