package com.ninatube.app.data

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * Nouveautés des chaînes suivies et des plus regardées. Tout est calculé sur le téléphone, à partir
 * de la bibliothèque : ni compte ni profil.
 */
class PersonalFeed(
    private val repository: VideoRepository,
    private val library: Library,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private class Latest(val items: List<VideoItem>, val fetchedAt: Long)

    private val latest = mutableMapOf<String, Latest>()

    /** Vidéos déjà connues de ces chaînes, la plus récente d'abord. */
    fun known(channels: List<ChannelRef>): List<VideoItem> =
        channels.flatMap { latest[it.url]?.items.orEmpty() }
            .distinctBy { it.url }
            .sortedByDescending { it.publishedAt ?: 0 }

    /** Sans [force], ne redemande que les chaînes nouvelles ou vues il y a plus d'un quart d'heure. */
    fun outdated(channels: List<ChannelRef>, force: Boolean): List<ChannelRef> = channels.filter {
        val known = latest[it.url]
        force || known == null || now() - known.fetchedAt > MAX_AGE_MS
    }

    /** Actualise ces chaînes. Une chaîne en échec ne gêne pas les autres : la dernière erreur est rendue. */
    suspend fun refresh(channels: List<ChannelRef>): Throwable? = coroutineScope {
        val simultaneous = Semaphore(6)
        channels.map { channel ->
            async {
                simultaneous.withPermit {
                    try {
                        latest[channel.url] = Latest(repository.latest(channel), now())
                        null
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w("NinaTube", "Chaîne non actualisée", e)
                        e
                    }
                }
            }
        }.awaitAll().lastOrNull { it != null }
    }

    /** Vrai s'il y a de quoi composer un accueil personnel. Attend que la bibliothèque soit lue. */
    suspend fun isAvailable(): Boolean = channels().isNotEmpty()

    /** Vidéos récentes et pas encore vues, sans qu'une chaîne très active n'occupe toute la page. */
    suspend fun forYou(): List<VideoItem> {
        val channels = channels()
        val error = refresh(outdated(channels, force = false))
        val seen = library.history.value.mapTo(HashSet()) { it.url }
        val items = channels
            .flatMap { channel -> known(listOf(channel)).filter { it.url !in seen }.take(PER_CHANNEL) }
            .distinctBy { it.url }
            .sortedByDescending { it.publishedAt ?: 0 }
        if (items.isEmpty() && error != null) throw error
        return items
    }

    private suspend fun channels(): List<ChannelRef> {
        val subscriptions = library.subscriptions.filterNotNull().first()
        val favorites = library.history.value.take(RECENT_HISTORY)
            .filter { it.channelUrl != null }
            .groupBy { it.channelUrl!! }
            .filterValues { it.size >= 2 }
            .entries.sortedByDescending { it.value.size }
            .take(MOST_WATCHED)
            .map { (url, videos) -> ChannelRef(url, videos.first().channel, null) }
        return (favorites + subscriptions.take(MAX_SUBSCRIPTIONS)).distinctBy { it.url }
    }

    private companion object {
        const val MAX_AGE_MS = 15 * 60 * 1000
        const val RECENT_HISTORY = 500
        const val MOST_WATCHED = 20
        const val MAX_SUBSCRIPTIONS = 60
        const val PER_CHANNEL = 4
    }
}
