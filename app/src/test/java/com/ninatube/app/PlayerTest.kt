package com.ninatube.app

import android.app.Application
import android.os.Looper
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer
import androidx.media3.test.utils.FakeRenderer
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.media3.test.utils.robolectric.TestPlayerRunHelper
import androidx.media3.common.C
import androidx.test.core.app.ApplicationProvider
import com.ninatube.app.data.PlayableSource
import com.ninatube.app.data.Segment
import com.ninatube.app.playback.PlaybackSpec
import com.ninatube.app.playback.ProgressSaver
import com.ninatube.app.playback.SegmentSkipper
import com.ninatube.app.playback.YouTubeMediaSourceFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Fait tourner un vrai ExoPlayer, en temps accéléré, sur vingt secondes de silence. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class PlayerTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private var player: ExoPlayer? = null

    @After
    fun tearDown() {
        player?.release()
    }

    /** ExoPlayer s'arrête une milliseconde avant la fin. */
    private fun seconds(ms: Long) = (ms + 500) / 1000

    private fun mediaItem(vararg segments: Segment) = MediaItem.Builder().setMediaId("video").setRequestMetadata(
        MediaItem.RequestMetadata.Builder()
            .setExtras(PlaybackSpec(PlayableSource.Hls("x"), segments = segments.toList()).toBundle()).build(),
    ).build()

    private fun silence(item: MediaItem): MediaSource =
        SilenceMediaSource.Factory().setDurationUs(20_000_000).createMediaSource().apply { updateMediaItem(item) }

    /** Les sauts effectués, sous la forme (départ, arrivée) en secondes. */
    private fun skips(startMs: Long, vararg segments: Segment): List<Pair<Long, Long>> {
        val jumps = mutableListOf<Pair<Long, Long>>()
        var announced = 0
        val player = TestExoPlayerBuilder(context).build().also { this.player = it }
        SegmentSkipper(player) { announced++ }
        player.setMediaSource(silence(mediaItem(*segments)), startMs)
        player.addListener(object : Player.Listener {
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) jumps += seconds(old.positionMs) to seconds(new.positionMs)
            }
        })
        player.prepare()
        player.play()
        TestPlayerRunHelper.run(player).untilState(Player.STATE_ENDED)
        assertEquals(jumps.size, announced)
        return jumps
    }

    @Test
    fun `saute chaque passage, meme au tout debut`() =
        assertEquals(listOf(0L to 3L, 8L to 12L), skips(0, Segment(0, 3_000), Segment(8_000, 12_000)))

    @Test
    fun `un passage qui depasse la fin termine la video`() =
        assertEquals(listOf(15L to 20L), skips(0, Segment(15_000, 25_000)))

    @Test
    fun `ne saute pas si on commence au milieu du passage`() =
        assertEquals(emptyList<Pair<Long, Long>>(), skips(9_000, Segment(8_000, 12_000)))

    @Test
    fun `enregistre la position a la pause`() {
        val saved = mutableListOf<Pair<String, Long>>()
        val player = TestExoPlayerBuilder(context).build().also { this.player = it }
        val saver = ProgressSaver(player) { url, position -> saved += url to seconds(position) }
        player.setMediaSource(silence(mediaItem()))
        player.prepare()
        player.play()
        TestPlayerRunHelper.run(player).untilPosition(0, 7_000)
        player.pause()
        TestPlayerRunHelper.run(player).untilPendingCommandsAreFullyHandled()
        assertEquals("video" to 7L, saved.last())
        saver.release()
    }

    @Test
    fun `affiche les sous-titres TTML`() {
        val file = File(context.cacheDir, "test.ttml").apply {
            writeText(
                """<?xml version="1.0" encoding="utf-8" ?><tt xml:lang="fr" xmlns="http://www.w3.org/ns/ttml"><body><div>
                <p begin="00:00:01.000" end="00:00:03.000">Bonjour Nina</p>
                <p begin="00:00:05.000" end="00:00:07.000">Miaou</p></div></body></tt>""",
            )
        }
        val shown = mutableListOf<String>()
        val output = object : TextOutput {
            @Deprecated("Remplacé par CueGroup")
            override fun onCues(cues: List<Cue>) = Unit
            override fun onCues(cueGroup: CueGroup) {
                cueGroup.cues.forEach { shown += it.text.toString() }
            }
        }
        val player = TestExoPlayerBuilder(context)
            .setRenderers(FakeRenderer(C.TRACK_TYPE_AUDIO), TextRenderer(output, Looper.getMainLooper()))
            .build().also { this.player = it }
        val item = mediaItem()
        player.setMediaSource(YouTubeMediaSourceFactory(context).withSubtitles(silence(item), item, file.path))
        player.prepare()
        player.play()
        TestPlayerRunHelper.run(player).untilState(Player.STATE_ENDED)
        assertTrue("$shown", shown.distinct() == listOf("Bonjour Nina", "Miaou"))
    }
}
