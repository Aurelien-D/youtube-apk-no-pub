package com.ninatube.app

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.datasource.DataSpec
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.test.core.app.ApplicationProvider
import com.ninatube.app.data.PlayableSource
import com.ninatube.app.data.Segment
import com.ninatube.app.data.Track
import com.ninatube.app.playback.PlaybackSpec
import com.ninatube.app.playback.YouTubeDataSource
import com.ninatube.app.playback.YouTubeMediaSourceFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PlaybackSourceTest {
    private val video = Uri.parse("https://r1.googlevideo.com/videoplayback?id=1")

    @Test
    fun `la plage d'octets passe dans l'adresse`() {
        val spec = YouTubeDataSource.resolve(DataSpec(video, 1000, 500))
        assertEquals("$video&range=1000-1499", spec.uri.toString())
        assertEquals(DataSpec.HTTP_METHOD_POST, spec.httpMethod)
        assertEquals(0, spec.position)
        assertEquals(C.LENGTH_UNSET.toLong(), spec.length)
    }

    @Test
    fun `une plage sans fin reste ouverte et les autres adresses sont intactes`() {
        assertEquals("$video&range=42-", YouTubeDataSource.resolve(DataSpec(video, 42, C.LENGTH_UNSET.toLong())).uri.toString())
        val other = DataSpec(Uri.parse("https://example.com/a"), 1, 2)
        assertSame(other, YouTubeDataSource.resolve(other))
    }

    @Test
    fun `la source survit au passage vers le service`() {
        listOf(
            PlayableSource.Hls("https://h"),
            PlayableSource.Tracks(Track("v", "<MPD/>"), Track("a", null)),
            PlayableSource.Tracks(Track("v"), null),
        ).forEach {
            val spec = PlaybackSpec(it, "/tmp/a.ttml", listOf(Segment(0, 5_000), Segment(9_000, 12_000)))
            assertEquals(spec, PlaybackSpec.fromBundle(spec.toBundle()))
            assertEquals(PlaybackSpec(it), PlaybackSpec.fromBundle(PlaybackSpec(it).toBundle()))
        }
        assertNull(PlaybackSpec.fromBundle(null))
    }

    @Test
    fun `image et son separes sont fusionnes`() {
        fun create(source: PlayableSource) = YouTubeMediaSourceFactory(ApplicationProvider.getApplicationContext()).createMediaSource(
            MediaItem.Builder().setMediaId("id")
                .setRequestMetadata(MediaItem.RequestMetadata.Builder().setExtras(source.toBundle()).build()).build(),
        )
        assertTrue(create(PlayableSource.Tracks(Track("$video"), Track("$video"))) is MergingMediaSource)
        assertTrue(create(PlayableSource.Tracks(Track("$video"), null)) is ProgressiveMediaSource)
    }
}
