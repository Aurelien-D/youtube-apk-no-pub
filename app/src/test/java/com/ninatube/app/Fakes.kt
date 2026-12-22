package com.ninatube.app

import com.ninatube.app.data.Category
import com.ninatube.app.data.PageToken
import com.ninatube.app.data.PlayableSource
import com.ninatube.app.data.Quality
import com.ninatube.app.data.VideoDetails
import com.ninatube.app.data.VideoItem
import com.ninatube.app.data.VideoPage
import com.ninatube.app.data.VideoRepository

object Token : PageToken

fun item(n: Int, live: Boolean = false) = VideoItem(
    url = "https://www.youtube.com/watch?v=video$n",
    title = listOf(
        "Le chat qui voulait apprendre à nager",
        "Recette facile : la vraie quiche lorraine",
        "Randonnée dans les Ardennes, trois jours en autonomie",
    )[n % 3],
    channel = listOf("Chaîne des chats", "Cuisine simple", "Sentiers")[n % 3],
    thumbnailUrl = "https://img/$n",
    durationSeconds = if (live) -1 else 245L + n * 913,
    viewCount = 12_400L * (n + 1) * (n + 1),
    uploadedAt = "il y a ${n + 2} jours",
    isLive = live,
)

fun videoDetails(url: String = item(0).url) = VideoDetails(
    url = url,
    title = item(0).title,
    channel = item(0).channel,
    thumbnailUrl = null,
    viewCount = 1_240_000,
    uploadedAt = "il y a 2 jours",
    description = "Une première baignade <b>mouvementée</b>.<br>Tourné en été, sans contrainte pour l'animal.",
    isLive = false,
    qualities = listOf(1080, 720, 360).map { Quality("${it}p", it, PlayableSource.Hls("https://h/$it")) },
    related = listOf(item(1), item(2)),
)

class FakeRepository : VideoRepository {
    var failure: Exception? = null
    val searches = mutableListOf<String>()
    val opened = mutableListOf<String>()

    private fun <T> answer(value: T): T = failure?.let { throw it } ?: value

    override suspend fun category(category: Category) = answer(VideoPage(listOf(item(0), item(1)), Token))
    override suspend fun search(query: String): VideoPage {
        searches += query
        return answer(VideoPage(listOf(item(2)), null))
    }
    override suspend fun more(token: PageToken) = answer(VideoPage(listOf(item(1), item(2)), null))
    override suspend fun suggestions(query: String) = answer(listOf("$query drôle"))
    override suspend fun details(url: String): VideoDetails {
        opened += url
        return answer(videoDetails(url))
    }
}
