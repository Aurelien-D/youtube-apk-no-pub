package com.ninatube.app.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player

/** Enregistre où en est la lecture : toutes les dix secondes, à la pause et au changement de vidéo. */
class ProgressSaver(private val player: Player, private val save: (url: String, positionMs: Long) -> Unit) : Player.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            saveCurrent()
            handler.postDelayed(this, 10_000)
        }
    }

    init {
        player.addListener(this)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        handler.removeCallbacks(tick)
        if (isPlaying) handler.postDelayed(tick, 10_000) else saveCurrent()
    }

    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        val previous = old.mediaItem ?: return
        if (reason == Player.DISCONTINUITY_REASON_REMOVE && previous.mediaId != new.mediaItem?.mediaId) {
            save(previous.mediaId, old.positionMs)
        }
    }

    fun release() {
        saveCurrent()
        handler.removeCallbacks(tick)
        player.removeListener(this)
    }

    private fun saveCurrent() {
        val item = player.currentMediaItem ?: return
        if (!player.isCurrentMediaItemLive) save(item.mediaId, player.currentPosition)
    }
}
