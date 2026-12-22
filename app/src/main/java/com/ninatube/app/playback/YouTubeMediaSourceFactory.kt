package com.ninatube.app.playback

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.drm.DrmSessionManagerProvider
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import com.ninatube.app.data.PlayableSource
import com.ninatube.app.data.Track

/** Construit la source de lecture à partir du [PlayableSource] transporté par le [MediaItem]. */
@OptIn(UnstableApi::class)
class YouTubeMediaSourceFactory : MediaSource.Factory {
    private val dataSource = YouTubeDataSource.factory()
    private val dash = DashMediaSource.Factory(dataSource)
    private val progressive = ProgressiveMediaSource.Factory(dataSource)
    private val hls = HlsMediaSource.Factory(YouTubeDataSource.hlsFactory())

    override fun createMediaSource(mediaItem: MediaItem): MediaSource =
        when (val source = PlayableSource.fromBundle(mediaItem.requestMetadata.extras)) {
            is PlayableSource.Hls -> hls.createMediaSource(mediaItem.withUri(source.url))
            is PlayableSource.Tracks -> {
                val video = source.video.toMediaSource(mediaItem)
                val audio = source.audio?.toMediaSource(mediaItem)
                if (audio == null) video else MergingMediaSource(true, true, video, audio)
            }
            null -> error("MediaItem sans source : ${mediaItem.mediaId}")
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
