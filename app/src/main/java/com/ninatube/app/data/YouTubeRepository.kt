package com.ninatube.app.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

class YouTubeRepository : VideoRepository {

    private val youtube get() = ServiceList.YouTube

    private data class CategoryToken(val url: String, val page: Page) : PageToken
    private data class SearchToken(val handler: SearchQueryHandler, val page: Page) : PageToken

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
        )
    }

    private suspend fun <T> io(block: () -> T): T = runInterruptible(Dispatchers.IO, block)

    private fun <T : InfoItem> InfoItemsPage<T>.toVideoPage(token: (Page) -> PageToken) =
        VideoPage(items.toVideoItems(), nextPage.toToken(token))

    private fun Page?.toToken(create: (Page) -> PageToken): PageToken? =
        this?.takeIf { Page.isValid(it) }?.let(create)

    private fun List<InfoItem>.toVideoItems(): List<VideoItem> =
        filterIsInstance<StreamInfoItem>().map {
            VideoItem(
                url = it.url,
                title = it.name,
                channel = it.uploaderName.orEmpty(),
                thumbnailUrl = it.thumbnails.best(),
                durationSeconds = it.duration,
                viewCount = it.viewCount,
                uploadedAt = it.textualUploadDate,
                isLive = it.streamType.isLive(),
            )
        }

    private fun StreamType.isLive() = this == StreamType.LIVE_STREAM || this == StreamType.AUDIO_LIVE_STREAM

    /** La plus grande image sans dépasser ce qu'un téléphone affiche utilement. */
    private fun List<Image>.best(): String? =
        (filter { it.width <= 1280 }.ifEmpty { this }).maxByOrNull { it.width }?.url
}
