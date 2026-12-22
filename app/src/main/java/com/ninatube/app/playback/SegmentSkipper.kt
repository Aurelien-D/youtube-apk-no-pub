package com.ninatube.app.playback

import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.PlayerMessage

/**
 * Saute les passages indiqués par le [PlaybackSpec] de la vidéo en cours. Le saut n'a lieu que si la
 * lecture arrive au début du passage : se placer soi-même au milieu permet de le regarder.
 */
@OptIn(UnstableApi::class)
class SegmentSkipper(private val player: ExoPlayer, private val onSkipped: () -> Unit) : Player.Listener {
    private var pending = emptyList<PlayerMessage>()

    init {
        player.addListener(this)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        pending.forEach { it.cancel() }
        val segments = PlaybackSpec.fromBundle(mediaItem?.requestMetadata?.extras)?.segments.orEmpty()
        pending = segments.map { segment ->
            player.createMessage { _, _ ->
                val duration = player.duration
                player.seekTo(if (duration == C.TIME_UNSET) segment.endMs else minOf(segment.endMs, duration))
                onSkipped()
            }
                .setLooper(Looper.getMainLooper())
                .setPosition(segment.startMs)
                .setDeleteAfterDelivery(false)
                .send()
        }
    }
}
