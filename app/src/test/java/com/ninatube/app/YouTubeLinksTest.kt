package com.ninatube.app

import com.ninatube.app.data.YouTubeLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeLinksTest {
    private val expected = "https://www.youtube.com/watch?v=aqz-KE-bpKQ"

    @Test
    fun `reconnait toutes les formes de lien`() {
        listOf(
            "https://www.youtube.com/watch?v=aqz-KE-bpKQ",
            "http://m.youtube.com/watch?app=desktop&v=aqz-KE-bpKQ&t=12s",
            "https://youtu.be/aqz-KE-bpKQ?si=abcdef",
            "youtu.be/aqz-KE-bpKQ",
            "https://www.youtube.com/shorts/aqz-KE-bpKQ",
            "https://youtube.com/live/aqz-KE-bpKQ?feature=share",
            "https://www.youtube-nocookie.com/embed/aqz-KE-bpKQ",
            "https://music.youtube.com/watch?v=aqz-KE-bpKQ",
            "Regarde ça : https://youtu.be/aqz-KE-bpKQ, c'est bien",
        ).forEach { assertEquals(it, expected, YouTubeLinks.findVideo(it)) }
    }

    @Test
    fun `ignore ce qui n'est pas une video`() {
        listOf(
            null, "", "big buck bunny", "https://www.youtube.com/@Blender", "https://www.youtube.com/watch?list=PL123",
            "https://example.com/watch?v=aqz-KE-bpKQ", "https://notyoutube.com/watch?v=aqz-KE-bpKQ",
        ).forEach { assertNull(it, YouTubeLinks.findVideo(it)) }
        assertTrue(YouTubeLinks.isYouTubeLink("https://www.youtube.com/@Blender"))
    }
}
