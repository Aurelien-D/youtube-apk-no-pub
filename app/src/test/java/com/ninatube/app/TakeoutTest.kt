package com.ninatube.app

import com.ninatube.app.data.ChannelRef
import com.ninatube.app.data.Takeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class TakeoutTest {
    private val id = "UCSMOQeBJ2RAnuFungnQOxLg"
    private val json = """[
        {"header":"YouTube","title":"Vous avez regardé Le chat & l'eau","titleUrl":"https://www.youtube.com/watch?v\u003daqz-KE-bpKQ",
         "subtitles":[{"name":"Chats","url":"https://www.youtube.com/channel/$id"}],"time":"2026-11-02T18:03:21.123Z","products":["YouTube"]},
        {"header":"YouTube","title":"Watched Une pub","titleUrl":"https://www.youtube.com/watch?v=x-IFZHHKrW8",
         "details":[{"name":"From Google Ads"}],"time":"2026-11-02T18:00:00Z"},
        {"header":"YouTube","title":"Vous avez regardé une vidéo qui a été supprimée","time":"2026-11-01T18:00:00Z"}
    ]"""
    private val html = "<html><body><div class=\"outer-cell x\"><p>YouTube</p>Vous avez regardé\u00a0" +
        "<a href=\"https://www.youtube.com/watch?v=aqz-KE-bpKQ\">Le chat &amp; l&#39;eau</a><br>" +
        "<a href=\"https://www.youtube.com/channel/$id\">Chats</a><br>2 nov. 2026, 19:03:21 CET</div>" +
        "<div class=\"outer-cell x\">Vous avez regardé <a href=\"https://www.youtube.com/watch?v=x-IFZHHKrW8\">Pub</a><br>" +
        "<b>Détails :</b><br>&emsp;Provenant de Google Ads<br></div>" +
        "<div class=\"outer-cell x\">Vous avez recherché <a href=\"https://www.youtube.com/results?search_query=chat\">chat</a></div>"
    private val csv = "ID des chaînes,URL des chaînes,Titres des chaînes\n$id,http://www.youtube.com/channel/$id,\"Chats, et \"\"amis\"\"\"\n"

    private fun read(text: String) = Takeout.read(text.byteInputStream())

    @Test
    fun `l'historique est lu dans les deux formats, sans les publicites`() {
        listOf(json, html).forEach { file ->
            val watched = read(file).history.single()
            assertEquals("Le chat & l'eau", watched.video.title)
            assertEquals("https://www.youtube.com/watch?v=aqz-KE-bpKQ", watched.video.url)
            assertEquals("Chats", watched.video.channel)
            assertEquals("https://www.youtube.com/channel/$id", watched.video.channelUrl)
        }
        assertEquals(1_793_642_601_123, read(json).history.single().watchedAt)
    }

    @Test
    fun `l'archive entiere est acceptee`() {
        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use {
            mapOf("historique.html" to html, "abonnements.csv" to csv, "video.mp4" to "[", "vide.json" to "").forEach { (name, text) ->
                it.putNextEntry(ZipEntry("Takeout/YouTube et YouTube Music/$name"))
                it.write(text.toByteArray())
            }
        }
        val data = Takeout.read(zip.toByteArray().inputStream())
        assertEquals(1, data.history.size)
        assertEquals(listOf(ChannelRef("https://www.youtube.com/channel/$id", "Chats, et \"amis\"", null)), data.subscriptions)
    }

    @Test
    fun `un autre fichier ne donne rien, sans planter`() {
        listOf("", "bonjour, ceci, n'est rien", "[1, 2", "[{\"title\": 3}", "\u0000\u0001\u0002", "<p>page</p>").forEach {
            assertEquals(it, 0, read(it).run { history.size + subscriptions.size })
        }
    }
}
