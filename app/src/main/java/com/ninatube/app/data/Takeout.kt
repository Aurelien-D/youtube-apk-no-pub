package com.ninatube.app.data

import android.util.JsonReader
import android.util.JsonToken
import android.util.MalformedJsonException
import androidx.core.text.HtmlCompat
import java.io.BufferedInputStream
import java.io.EOFException
import java.io.FilterInputStream
import java.io.InputStream
import java.time.Instant
import java.time.format.DateTimeParseException
import java.util.Scanner
import java.util.zip.ZipInputStream

/** [watchedAt] est null quand le fichier ne donne qu'une date en toutes lettres, propre à chaque langue. */
data class WatchedVideo(val video: VideoItem, val watchedAt: Long?)

/** [history] va de la vidéo la plus récente à la plus ancienne. */
data class TakeoutData(val history: List<WatchedVideo>, val subscriptions: List<ChannelRef>)

/**
 * Lit un export Google Takeout de YouTube : l'archive ZIP entière, ou un de ses fichiers. Les noms de
 * fichiers et de colonnes changent selon la langue du compte : seul le contenu est donc examiné.
 */
object Takeout {
    const val EXPORT_URL = "https://takeout.google.com/takeout/custom/youtube"

    private val link = Regex("""<a href="([^"]+)">(.*?)</a>""", RegexOption.DOT_MATCHES_ALL)
    private val channelId = Regex("UC[A-Za-z0-9_-]{22}")
    private val titlePrefix = Regex("""^(Vous avez regardé|A regardé|Watched)[\s\u00a0]*:?[\s\u00a0]*""")
    /** Google classe aussi les publicités vues dans l'historique. */
    private val htmlAdvert = Regex("""Google Ads\s*<br""")

    fun read(input: InputStream): TakeoutData {
        val history = mutableListOf<WatchedVideo>()
        val subscriptions = mutableListOf<ChannelRef>()

        fun readFile(stream: InputStream) {
            val buffered = BufferedInputStream(stream)
            when (firstCharacter(buffered)) {
                '[' -> readJson(buffered, history)
                '<' -> readHtml(buffered, history)
                else -> readCsv(buffered, subscriptions)
            }
        }

        val buffered = BufferedInputStream(input)
        buffered.mark(2)
        val isZip = buffered.read() == 'P'.code && buffered.read() == 'K'.code
        buffered.reset()
        if (isZip) {
            ZipInputStream(buffered).use { zip ->
                generateSequence { zip.nextEntry }.forEach { entry ->
                    // L'export peut aussi contenir des vidéos : on ne lit que les textes.
                    if (entry.name.substringAfterLast('.').lowercase() in setOf("json", "html", "csv")) {
                        readFile(object : FilterInputStream(zip) {
                            override fun close() = Unit
                        })
                    }
                }
            }
        } else {
            readFile(buffered)
        }
        return TakeoutData(history, subscriptions.distinctBy { it.url })
    }

    private fun firstCharacter(stream: BufferedInputStream): Char? {
        stream.mark(64)
        val start = ByteArray(64)
        val length = stream.read(start)
        stream.reset()
        return if (length <= 0) null else String(start, 0, length).trimStart('\uFEFF', '\uFFFD', ' ', '\n', '\r').firstOrNull()
    }

    private fun readJson(stream: InputStream, history: MutableList<WatchedVideo>) {
        val json = JsonReader(stream.reader())
        try {
            json.beginArray()
            while (json.hasNext()) readJsonEntry(json)?.let(history::add)
        } catch (_: MalformedJsonException) {
            // Fichier d'un autre genre : on garde ce qui a été lu.
        } catch (_: EOFException) {
            // Fichier tronqué : de même.
        } catch (_: IllegalStateException) {
            // Liste d'autre chose que des objets.
        }
    }

    private fun readJsonEntry(json: JsonReader): WatchedVideo? {
        var title = ""
        var url: String? = null
        var channel = ""
        var channelUrl: String? = null
        var time: Long? = null
        var advert = false
        json.beginObject()
        while (json.hasNext()) {
            when (json.nextName()) {
                "title" -> title = json.stringOrSkip().orEmpty()
                "titleUrl" -> url = json.stringOrSkip()
                "time" -> time = json.stringOrSkip()?.let(::parseTime)
                "subtitles" -> json.objects { name, value ->
                    if (name == "name") channel = value else if (name == "url") channelUrl = value
                }
                "details" -> json.objects { _, value -> if ("Google Ads" in value) advert = true }
                else -> json.skipValue()
            }
        }
        json.endObject()
        return if (advert) null else watched(url, title.replace(titlePrefix, ""), channel, channelUrl, time)
    }

    private fun JsonReader.stringOrSkip(): String? =
        if (peek() == JsonToken.STRING) nextString() else null.also { skipValue() }

    private fun JsonReader.objects(onField: (String, String) -> Unit) {
        if (peek() != JsonToken.BEGIN_ARRAY) return skipValue()
        beginArray()
        while (hasNext()) {
            beginObject()
            while (hasNext()) {
                val name = nextName()
                stringOrSkip()?.let { onField(name, it) }
            }
            endObject()
        }
        endArray()
    }

    private fun parseTime(text: String): Long? = try {
        Instant.parse(text).toEpochMilli()
    } catch (_: DateTimeParseException) {
        null
    }

    private fun readHtml(stream: InputStream, history: MutableList<WatchedVideo>) {
        // Le fichier peut peser des dizaines de mégaoctets : il est lu bloc par bloc.
        val blocks = Scanner(stream, "UTF-8").useDelimiter("outer-cell")
        while (blocks.hasNext()) {
            val block = blocks.next()
            if (htmlAdvert.containsMatchIn(block)) continue
            val links = link.findAll(block).take(2).toList()
            val video = links.firstOrNull() ?: continue
            val channel = links.getOrNull(1)
            watched(
                video.groupValues[1].plain(), video.groupValues[2].plain(),
                channel?.groupValues?.get(2)?.plain().orEmpty(), channel?.groupValues?.get(1)?.plain(), null,
            )?.let(history::add)
        }
    }

    private fun String.plain(): String =
        if ('&' in this) HtmlCompat.fromHtml(this, HtmlCompat.FROM_HTML_MODE_LEGACY).toString() else this

    private fun watched(url: String?, title: String, channel: String, channelUrl: String?, time: Long?): WatchedVideo? {
        val id = YouTubeLinks.videoIdOf(url) ?: return null
        // Une vidéo supprimée n'a plus que son adresse pour titre.
        if (title.isBlank() || title.startsWith("http")) return null
        return WatchedVideo(
            VideoItem(
                url = YouTubeLinks.urlOf(id),
                title = title,
                channel = channel,
                thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                durationSeconds = 0,
                viewCount = 0,
                uploadedAt = null,
                isLive = false,
                channelUrl = channelUrl?.let(::channelUrlFrom),
            ),
            time,
        )
    }

    private fun channelUrlFrom(text: String): String? =
        channelId.find(text)?.let { "https://www.youtube.com/channel/${it.value}" }

    /** Colonnes : identifiant, adresse, nom de la chaîne. */
    private fun readCsv(stream: InputStream, subscriptions: MutableList<ChannelRef>) {
        stream.reader().forEachLine { line ->
            val cells = line.split(',', limit = 3)
            if (cells.size == 3 && channelId.matches(cells[0]) && "/channel/" in cells[1]) {
                val name = cells[2].trim().removeSurrounding("\"").replace("\"\"", "\"")
                subscriptions += ChannelRef(channelUrlFrom(cells[0])!!, name, avatarUrl = null)
            }
        }
    }
}
