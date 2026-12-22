package com.ninatube.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ninatube.app.MainActivity
import com.ninatube.app.NinaTubeApp
import com.ninatube.app.R

/** Porte le lecteur, pour que le son continue écran éteint ou application en arrière-plan. */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var progressSaver: ProgressSaver? = null

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this, YouTubeMediaSourceFactory(this))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        SegmentSkipper(player) {
            Toast.makeText(this, R.string.segment_skipped, Toast.LENGTH_SHORT).show()
        }
        val app = application as NinaTubeApp
        progressSaver = ProgressSaver(player) { url, position ->
            if (app.settings.state.value.keepHistory) app.library.savePosition(url, position)
        }
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(Callback())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        progressSaver?.release()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private inner class Callback : MediaSession.Callback {
        /** Le service est exporté pour le système : les autres applications n'y ont pas accès. */
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo) =
            if (controller.packageName == packageName || controller.isTrusted) {
                super.onConnect(session, controller)
            } else {
                MediaSession.ConnectionResult.reject()
            }

        /** La source est lue dans les extras par [YouTubeMediaSourceFactory], rien à résoudre ici. */
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ): ListenableFuture<List<MediaItem>> = Futures.immediateFuture(mediaItems)
    }
}
