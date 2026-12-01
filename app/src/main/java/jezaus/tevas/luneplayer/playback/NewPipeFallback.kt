/*
 * Lune Player — remote music player for Android TV. GPL-3.0-or-later.
 * Last-ditch stream resolution through NewPipeExtractor, filling the slot rustypipe has in Limusic.
 */
package jezaus.tevas.luneplayer.playback

import android.os.SystemClock
import okhttp3.OkHttpClient
import okhttp3.Request.Builder
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo

internal object NewPipeFallback {

    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:140.0) Gecko/20100101 Firefox/140.0"

    @Volatile private var initialised = false

    private class OkHttpDownloader(private val client: OkHttpClient) : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()?.toRequestBody()
            val b = Builder().url(request.url()).method(request.httpMethod(), body)
                .header("User-Agent", USER_AGENT)
            request.headers().forEach { (name, values) ->
                b.removeHeader(name)
                values.forEach { b.addHeader(name, it) }
            }
            client.newCall(b.build()).execute().use { resp ->
                if (resp.code == 429) throw ReCaptchaException("reCaptcha challenge requested", request.url())
                return Response(
                    resp.code,
                    resp.message,
                    resp.headers.toMultimap(),
                    resp.body.string(),
                    resp.request.url.toString(),
                )
            }
        }
    }

    private fun ensureInit(http: OkHttpClient) {
        if (initialised) return
        synchronized(this) {
            if (!initialised) {
                NewPipe.init(OkHttpDownloader(http))
                initialised = true
            }
        }
    }

    fun resolve(videoId: String, http: OkHttpClient): ResolvedStream {
        ensureInit(http)
        val info = StreamInfo.getInfo(ServiceList.YouTube, "https://www.youtube.com/watch?v=$videoId")
        val candidates = info.audioStreams.filter { it.isUrl && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        val originals = candidates.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }
        val best = (originals.ifEmpty { candidates }).maxByOrNull { it.averageBitrate }
            ?: throw StreamResolveException("NewPipe found no audio stream")
        return ResolvedStream(
            videoId = videoId,
            url = best.content,
            headers = emptyMap(),
            mimeType = best.format?.mimeType,
            contentLength = best.itagItem?.contentLength?.takeIf { it > 0 },
            // googlevideo URLs live ~6h; be conservative since NewPipe doesn't report it.
            expiresAtElapsed = SystemClock.elapsedRealtime() + 3 * 60 * 60 * 1000L,
            client = "NewPipe",
            loudnessDb = null,
            title = info.name,
            author = info.uploaderName,
            lengthSeconds = info.duration.takeIf { it > 0 },
        )
    }
}
