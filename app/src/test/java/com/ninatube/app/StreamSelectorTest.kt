package com.ninatube.app

import com.ninatube.app.data.OkHttpDownloader
import com.ninatube.app.data.PlayableSource
import com.ninatube.app.data.Quality
import com.ninatube.app.data.StreamSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream

class StreamSelectorTest {
    private fun info(type: StreamType = StreamType.VIDEO_STREAM) =
        StreamInfo(0, "u", "u", type, "id", "Titre", 0).apply {
            audioStreams = emptyList()
            videoStreams = emptyList()
            videoOnlyStreams = emptyList()
            hlsUrl = ""
        }

    private fun video(resolution: String, only: Boolean = true) = VideoStream.Builder()
        .setId(resolution).setContent("https://v/$resolution", true).setIsVideoOnly(only)
        .setResolution(resolution).setMediaFormat(MediaFormat.MPEG_4).build()

    private fun audio(id: String, bitrate: Int, type: AudioTrackType? = null) = AudioStream.Builder()
        .setId(id).setContent("https://a/$id", true).setAverageBitrate(bitrate)
        .setMediaFormat(MediaFormat.M4A).setAudioTrackType(type).build()

    @Test
    fun `associe chaque definition a la meilleure piste audio`() {
        val qualities = StreamSelector.qualities(info().apply {
            videoOnlyStreams = listOf(video("360p"), video("1080p"), video("720p"))
            audioStreams = listOf(audio("basse", 48), audio("haute", 128))
        })
        assertEquals(listOf("1080p", "720p", "360p"), qualities.map { it.label })
        val source = qualities.first().source as PlayableSource.Tracks
        assertEquals("https://v/1080p", source.video.url)
        assertEquals("https://a/haute", source.audio?.url)
    }

    @Test
    fun `prefere la langue originale au doublage`() {
        val streams = listOf(audio("doublage", 160, AudioTrackType.DUBBED), audio("vo", 128, AudioTrackType.ORIGINAL))
        assertEquals("vo", StreamSelector.bestAudio(streams)?.id)
    }

    @Test
    fun `se replie sur un flux deja mixe puis sur HLS`() {
        val muxed = StreamSelector.qualities(info().apply { videoStreams = listOf(video("360p", only = false)) }).single()
        assertNull((muxed.source as PlayableSource.Tracks).audio)
        val hls = StreamSelector.qualities(info().apply { hlsUrl = "https://h" }).single()
        assertEquals(PlayableSource.Hls("https://h"), hls.source)
        assertTrue(StreamSelector.qualities(info()).isEmpty())
    }

    @Test
    fun `un direct utilise toujours HLS`() {
        val live = info(StreamType.LIVE_STREAM).apply {
            hlsUrl = "https://h"
            videoOnlyStreams = listOf(video("1080p"))
            audioStreams = listOf(audio("a", 128))
        }
        assertEquals(PlayableSource.Hls("https://h"), StreamSelector.qualities(live).single().source)
    }

    @Test
    fun `qualite par defaut limitee par le reseau`() {
        val list = listOf(2160, 1080, 720, 360).map { Quality("${it}p", it, PlayableSource.Hls("")) }
        assertEquals(1080, StreamSelector.default(list, 1080).height)
        assertEquals(720, StreamSelector.default(list, 720).height)
        assertEquals(360, StreamSelector.default(list, 144).height)
    }

    @Test
    fun `distingue le blocage anti-robot d'un simple refus`() {
        assertTrue(OkHttpDownloader.isBotCheck(429, ""))
        assertTrue(OkHttpDownloader.isBotCheck(403, "<html><head><title>Sorry...</title>"))
        assertFalse(OkHttpDownloader.isBotCheck(403, "{\"error\":{}}"))
    }
}
