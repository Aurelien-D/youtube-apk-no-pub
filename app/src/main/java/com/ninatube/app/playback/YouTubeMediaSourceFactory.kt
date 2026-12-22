package com.ninatube.app.playback

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.annotation.VisibleForTesting
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleExtractor
import com.ninatube.app.data.PlayableSource
import com.ninatube.app.data.Track
import java.io.File

/** Construit la source de lecture à partir du [PlaybackSpec] transporté par le [MediaItem]. */
@OptIn(UnstableApi::class)
class YouTubeMediaSourceFactory(context: Context) : MediaSource.Factory {
    private val dataSource = YouTubeDataSource.factory()
    private val dash = DashMediaSource.Factory(dataSource)
    private val progressive = ProgressiveMediaSource.Factory(dataSource)
    private val hls = HlsMediaSource.Factory(YouTubeDataSource.hlsFactory())

    private val subtitleFormat = Format.Builder()
        .setSampleMimeType(MimeTypes.APPLICATION_TTML)
        .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
        .build()
    private val subtitles = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(context), ExtractorsFactory {
        arrayOf(SubtitleExtractor(DefaultSubtitleParserFactory().create(subtitleFormat), subtitleFormat))
    })

    override fun createMediaSource(mediaItem: MediaItem): MediaSource {
        val spec = PlaybackSpec.fromBundle(mediaItem.requestMetadata.extras)
            ?: error("MediaItem sans source : ${mediaItem.mediaId}")
        val main = createMainSource(mediaItem, spec.source)
        return if (spec.subtitlePath == null) main else withSubtitles(main, mediaItem, spec.subtitlePath)
    }

    @VisibleForTesting
    internal fun withSubtitles(main: MediaSource, item: MediaItem, path: String): MediaSource =
        MergingMediaSource(main, subtitles.createMediaSource(item.withUri(Uri.fromFile(File(path)).toString())))

    private fun createMainSource(mediaItem: MediaItem, source: PlayableSource): MediaSource =
        when (source) {
            is PlayableSource.Hls -> hls.createMediaSource(mediaItem.withUri(source.url))
            is PlayableSource.Tracks -> {
                val video = source.video.toMediaSource(mediaItem)
                val audio = source.audio?.toMediaSource(mediaItem)
                if (audio == null) video else MergingMediaSource(true, true, video, audio)
            }
        }

    private fun Track.toMediaSource(item: MediaItem): MediaSource {
        val withUri = item.withUri(url)
        if (dashManifest == null) return progressive.createMediaSource(withUri)
        val manifest = DashManifestParser().parse(Uri.parse(url), dashManifest.byteInputStream())
        return dash.createMediaSource(manifest, withUri)
    }

    private fun MediaItem.withUri(uri: String) = buildUpon().setUri(uri).build()

    override fun getSupportedTypes() = intArrayOf(C.CONTENT_TYPE_DASH, C.CONTENT_TYPE_HLS, C.CONTENT_TYPE_OTHER)

    /** Sans objet : aucun contenu protégé n'est lu. */
    override fun setDrmSessionManagerProvider(provider: DrmSessionManagerProvider) = this

    override fun setLoadErrorHandlingPolicy(policy: LoadErrorHandlingPolicy) = apply {
        dash.setLoadErrorHandlingPolicy(policy)
        progressive.setLoadErrorHandlingPolicy(policy)
        hls.setLoadErrorHandlingPolicy(policy)
    }
}
