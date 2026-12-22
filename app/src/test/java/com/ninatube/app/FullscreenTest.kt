package com.ninatube.app

import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.ui.PlayerView
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ninatube.app.ui.VideoSurface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Place de l'image à l'écran, pour des vidéos de plusieurs formats. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "fr-w891dp-h411dp-land-mdpi")
class FullscreenTest {
    @get:Rule
    val compose = createComposeRule()

    private class VideoPlayer(private val size: VideoSize) : SimpleBasePlayer(Looper.getMainLooper()) {
        private val video = Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup(Format.Builder().setSampleMimeType(MimeTypes.VIDEO_H264).build()),
                    false, intArrayOf(C.FORMAT_HANDLED), booleanArrayOf(true),
                ),
            ),
        )

        override fun getState(): State = State.Builder()
            .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
            .setPlaylist(ImmutableList.of(MediaItemData.Builder("v").setMediaItem(MediaItem.fromUri("https://v")).setTracks(video).build()))
            .setPlaybackState(Player.STATE_READY).setPlayWhenReady(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setVideoSize(size).build()

        override fun handleSetVideoOutput(videoOutput: Any): ListenableFuture<*> = Futures.immediateVoidFuture()
        override fun handleClearVideoOutput(videoOutput: Any?): ListenableFuture<*> = Futures.immediateVoidFuture()
    }

    private lateinit var root: View
    private var player by mutableStateOf<Player?>(null)

    private fun <T : View> find(type: Class<T>, view: View = root.rootView): T? =
        if (type.isInstance(view)) type.cast(view)
        else (view as? ViewGroup)?.let { group -> (0 until group.childCount).firstNotNullOfOrNull { find(type, group.getChildAt(it)) } }

    private fun showSurface() = compose.setContent {
        root = LocalView.current
        // Boutons masqués, comme quelques secondes après le début de la vidéo.
        VideoSurface(player, controls = false, fullscreen = true, {}, Modifier.fillMaxSize())
    }

    private fun imageOf(width: Int, height: Int): Rect {
        compose.runOnUiThread { player = VideoPlayer(VideoSize(width, height)) }
        compose.waitForIdle()
        val frame = find(PlayerView::class.java)!!.findViewById<View>(androidx.media3.ui.R.id.exo_content_frame)
        val corner = IntArray(2).also(frame::getLocationInWindow)
        return Rect(corner[0], corner[1], corner[0] + frame.width, corner[1] + frame.height)
    }

    @Test
    fun `l'image est centree et aussi grande que possible, quel que soit le format`() {
        showSurface()
        listOf(1920 to 1080, 1440 to 1080, 2560 to 1080, 1080 to 1920, 1080 to 1080).forEach { (width, height) ->
            val image = imageOf(width, height)
            val format = "$width x $height : $image"
            assertEquals(format, 891f / 2, image.exactCenterX(), 1f)
            assertEquals(format, 411f / 2, image.exactCenterY(), 1f)
            assertEquals(format, width.toFloat() / height, image.width().toFloat() / image.height(), 0.02f)
            assertTrue(format, image.width() >= 890 || image.height() >= 410)
        }
    }
}
