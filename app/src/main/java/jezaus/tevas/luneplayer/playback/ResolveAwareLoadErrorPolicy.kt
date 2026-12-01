/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 */
package jezaus.tevas.luneplayer.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy

/**
 * ExoPlayer retries every IOException as if it were a flaky network. A track YouTube refused will
 * be refused again, so don't retry it: fail at once, and let [PlaybackController.onPlayerError]
 * skip to the next track. Real network errors keep the default retry behaviour.
 */
@OptIn(UnstableApi::class)
class ResolveAwareLoadErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val refused = generateSequence(loadErrorInfo.exception as Throwable?) { it.cause }
            .filterIsInstance<StreamResolveException>()
            .any { !it.affectsEveryTrack }
        return if (refused) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
    }
}
