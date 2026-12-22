package com.ninatube.app

import com.ninatube.app.data.Segment
import com.ninatube.app.data.SponsorBlock
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class SegmentsTest {
    @Test
    fun `n'envoie que le debut de l'empreinte`() = assertEquals("671e", SponsorBlock.hashPrefix("aqz-KE-bpKQ"))

    @Test
    fun `ne garde que les passages de la bonne video`() {
        val json = """[
            {"videoID":"autre","segments":[{"segment":[0,99]}]},
            {"videoID":"bonne","segments":[{"segment":[60.5,90]},{"segment":[0,17.329844]}]}
        ]"""
        assertEquals(listOf(Segment(0, 17_329), Segment(60_500, 90_000)), SponsorBlock.parse(json, "bonne"))
        assertEquals(emptyList<Segment>(), SponsorBlock.parse(json, "absente"))
    }

    @Test
    fun `reunit les passages qui se touchent`() = assertEquals(
        listOf(Segment(0, 30_000), Segment(50_000, 60_000)),
        SponsorBlock.merge(
            listOf(Segment(50_000, 60_000), Segment(10_000, 30_000), Segment(0, 12_000), Segment(80_000, 80_200)),
        ),
    )
}
