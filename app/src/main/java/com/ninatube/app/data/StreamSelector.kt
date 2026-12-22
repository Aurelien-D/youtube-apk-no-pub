package com.ninatube.app.data

import org.schabi.newpipe.extractor.services.youtube.ItagItem
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.CreationException
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeOtfDashManifestCreator
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubePostLiveStreamDvrDashManifestCreator
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream

/** Transforme les flux bruts de YouTube en une liste simple de qualités lisibles. */
object StreamSelector {

    fun qualities(info: StreamInfo): List<Quality> {
        if (info.streamType == StreamType.LIVE_STREAM) return listOfNotNull(hls(info))

        val audio = bestAudio(info.audioStreams)?.let { track(it, info) }
        val separate = if (audio == null) emptyList() else {
            info.videoOnlyStreams.bestPerResolution().mapNotNull { stream ->
                track(stream, info)?.let { quality(stream, PlayableSource.Tracks(it, audio)) }
            }
        }
        if (separate.isNotEmpty()) return separate

        val muxed = info.videoStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .bestPerResolution()
            .map { quality(it, PlayableSource.Tracks(Track(it.content), audio = null)) }
        return muxed.ifEmpty { listOfNotNull(hls(info)) }
    }

    /** Qualité choisie au départ : la meilleure qui ne dépasse pas [maxHeight]. */
    fun default(qualities: List<Quality>, maxHeight: Int): Quality =
        qualities.firstOrNull { it.height <= maxHeight } ?: qualities.last()

    /** Piste d'origine de préférence (YouTube propose des doublages automatiques), puis débit. */
    fun bestAudio(streams: List<AudioStream>): AudioStream? = streams.maxWithOrNull(
        compareBy<AudioStream> {
            when (it.audioTrackType) {
                AudioTrackType.ORIGINAL -> 2
                null -> 1
                else -> 0
            }
        }.thenBy { it.averageBitrate },
    )

    private fun List<VideoStream>.bestPerResolution(): List<VideoStream> =
        filter { heightOf(it) > 0 }
            .groupBy { heightOf(it) to it.fps }
            .map { (_, same) -> same.minBy { codecRank(it.codec) } }
            .sortedWith(compareByDescending<VideoStream> { heightOf(it) }.thenByDescending { it.fps })

    /** H.264 et VP9 sont décodés matériellement partout ; AV1 seulement sur les appareils récents. */
    private fun codecRank(codec: String?): Int = when {
        codec == null -> 3
        codec.startsWith("avc") -> 0
        codec.startsWith("vp9") || codec.startsWith("vp09") -> 1
        else -> 2
    }

    private fun heightOf(stream: VideoStream): Int =
        stream.height.takeIf { it > 0 }
            ?: stream.getResolution().substringBefore('p').toIntOrNull()
            ?: 0

    private fun quality(stream: VideoStream, source: PlayableSource): Quality {
        val height = heightOf(stream)
        return Quality(if (stream.fps > 30) "${height}p${stream.fps}" else "${height}p", height, source)
    }

    private fun hls(info: StreamInfo): Quality? =
        info.hlsUrl?.takeIf { it.isNotEmpty() }?.let { Quality("Auto", 0, PlayableSource.Hls(it)) }

    private fun track(stream: Stream, info: StreamInfo): Track? {
        val itag: ItagItem = stream.itagItem ?: return progressive(stream)
        return try {
            val manifest = when {
                info.streamType == StreamType.POST_LIVE_STREAM ->
                    YoutubePostLiveStreamDvrDashManifestCreator.fromPostLiveStreamDvrStreamingUrl(
                        stream.content, itag, itag.targetDurationSec, info.duration,
                    )
                stream.deliveryMethod == DeliveryMethod.DASH ->
                    YoutubeOtfDashManifestCreator.fromOtfStreamingUrl(stream.content, itag, info.duration)
                stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP ->
                    YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(
                        stream.content, itag, info.duration,
                    )
                else -> return null
            }
            Track(stream.content, manifest)
        } catch (_: CreationException) {
            progressive(stream)
        }
    }

    private fun progressive(stream: Stream): Track? =
        if (stream.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP) Track(stream.content) else null
}
