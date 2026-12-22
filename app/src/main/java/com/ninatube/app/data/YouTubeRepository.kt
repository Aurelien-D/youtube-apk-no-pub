package com.ninatube.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabs
import org.schabi.newpipe.extractor.feed.FeedInfo
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import java.io.File
import java.io.IOException

class YouTubeRepository(
    private val subtitleDirectory: File,
    private val hideShorts: () -> Boolean,
) : VideoRepository {

    private val youtube get() = ServiceList.YouTube

    private data class CategoryToken(val url: String, val page: Page) : PageToken
    private data class SearchToken(val handler: SearchQueryHandler, val page: Page) : PageToken
    private data class ChannelToken(val tab: ListLinkHandler, val page: Page, val channel: ChannelRef) : PageToken

    override suspend fun category(category: Category): VideoPage = io {
        val extractor = youtube.kioskList.getExtractorById(category.id, null)
        extractor.fetchPage()
        val info = KioskInfo.getInfo(extractor)
        VideoPage(info.relatedItems.toVideoItems(), info.nextPage.toToken { CategoryToken(info.url, it) })
    }

    override suspend fun search(query: String): VideoPage = io {
        val handler = youtube.searchQHFactory
            .fromQuery(query, listOf(YoutubeSearchQueryHandlerFactory.VIDEOS), "")
        val info = SearchInfo.getInfo(youtube, handler)
        VideoPage(info.relatedItems.toVideoItems(), info.nextPage.toToken { SearchToken(handler, it) })
    }

    override suspend fun more(token: PageToken): VideoPage = io {
        when (token) {
            is CategoryToken -> KioskInfo.getMoreItems(youtube, token.url, token.page)
                .toVideoPage { token.copy(page = it) }
            is SearchToken -> SearchInfo.getMoreItems(youtube, token.handler, token.page)
                .toVideoPage { token.copy(page = it) }
            is ChannelToken -> ChannelTabInfo.getMoreItems(youtube, token.tab, token.page)
                .toVideoPage { token.copy(page = it) }
                .from(token.channel)
            else -> error("Jeton de page inconnu : $token")
        }
    }

    override suspend fun suggestions(query: String): List<String> = io {
        youtube.suggestionExtractor.suggestionList(query)
    }

    override suspend fun details(url: String): VideoDetails = io {
        val info = StreamInfo.getInfo(youtube, url)
        val qualities = StreamSelector.qualities(info)
        if (qualities.isEmpty()) throw NoPlayableStreamException()
        VideoDetails(
            url = info.url,
            title = info.name,
            channel = info.uploaderName.orEmpty(),
            thumbnailUrl = info.thumbnails.best(),
            viewCount = info.viewCount,
            uploadedAt = info.textualUploadDate,
            description = info.description?.content.orEmpty(),
            isLive = info.streamType.isLive(),
            qualities = qualities,
            related = info.relatedItems.toVideoItems(),
            durationSeconds = info.duration,
            channelRef = info.uploaderUrl?.takeIf { it.isNotEmpty() }
                ?.let { ChannelRef(it, info.uploaderName.orEmpty(), info.uploaderAvatars.best()) },
            subtitles = info.subtitles.map { Subtitle(it.label(), it.languageTag, it.content) },
        )
    }

    override suspend fun channel(url: String): Channel = io {
        val info = ChannelInfo.getInfo(youtube, url)
        val ref = ChannelRef(info.url, info.name, info.avatars.best())
        val tab = info.tabs.firstOrNull { ChannelTabs.VIDEOS in it.contentFilters }
        val videos = if (tab == null) VideoPage(emptyList(), null) else {
            val page = ChannelTabInfo.getInfo(youtube, tab)
            VideoPage(page.relatedItems.toVideoItems(), page.nextPage.toToken { ChannelToken(tab, it, ref) }).from(ref)
        }
        Channel(ref, info.subscriberCount, videos)
    }

    override suspend fun latest(channel: ChannelRef): List<VideoItem> = io {
        FeedInfo.getInfo(youtube, channel.url).relatedItems.shown().map {
            // Ce flux donne une date brute : l'interface la met en forme à partir de publishedAt.
            it.toVideoItem().copy(uploadedAt = null, publishedAt = it.uploadDate?.instant?.toEpochMilli())
        }
    }

    override suspend fun subtitleFile(subtitle: Subtitle): File = io {
        val content = NewPipe.getDownloader().get(subtitle.url).ensureSuccessResponseCode().responseBody()
        // YouTube répond parfois une page vide au lieu d'une erreur.
        if (content.isBlank()) throw IOException("Sous-titres vides")
        subtitleDirectory.deleteRecursively()
        subtitleDirectory.mkdirs()
        File(subtitleDirectory, "${subtitle.url.hashCode()}.ttml").apply { writeText(content) }
    }

    private fun SubtitlesStream.label() = if (isAutoGenerated) "$displayLanguageName (auto)" else displayLanguageName

    /** Les vidéos d'une page de chaîne ne rappellent pas le nom de cette chaîne. */
    private fun VideoPage.from(channel: ChannelRef) =
        copy(items = items.map { it.copy(channel = channel.name, channelUrl = channel.url) })

    private suspend fun <T> io(block: () -> T): T = runInterruptible(Dispatchers.IO, block)

    private fun <T : InfoItem> InfoItemsPage<T>.toVideoPage(token: (Page) -> PageToken) =
        VideoPage(items.toVideoItems(), nextPage.toToken(token))

    private fun Page?.toToken(create: (Page) -> PageToken): PageToken? =
        this?.takeIf { Page.isValid(it) }?.let(create)

    private fun List<InfoItem>.toVideoItems(): List<VideoItem> =
        shown().map { it.toVideoItem() }

    private fun List<InfoItem>.shown(): List<StreamInfoItem> {
        val hide = hideShorts()
        return filterIsInstance<StreamInfoItem>().filterNot { hide && (it.isShortFormContent || "/shorts/" in it.url) }
    }

    private fun StreamInfoItem.toVideoItem() = VideoItem(
        // Une même vidéo doit toujours avoir la même adresse : c'est sa clé dans la bibliothèque.
        url = YouTubeLinks.findVideo(url) ?: url,
        title = name,
        channel = uploaderName.orEmpty(),
        thumbnailUrl = thumbnails.best(),
        durationSeconds = duration,
        viewCount = viewCount,
        uploadedAt = textualUploadDate,
        isLive = streamType.isLive(),
        channelUrl = uploaderUrl?.takeIf { it.isNotEmpty() },
    )

    private fun StreamType.isLive() = this == StreamType.LIVE_STREAM || this == StreamType.AUDIO_LIVE_STREAM

    /** La plus grande image sans dépasser ce qu'un téléphone affiche utilement. */
    private fun List<Image>.best(): String? =
        (filter { it.width <= 1280 }.ifEmpty { this }).maxByOrNull { it.width }?.url
}
